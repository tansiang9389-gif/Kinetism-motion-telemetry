package com.kinetism.domain.game.pnf3d

import com.kinetism.domain.game.FruitKind
import com.kinetism.domain.kinematics.ArmSkeleton
import com.kinetism.domain.kinematics.RotationDirection
import com.kinetism.domain.kinematics.segmentPointDistance
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.rustSum
import com.kinetism.domain.math.signum
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/* The scoring state machine of the 3D fruit game (desktop `pnf3d.rs`). */

enum class Phase {
    GO_TO_START,
    SWIPE,
    RETURN,
    DONE,
}

data class Fruit3d(
    val kind: FruitKind,
    val pos: Vec3,
    val radius: Double,
    val sliced: Boolean,
)

/**
 * One tracked sample. [rotationDeg] is the estimated forearm rotation (pronation positive) or
 * `null` when it is unavailable or unreliable.
 */
data class Frame(
    val wrist: Vec3,
    val bladeTip: Vec3,
    val rotationDeg: Double?,
) {
    internal fun isFinite(): Boolean = listOf(wrist, bladeTip).all { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() }

    companion object {
        /**
         * `null` when the forearm is not measured: without it the wrist position would only be
         * a guess, so the game treats it as lost tracking.
         */
        fun fromSkeleton(
            skeleton: ArmSkeleton,
            rotationDeg: Double?,
        ): Frame? = if (skeleton.forearmMeasured) Frame(skeleton.wrist, skeleton.bladeTip, rotationDeg) else null
    }
}

enum class RotationOutcome {
    /** Rotation is not assessed in this round. */
    DISABLED,
    REACHED,

    /** Less rotation than the therapist asked for, or the wrong direction. */
    NOT_REACHED,

    /** More than the permitted range. */
    EXCEEDED,

    /** Too little reliable data to say. */
    UNAVAILABLE,
}

/**
 * Judge a swipe's rotation against the therapist's rule. [peakTowardDeg] is the largest
 * rotation toward the expected direction (negative when the forearm only turned the other way).
 */
fun evaluateRotation(
    rule: RotationRule?,
    peakTowardDeg: Double,
    missingFraction: Double,
): RotationOutcome {
    if (rule == null) return RotationOutcome.DISABLED
    return when {
        missingFraction > MAX_MISSING_ROTATION || !peakTowardDeg.isFinite() -> RotationOutcome.UNAVAILABLE
        peakTowardDeg < rule.minDeg -> RotationOutcome.NOT_REACHED
        peakTowardDeg > rule.maxDeg -> RotationOutcome.EXCEEDED
        else -> RotationOutcome.REACHED
    }
}

