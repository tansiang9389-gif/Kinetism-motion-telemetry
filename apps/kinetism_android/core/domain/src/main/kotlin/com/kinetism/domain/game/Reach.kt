package com.kinetism.domain.game

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.kinematics.JointPose
import com.kinetism.domain.kinematics.elevationAndPlane
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.fmin
import com.kinetism.domain.math.toDegrees
import com.kinetism.domain.math.toRadians
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/*
 * 3D reach games (desktop `game/reach.rs`): Level 2 (tabletop sliding, supine lift) and Level 3
 * (isometric hold, anti-gravity raise, functional reach).
 *
 * The player moves the hand to glowing targets around the shoulder. Only segment orientations
 * are measured (no IMU position), so a target is either a direction (the shoulder-to-wrist
 * direction is within a tolerance) or, for functional tasks, a wrist position chained from the
 * two segment directions. The hand must stay on the target for a hold time. There are no bombs,
 * the per-target time limit is generous, and nothing is claimed about force or strength. A
 * sensor dropout pauses the clock instead of failing a target.
 *
 * - Tabletop sliding: the arm rests on a table, so gravity does little of the work. Targets
 *   sweep forward-to-side along one constant-height arc.
 * - Supine: lying on the back, the arm lifts forward in an arc. Calibrate lying down so "rest"
 *   is the arm by the side.
 * - Isometric hold: keep the arm still on one target for several seconds. This measures how
 *   long the position is held, not force.
 * - Anti-gravity raise: seated, lift the arm out to the side against gravity.
 * - Functional reach: everyday arm positions (reach forward, hand to mouth, touch the other
 *   shoulder, rest in the lap). Arm positions only: nothing about the fingers or grip is
 *   measured or claimed.
 */

/** How close (degrees) the hand direction must be to a direction target. */
const val TOLERANCE_DEG: Double = 14.0

/** How close (arm lengths) the wrist must be to a position target. */
const val POSITION_TOLERANCE: Double = 0.14

/** Default hold time (seconds) on a target. */
const val HOLD_SECONDS: Double = 0.6

/** Hold time of the isometric game. */
const val ISOMETRIC_HOLD_SECONDS: Double = 5.0

/** Time allowed per target while tracking is available. */
const val TARGET_SECONDS: Double = 25.0

const val POINTS_PER_HIT: Long = 10

enum class ReachKind {
    TABLETOP,
    SUPINE,
    ISOMETRIC,
    ANTI_GRAVITY,
    FUNCTIONAL,
    ;

    fun holdSeconds(): Double = if (this == ISOMETRIC) ISOMETRIC_HOLD_SECONDS else HOLD_SECONDS

    fun timeLimit(): Double = if (this == ISOMETRIC) TARGET_SECONDS + 3.0 * ISOMETRIC_HOLD_SECONDS else TARGET_SECONDS

    /** One line shown while playing. */
    val hint: String
        get() =
            when (this) {
                TABLETOP -> "Keep your arm on the table and slide your hand to the glowing target"
                SUPINE -> "Lift your arm to the glowing target and hold it there"
                ISOMETRIC -> "Hold your arm still on the target. This counts time held, not strength"
                ANTI_GRAVITY -> "Lift your arm out to the side to the target and hold it"
                FUNCTIONAL -> "Bring your hand to the glowing spot and hold it there"
            }
}

data class Target(
    /** Unit direction from the shoulder, in the body frame. */
    val dir: Vec3,
    /** Wrist position (arm lengths) for functional tasks; `null` for a direction target. */
    val pos: Vec3?,
    val label: String,
) {
    /** Where the target is drawn. */
    fun anchor(reach: Double): Vec3 = pos ?: dir.scale(reach)

    internal companion object {
        fun direction(dir: Vec3): Target = Target(dir, null, "")
    }
}

/** The tracked hand: shoulder-to-wrist direction and the wrist position. */
data class Hand(
    val dir: Vec3,
    val pos: Vec3,
) {
    companion object {
        fun fromWrist(pos: Vec3): Hand? = pos.normalized()?.let { Hand(it, pos) }
    }
}

sealed class ReachEvent {
    data class TargetHit(
        val index: Int,
    ) : ReachEvent()

    data class TargetMissed(
        val index: Int,
    ) : ReachEvent()

    data class RepDone(
        val clean: Boolean,
    ) : ReachEvent()

    data object Finished : ReachEvent()
}

