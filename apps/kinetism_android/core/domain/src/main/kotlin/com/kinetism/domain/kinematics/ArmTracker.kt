package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.fmax
import com.kinetism.domain.sensor.TimedFrame

/* Live arm tracking: calibration flow, smoothed pose, peaks and history (desktop `tracker.rs`). */

enum class CalStep {
    /** Waiting for the user to start capturing the rest pose. */
    REST,
    CAPTURING_REST,

    /** Waiting for the user to start capturing the forward pose. */
    FORWARD,
    CAPTURING_FORWARD,
    DONE,
}

const val HISTORY_SECONDS: Double = 15.0

/** Upper-arm data older than this is stale: recording and the game pause. */
const val LIVE_DATA_SECONDS: Float = 1.5f

/**
 * The game follows the hand only while frames keep arriving at least this often: after a longer
 * gap the hand may have jumped, so its stroke restarts.
 */
const val FRESH_DATA_SECONDS: Float = 0.25f

private const val NANOS_PER_SECOND = 1_000_000_000L

/** One [ArmTracker.history] entry: seconds since the tracker started, shoulder elevation, elbow flexion. */
data class HistorySample(
    val seconds: Double,
    val elevationDeg: Double,
    val elbowFlexionDeg: Double?,
)

/**
 * Live arm tracker. Desktop `Instant`s are monotonic nanoseconds here: [clock] gives "now" (the
 * start time and the age of the newest frame) and every frame carries its own arrival time
 * ([TimedFrame.atNanos]).
 */