data class RepResult(
    // Spatial component
    val reachedTop: Boolean,
    val fruitsSliced: Int,
    val fruitsTotal: Int,
    /** Mean distance of the wrist from the path during the swipe (arm lengths). */
    val meanDeviation: Double,
    /** Share of swipe samples within the trajectory tolerance. */
    val withinTolerance: Double,
    val spatialScore: Double,
    // Rotation component, recorded separately
    val rotation: RotationOutcome,
    val peakRotationDeg: Double?,
) {
    /**
     * The spatial and the rotation result, worded separately. [rule] is the round's rotation
     * setting (`null`: rotation is not assessed).
     */
    fun report(rule: RotationRule?): RepReport {
        val spatial =
            "${if (reachedTop) "Target reached" else "Target not reached yet"} · fruit $fruitsSliced/$fruitsTotal · " +
                "${formatNoDecimals(withinTolerance * 100.0)}% of the path within tolerance"
        val rotationText =
            rule?.takeIf { rotation != RotationOutcome.DISABLED }?.let { r ->
                val toward = r.expected.label.lowercase()
                val goal = "goal ${formatNoDecimals(r.minDeg)}-${formatNoDecimals(r.maxDeg)}°"
                val peak = peakRotationDeg ?: 0.0
                val text =
                    when {
                        rotation == RotationOutcome.REACHED -> "Reached: ${formatNoDecimals(peak)}° toward $toward ($goal)"
                        rotation == RotationOutcome.NOT_REACHED && peak <= 0.0 -> "Not reached: the forearm did not turn toward $toward ($goal)"
                        rotation == RotationOutcome.NOT_REACHED -> "Not reached: ${formatNoDecimals(peak)}° toward $toward ($goal)"
                        rotation == RotationOutcome.EXCEEDED -> "Past the set range: ${formatNoDecimals(peak)}° toward $toward ($goal)"
                        else -> "Unavailable: not enough reliable forearm data"
                    }
                Pair(rotation, text)
            }
        return RepReport(spatialOk = reachedTop, spatial = spatial, rotation = rotationText)
    }

    /** Supportive, separate feedback for the movement and the rotation. */
    fun feedback(): List<String> {
        val lines = mutableListOf(if (reachedTop) "Target reached" else "Target not reached yet. Keep following the path")
        when (rotation) {
            RotationOutcome.DISABLED, RotationOutcome.REACHED -> Unit
            RotationOutcome.NOT_REACHED -> lines.add("Forearm rotation target not reached")
            RotationOutcome.EXCEEDED -> lines.add("Forearm rotation went past the set range")
            RotationOutcome.UNAVAILABLE -> lines.add("Forearm rotation unavailable")
        }
        return lines
    }
}

/** One repetition as two separate results. */
data class RepReport(
    /** Spatial performance: did the arm follow the path, hit the fruit and reach the target? */
    val spatialOk: Boolean,
    val spatial: String,
    /** Rotation performance, `null` when forearm rotation is not assessed. */
    val rotation: Pair<RotationOutcome, String>?,
)

sealed class PnfEvent {
    data class RepStarted(
        val rep: Int,
    ) : PnfEvent()

    data class Sliced(
        val pos: Vec3,
        val kind: FruitKind,
    ) : PnfEvent()

    data object ReachedTop : PnfEvent()

    data class RepScored(
        val result: RepResult,
    ) : PnfEvent()

    /** The rep had a tracking gap or unusable rotation data and was not counted. */
    data object RepDiscarded : PnfEvent()

    data object TrackingLost : PnfEvent()

    data object Finished : PnfEvent()
}