internal fun angleBetweenDeg(
    a: Vec3,
    b: Vec3,
): Double {
    val ua = a.normalized() ?: return 180.0
    val ub = b.normalized() ?: return 180.0
    return acos(ua.dot(ub).coerceIn(-1.0, 1.0)).toDegrees()
}

/**
 * Highest elevation (degrees from hanging) the targets ask for, kept inside what the patient
 * measured so a target is never out of their range.
 */
private fun comfortableElevation(
    romDeg: Double?,
    cap: Double,
): Double = romDeg?.let { (it * 0.85).coerceIn(30.0, cap) } ?: cap

/** Direction [elevationDeg] from hanging, toward [azimuthDeg] from forward (0) to the side (90) of the chosen arm. */
private fun direction(
    side: Side,
    elevationDeg: Double,
    azimuthDeg: Double,
): Vec3 {
    val e = elevationDeg.toRadians()
    val a = azimuthDeg.toRadians()
    return Vec3(side.sign * sin(e) * sin(a), sin(e) * cos(a), -cos(e))
}

/** The four everyday positions, relative to the shoulder. The mouth and the other shoulder lie toward the body's midline. */
private fun functionalTargets(side: Side): List<Target> {
    val towardBody = -side.sign

    fun task(
        label: String,
        x: Double,
        y: Double,
        z: Double,
    ): Target {
        val pos = Vec3(towardBody * x, y, z)
        return Target(pos.normalized() ?: Vec3.DOWN, pos, label)
    }
    return listOf(
        task("Reach forward, as to a cup on a table", -0.0, 0.7, -0.3),
        task("Bring your hand to your mouth", 0.25, 0.3, 0.3),
        task("Reach across to your other shoulder", 0.45, 0.42, 0.05),
        task("Rest your hand in your lap", 0.1, 0.44, -0.6),
    )
}

private fun reachTargets(
    kind: ReachKind,
    side: Side,
    romDeg: Double?,
): List<Target> = when (kind) {
    ReachKind.TABLETOP -> {
        // One constant elevation: the arm stays on the table.
        val e = comfortableElevation(romDeg, 75.0)
        // Forward-to-side azimuths, then back to the start.
        listOf(20.0, 45.0, 70.0, 0.0).map { az -> Target.direction(direction(side, e, az)) }
    }

    ReachKind.SUPINE -> {
        val max = comfortableElevation(romDeg, 90.0)
        // Lift forward in steps, then lower back toward the side.
        listOf(0.4 * max, 0.7 * max, max, fmin(10.0, 0.3 * max)).map { deg -> Target.direction(direction(side, deg, 0.0)) }
    }

    ReachKind.ISOMETRIC -> {
        // One mid-range position, held still for several seconds.
        val e = 0.55 * comfortableElevation(romDeg, 90.0)
        listOf(Target.direction(direction(side, fmax(e, 25.0), 45.0)))
    }

    ReachKind.ANTI_GRAVITY -> {
        val max = comfortableElevation(romDeg, 100.0)
        // Out to the side in steps, then back down.
        listOf(0.35 * max, 0.65 * max, max, fmin(10.0, 0.3 * max)).map { deg -> Target.direction(direction(side, deg, 90.0)) }
    }

    ReachKind.FUNCTIONAL -> functionalTargets(side)
}