class ArmTracker(
    side: Side,
    private val clock: () -> Long = System::nanoTime,
) {
    /** The measured arm. Change it with [setSide], which recalibrates. */
    var side: Side = side
        private set

    var step: CalStep = CalStep.REST

    var calibration: Calibration? = null

    var message: String? = null

    var movingWarning: Boolean = false

    private var rest: RestCapture? = null

    private val acc = PoseAccumulator()

    var pose: ArmPose? = null

    var hand: Pt? = null

    private val smoother = Smoother()

    var peakElevation: Double = 0.0

    var peakElbow: Double = 0.0

    /**
     * Pose in which [peakElevation] / [peakElbow] was reached. An attempt is graded on its peak, so
     * posture checks must use the peak's posture too, not wherever the arm is when Record is
     * pressed.
     */
    var peakPose: ArmPose? = null

    var peakElbowPose: ArmPose? = null

    /** Angle trace of the last [HISTORY_SECONDS]. */
    val history: ArrayDeque<HistorySample> = ArrayDeque()

    private val startedNanos: Long = clock()

    /** Arrival (monotonic nanoseconds) of the latest frame carrying the upper-arm orientation. */
    var lastFrameAtNanos: Long? = null

    /** Neutral forearm position, once captured (3D view and game only). */
    var rotationCal: RotationCalibration? = null

    /** Latest forearm rotation estimate; `null` until the neutral is captured. */
    var forearmRotation: RotationResult? = null

    private var neutral: NeutralAccumulator? = null

    /**
     * Start capturing the neutral forearm position (elbow straight, thumb forward). Needs the arm
     * calibration first.
     */
    fun startNeutralCapture() {
        if (isCalibrated()) {
            neutral = NeutralAccumulator()
            rotationCal = null
            forearmRotation = null
        }
    }

    fun isCapturingNeutral(): Boolean = neutral != null

    fun neutralProgress(): Float = neutral?.progress() ?: 0.0f

    fun hasRotationCalibration(): Boolean = rotationCal != null

    /**
     * Forearm rotation in degrees (pronation positive) when it can be trusted right now:
     * calibrated, fresh data and a reliable estimate.
     */
    fun reliableRotationDeg(): Double? {
        if (!hasFreshData()) return null
        return (forearmRotation as? RotationResult.Ok)?.rotation?.angleDeg
    }

    /**
     * The 3D arm for the latest pose. `null` until calibrated. Once the forearm neutral is set the
     * palm follows the forearm sensor's full orientation (shoulder rotation, elbow and forearm
     * roll together); before that the palm is only a neutral-hand placeholder.
     */
    fun skeleton(): ArmSkeleton? {
        val current = pose ?: return null
        val q = current.forearmOrientation
        val palmSensor = rotationCal?.palmSensor
        if (q != null && palmSensor != null) {
            return skeletonWithHand(current.upperDir, current.forearmDir, q.rotate(palmSensor), side)
        }
        return skeleton(current.upperDir, current.forearmDir, reliableRotationDeg(), side)
    }

    fun isCalibrated(): Boolean = calibration != null && step == CalStep.DONE

    fun progress(): Float = acc.progress()

    /**
     * True while upper-arm orientation keeps arriving. Frames carrying only the forearm sensor
     * cannot move the shoulder angle, so they do not count.
     */
    fun hasLiveData(): Boolean = dataAge()?.let { it <= LIVE_DATA_SECONDS } ?: false

    /** True while the newest upper-arm frame is younger than [FRESH_DATA_SECONDS]. */
    fun hasFreshData(): Boolean = dataAge()?.let { it < FRESH_DATA_SECONDS } ?: false

    /** Seconds since the newest upper-arm frame arrived. */
    private fun dataAge(): Float? = lastFrameAtNanos?.let { secondsF32(nanosSince(clock(), it)) }

    fun recalibrate() {
        step = CalStep.REST
        calibration = null
        rest = null
        acc.clear()
        message = null
        movingWarning = false
        pose = null
        hand = null
        smoother.reset()
        rotationCal = null
        forearmRotation = null
        neutral = null
        // Angles from the old calibration mean nothing under the new one.
        history.clear()
        resetPeaks()
    }

    fun setSide(side: Side) {
        if (this.side != side) {
            this.side = side
            // Side changes the plane sign and the heading fallback.
            recalibrate()
        }
    }

    fun startRestCapture() {
        acc.clear()
        message = null
        movingWarning = false
        step = CalStep.CAPTURING_REST
    }

    fun startForwardCapture() {
        acc.clear()
        message = null
        movingWarning = false
        step = CalStep.CAPTURING_FORWARD
    }

    fun skipForwardPose() {
        val captured = rest ?: return
        calibration = calibrationWithoutForwardPose(captured, side)
        step = CalStep.DONE
        message = "Rest-only calibration: elevation is accurate; plane check and the game use an estimated heading."
        resetPeaks()
    }

    fun resetPeaks() {
        val current = pose
        peakElevation = current?.elevationDeg ?: 0.0
        peakElbow = current?.elbowFlexionDeg ?: 0.0
        peakPose = current
        peakElbowPose = current?.takeIf { it.elbowFlexionDeg != null }
    }

    private fun trackPeaks(pose: ArmPose) {
        if (pose.elevationDeg > peakElevation || peakPose == null) {
            peakPose = pose
        }
        peakElevation = fmax(peakElevation, pose.elevationDeg)
        val e = pose.elbowFlexionDeg
        if (e != null) {
            if (e > peakElbow || peakElbowPose == null) {
                peakElbowPose = pose
            }
            peakElbow = fmax(peakElbow, e)
        }
    }

    /**
     * Returns true when upper-arm frames resumed after a gap of at least [FRESH_DATA_SECONDS]:
     * the hand moved unseen, so its jump is no stroke.
     */
    fun feed(frames: List<TimedFrame>): Boolean {
        var resumed = false
        for (tf in frames) {
            val upper = tf.frame.upper ?: continue
            // After a gap the hand may have jumped: show it where it is instead of gliding across
            // the gap, which the game would read as a stroke.
            val previous = lastFrameAtNanos
            if (previous != null && secondsF32(nanosSince(tf.atNanos, previous)) >= FRESH_DATA_SECONDS) {
                smoother.reset()
                resumed = true
            }
            lastFrameAtNanos = tf.atNanos
            if (step == CalStep.CAPTURING_REST || step == CalStep.CAPTURING_FORWARD) {
                when (acc.push(upper, tf.frame.forearm)) {
                    AccumulateStatus.Moving -> movingWarning = true
                    is AccumulateStatus.Collecting -> Unit
                    AccumulateStatus.Done -> {
                        movingWarning = false
                        finishCapture()
                    }
                }
            }
            val cal = calibration ?: continue
            updateRotation(cal, upper, tf.frame.forearm)
            val newPose = cal.pose(upper, tf.frame.forearm, side)
            hand = smoother.update(newPose.hand, 0.45)
            trackPeaks(newPose)
            val t = secondsF64(nanosSince(tf.atNanos, startedNanos))
            history.addLast(HistorySample(t, newPose.elevationDeg, newPose.elbowFlexionDeg))
            while (history.firstOrNull()?.let { t - it.seconds > HISTORY_SECONDS } == true) {
                history.removeFirst()
            }
            pose = newPose
        }
        return resumed
    }

    private fun updateRotation(
        cal: Calibration,
        upper: Quat,
        forearm: Quat?,
    ) {
        val capture = neutral
        val axis = cal.forearmAxis
        if (capture != null && forearm != null && axis != null) {
            val rel = relativeOrientation(upper, forearm, cal.forearmYawOffset)
            if (rel != null) {
                when (val status = capture.push(rel)) {
                    is NeutralStatus.Done -> {
                        rotationCal =
                            RotationCalibration
                                .create(status.mean, axis, cal.forearmYawOffset)
                                ?.withPalm(cal.neutralPalmInSensor(forearm, side))
                        neutral = null
                    }
                    NeutralStatus.Moving -> movingWarning = true
                    is NeutralStatus.Collecting -> movingWarning = false
                }
            }
        }
        forearmRotation = rotationCal?.estimate(upper, forearm, side)
    }

    private fun finishCapture() {
        when (step) {
            CalStep.CAPTURING_REST -> {
                rest = captureRest(acc)
                step =
                    if (rest != null) {
                        CalStep.FORWARD
                    } else {
                        message = "Could not read the sensors; try again."
                        CalStep.REST
                    }
            }
            CalStep.CAPTURING_FORWARD -> {
                val captured = rest
                if (captured == null) {
                    step = CalStep.REST
                    return
                }
                when (val result = captureForward(captured, acc)) {
                    is ForwardCaptureResult.Ok -> {
                        calibration = result.calibration
                        step = CalStep.DONE
                        message = null
                        smoother.reset()
                        history.clear()
                        resetPeaks()
                    }
                    is ForwardCaptureResult.Err -> {
                        message = result.error.message
                        step = CalStep.FORWARD
                    }
                }
            }
            else -> Unit
        }
        acc.clear()
    }

    fun nowSeconds(): Double = secondsF64(nanosSince(clock(), startedNanos))

    fun forearmMissing(): Boolean = calibration?.let { it.forearmAxis == null } == true || pose?.let { it.forearmDir == null } == true
}

/** Rust `Instant::saturating_duration_since`: never negative. */
private fun nanosSince(
    later: Long,
    earlier: Long,
): Long = maxOf(later - earlier, 0L)

/** Rust `Duration::as_secs_f32`: whole seconds plus the fraction, each converted to f32. */
private fun secondsF32(nanos: Long): Float = (nanos / NANOS_PER_SECOND).toFloat() + (nanos % NANOS_PER_SECOND).toFloat() / NANOS_PER_SECOND.toFloat()

/** Rust `Duration::as_secs_f64`. */
private fun secondsF64(nanos: Long): Double = (nanos / NANOS_PER_SECOND).toDouble() + (nanos % NANOS_PER_SECOND).toDouble() / NANOS_PER_SECOND.toDouble()