class Round3d private constructor(
    /** The sanitized settings; tests and the therapist screen may still replace them. */
    var config: PnfConfig,
    val trajectory: Trajectory,
) {
    constructor(config: PnfConfig) : this(config.sanitized(), Trajectory.fromConfig(config.sanitized()))

    var phase: Phase = Phase.GO_TO_START
        private set

    /** Fruit of the current rep; replace an entry to move it (it is a value). */
    val fruits: MutableList<Fruit3d> = mutableListOf()
    var rep: Int = 0
        private set
    private val resultList = mutableListOf<RepResult>()
    val results: List<RepResult> get() = resultList
    var discarded: Int = 0
        private set
    var points: Long = 0
        private set
    private var phaseTime = 0.0
    private var startDwell = 0.0
    private var prev: Frame? = null
    private var trackingOk = true

    // Per-rep accumulators
    private var reachedTop = false
    private var repInvalid = false
    private var swipeFrames = 0
    private var missingRotation = 0
    private var peakToward = Double.NEGATIVE_INFINITY
    private var deviationSum = 0.0
    private var withinTolerance = 0

    init {
        spawnFruit()
    }

    private fun spawnFruit() {
        val n = config.difficulty.fruitCount()
        val radius = config.fruitRadiusEffective()
        fruits.clear()
        for (i in 0 until n) {
            val pos = trajectory.point(0.3 + 0.6 * (i.toDouble() + 0.5) / n.toDouble())
            fruits.add(Fruit3d(FruitKind.ALL[i % FruitKind.ALL.size], pos, radius, false))
        }
    }

    private fun beginRep() {
        rep += 1
        phase = Phase.SWIPE
        phaseTime = 0.0
        reachedTop = false
        repInvalid = false
        swipeFrames = 0
        missingRotation = 0
        peakToward = Double.NEGATIVE_INFINITY
        deviationSum = 0.0
        withinTolerance = 0
        spawnFruit()
    }

    fun scoredReps(): Int = resultList.size

    /** Mean spatial score over the requested reps (unfinished reps count as 0). */
    fun spatialFraction(): Double {
        val total = config.reps.toDouble()
        // `+ 0.0`: the sum of an empty list is -0.0, which would print as "-0%".
        return (resultList.map { it.spatialScore }.rustSum() / total + 0.0).coerceIn(0.0, 1.0)
    }

    /**
     * Share of rotation-assessed reps whose rotation was reached. `null` when rotation is not
     * assessed or no rep was assessed.
     */
    fun rotationRate(): Double? {
        if (config.rotation == null) return null
        val assessed = resultList.filter { it.rotation != RotationOutcome.DISABLED }
        if (assessed.isEmpty()) return null
        val reached = assessed.count { it.rotation == RotationOutcome.REACHED }
        return reached.toDouble() / assessed.size.toDouble()
    }

    /** Tracking was lost: the next sample starts a new stroke, and a rep in progress can no longer count. */
    fun interrupt() {
        prev = null
        startDwell = 0.0
        if (phase == Phase.SWIPE || phase == Phase.RETURN) {
            repInvalid = true
        }
    }

    /**
     * Advance with one sample. `null` means tracking is unavailable (sensor gap, invalid data or
     * calibration): nothing is scored.
     */
    fun update(
        frame: Frame?,
        dt: Double,
    ): List<PnfEvent> {
        val events = mutableListOf<PnfEvent>()
        if (phase == Phase.DONE) return events
        if (frame == null || !frame.isFinite()) {
            if (trackingOk) {
                events.add(PnfEvent.TrackingLost)
            }
            trackingOk = false
            interrupt()
            return events
        }
        trackingOk = true
        val step = if (dt.isFinite()) fmax(dt, 0.0) else 0.0
        phaseTime += step
        val contiguous = prev != null
        prev = frame
        val wrist = frame.wrist
        when (phase) {
            Phase.GO_TO_START -> {
                if ((wrist - trajectory.start).length() <= ZONE_ENTER) {
                    startDwell += step
                    if (startDwell >= START_DWELL) {
                        startDwell = 0.0
                        beginRep()
                        events.add(PnfEvent.RepStarted(rep))
                    }
                } else {
                    startDwell = 0.0
                }
            }

            Phase.SWIPE -> {
                swipe(frame, contiguous, events)
                if (phaseTime > SWIPE_TIMEOUT && phase == Phase.SWIPE) {
                    finishRep(events)
                }
            }

            Phase.RETURN -> {
                if ((wrist - trajectory.start).length() <= ZONE_ENTER) {
                    finishRep(events)
                }
            }

            Phase.DONE -> Unit
        }
        return events
    }

    private fun swipe(
        frame: Frame,
        contiguous: Boolean,
        events: MutableList<PnfEvent>,
    ) {
        val tolerance = config.toleranceEffective()
        val deviation = trajectory.distance(frame.wrist)
        swipeFrames += 1
        deviationSum += deviation
        if (deviation <= tolerance) {
            withinTolerance += 1
        }
        val rule = config.rotation
        if (rule != null) {
            val angle = frame.rotationDeg
            if (angle != null) {
                val toward = if (rule.expected == RotationDirection.PRONATION) angle else -angle
                peakToward = fmax(peakToward, toward)
            } else {
                missingRotation += 1
            }
        }
        // Only a stroke that stays on the path slices fruit, and never across a tracking gap.
        if (contiguous && deviation <= tolerance) {
            for (i in fruits.indices) {
                val fruit = fruits[i]
                if (!fruit.sliced && segmentPointDistance(frame.wrist, frame.bladeTip, fruit.pos) <= fruit.radius) {
                    fruits[i] = fruit.copy(sliced = true)
                    points += 100L
                    events.add(PnfEvent.Sliced(fruit.pos, fruit.kind))
                }
            }
        }
        if (!reachedTop && (frame.wrist - trajectory.end).length() <= ZONE_ENTER) {
            reachedTop = true
            phase = Phase.RETURN
            phaseTime = 0.0
            events.add(PnfEvent.ReachedTop)
        }
    }

    private fun finishRep(events: MutableList<PnfEvent>) {
        val missingFraction =
            if (swipeFrames == 0) {
                1.0
            } else {
                missingRotation.toDouble() / swipeFrames.toDouble()
            }
        val rotation = evaluateRotation(config.rotation, peakToward, missingFraction)
        if (repInvalid || rotation == RotationOutcome.UNAVAILABLE) {
            discarded += 1
            rep = maxOf(rep - 1, 0)
            phase = Phase.GO_TO_START
            phaseTime = 0.0
            events.add(PnfEvent.RepDiscarded)
            return
        }
        val frames = maxOf(swipeFrames, 1).toDouble()
        val meanDeviation = deviationSum / frames
        val withinShare = withinTolerance.toDouble() / frames
        val sliced = fruits.count { it.sliced }
        val total = fruits.size
        val fruitFraction = sliced.toDouble() / maxOf(total, 1).toDouble()
        val accuracy = (1.0 - meanDeviation / (2.0 * config.toleranceEffective())).coerceIn(0.0, 1.0)
        val spatialScore =
            if (reachedTop) {
                0.4 + 0.4 * fruitFraction + 0.2 * accuracy
            } else {
                0.4 * fruitFraction * accuracy
            }
        val result =
            RepResult(
                reachedTop = reachedTop,
                fruitsSliced = sliced,
                fruitsTotal = total,
                meanDeviation = meanDeviation,
                withinTolerance = withinShare,
                spatialScore = spatialScore,
                rotation = rotation,
                peakRotationDeg = if (peakToward.isFinite()) peakToward else null,
            )
        if (result.reachedTop) {
            points += 100L
        }
        events.add(PnfEvent.RepScored(result))
        resultList.add(result)
        if (scoredReps() >= config.reps) {
            phase = Phase.DONE
            events.add(PnfEvent.Finished)
        } else {
            phase = Phase.GO_TO_START
        }
        phaseTime = 0.0
    }

    /** An independent copy (Rust `Clone`). */
    fun deepCopy(): Round3d {
        val c = Round3d(config, trajectory)
        c.phase = phase
        c.fruits.clear()
        c.fruits.addAll(fruits)
        c.rep = rep
        c.resultList.addAll(resultList)
        c.discarded = discarded
        c.points = points
        c.phaseTime = phaseTime
        c.startDwell = startDwell
        c.prev = prev
        c.trackingOk = trackingOk
        c.reachedTop = reachedTop
        c.repInvalid = repInvalid
        c.swipeFrames = swipeFrames
        c.missingRotation = missingRotation
        c.peakToward = peakToward
        c.deviationSum = deviationSum
        c.withinTolerance = withinTolerance
        return c
    }
}

/** Rust `format!("{:.0}", x)`: ties round to even on the exact binary value; the sign of negative values is kept. */
private fun formatNoDecimals(x: Double): String = when {
    x.isNaN() -> "NaN"
    x.isInfinite() -> if (x > 0.0) "inf" else "-inf"
    else -> {
        val digits = BigDecimal(abs(x)).setScale(0, RoundingMode.HALF_EVEN).toPlainString()
        if (x.signum() < 0.0) "-$digits" else digits
    }
}