class ReachRound private constructor(
    val kind: ReachKind,
    val reps: Int,
    val targets: List<Target>,
) {
    constructor(
        kind: ReachKind,
        side: Side,
        romDeg: Double?,
        reps: Int,
    ) : this(kind, maxOf(reps, 1), reachTargets(kind, side, romDeg))

    /** Distance from the shoulder at which direction targets are drawn. */
    val reach: Double = 0.9
    var rep: Int = 0
        private set
    var index: Int = 0
        private set
    var hold: Double = 0.0
        private set

    /** Longest continuous hold reached on any target so far (seconds). */
    var bestHold: Double = 0.0
        private set
    var waited: Double = 0.0
        private set
    var hits: Int = 0
        private set
    var misses: Int = 0
        private set
    var cleanReps: Int = 0
        private set
    private var repHits = 0
    var points: Long = 0
        private set

    fun totalTargets(): Int = reps * targets.size

    fun finished(): Boolean = rep >= reps

    fun current(): Target? = if (!finished()) targets[index] else null

    /** Fraction of targets reached: the score. Not a measure of strength. */
    fun scoreFraction(): Double = hits.toDouble() / totalTargets().toDouble()

    /** Restart the hold, as after a sensor gap. */
    fun interrupt() {
        hold = 0.0
    }

    internal fun onTarget(
        target: Target,
        hand: Hand,
    ): Boolean {
        val pos = target.pos
        return if (pos != null) {
            (hand.pos - pos).length() <= POSITION_TOLERANCE
        } else {
            angleBetweenDeg(hand.dir, target.dir) <= TOLERANCE_DEG
        }
    }

    /** One step. [hand] is `null` when the arm is not tracked (nothing is scored and the target clock stands still). */
    fun update(
        hand: Hand?,
        dt: Double,
    ): List<ReachEvent> {
        val events = mutableListOf<ReachEvent>()
        val target = current()
        if (hand == null || target == null) {
            hold = 0.0
            return events
        }
        waited += dt
        if (onTarget(target, hand)) {
            hold += dt
            bestHold = fmax(bestHold, hold)
        } else {
            hold = 0.0
        }
        if (hold >= kind.holdSeconds()) {
            hits += 1
            repHits += 1
            points += POINTS_PER_HIT
            events.add(ReachEvent.TargetHit(index))
            nextTarget(events)
        } else if (waited >= kind.timeLimit()) {
            misses += 1
            events.add(ReachEvent.TargetMissed(index))
            nextTarget(events)
        }
        return events
    }

    private fun nextTarget(events: MutableList<ReachEvent>) {
        hold = 0.0
        waited = 0.0
        index += 1
        if (index >= targets.size) {
            index = 0
            rep += 1
            val clean = repHits == targets.size
            if (clean) {
                cleanReps += 1
            }
            repHits = 0
            events.add(ReachEvent.RepDone(clean))
            if (finished()) {
                events.add(ReachEvent.Finished)
            }
        }
    }

    /** An independent copy (Rust `Clone`). */
    fun deepCopy(): ReachRound {
        val c = ReachRound(kind, reps, targets)
        c.rep = rep
        c.index = index
        c.hold = hold
        c.bestHold = bestHold
        c.waited = waited
        c.hits = hits
        c.misses = misses
        c.cleanReps = cleanReps
        c.repHits = repHits
        c.points = points
        return c
    }
}

/**
 * The simulator's arm pose for a target: a direction target needs only the shoulder; a position
 * target is found by searching the joint angles for the wrist position closest to it. Practice
 * only, never used with real sensors.
 */
fun solvePose(
    side: Side,
    target: Target,
): JointPose {
    val want = target.pos
    if (want == null) {
        val (elevation, plane) = elevationAndPlane(target.dir, side)
        return JointPose.REST.copy(planeDeg = plane, elevationDeg = elevation)
    }
    var bestMiss = Double.MAX_VALUE
    var best = JointPose.REST
    // Plane 90 is straight ahead and 180 is across the body.
    for (elevation in 0..150 step 5) {
        for (plane in -30..180 step 5) {
            for (elbow in 0..150 step 10) {
                val pose =
                    JointPose.REST.copy(
                        planeDeg = plane.toDouble(),
                        elevationDeg = elevation.toDouble(),
                        elbowDeg = elbow.toDouble(),
                    )
                val wrist = pose.state(side).skeleton(side).wrist
                val miss = (wrist - want).length()
                if (miss < bestMiss) {
                    bestMiss = miss
                    best = pose
                }
            }
        }
    }
    return best
}

/**
 * Like [solvePose] for a position target, but searches only near the previous solution (cheap,
 * for a goal that moves a little each step) and falls back to the full search when that misses
 * the target.
 */
fun solvePoseNear(
    side: Side,
    target: Target,
    previous: JointPose?,
): JointPose {
    val want = target.pos
    if (want == null || previous == null) return solvePose(side, target)
    var bestMiss = Double.MAX_VALUE
    var best: JointPose = previous
    for (de in -20..20 step 4) {
        for (dp in -20..20 step 4) {
            for (dl in -20..20 step 4) {
                val pose =
                    JointPose.REST.copy(
                        planeDeg = (previous.planeDeg + dp.toDouble()).coerceIn(-30.0, 180.0),
                        elevationDeg = (previous.elevationDeg + de.toDouble()).coerceIn(0.0, 150.0),
                        elbowDeg = (previous.elbowDeg + dl.toDouble()).coerceIn(0.0, 150.0),
                    )
                val miss = (pose.state(side).skeleton(side).wrist - want).length()
                if (miss < bestMiss) {
                    bestMiss = miss
                    best = pose
                }
            }
        }
    }
    return if (bestMiss <= 0.05) best else solvePose(side, target)
}
