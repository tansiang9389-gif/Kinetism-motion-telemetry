package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.horizontalHeading
import com.kinetism.domain.math.rotateAboutZ
import com.kinetism.domain.math.signum
import com.kinetism.domain.math.toDegrees
import com.kinetism.domain.math.wrapAngle
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * Arm kinematics from the two BNO080 game-rotation-vector quaternions (desktop `kinematics.rs`).
 *
 * Each sensor reports its orientation in its own gravity-aligned world frame (Z up). Tilt is
 * shared, but the yaw reference of each sensor is arbitrary and the sensor-to-segment mounting is
 * unknown. A two-pose calibration resolves both:
 *
 * 1. Rest - arm relaxed at the side, elbow straight: the gravity vector seen by each sensor gives
 *    the segment's long axis in sensor coordinates.
 * 2. Forward - arm raised forward (>= 25 deg), elbow straight: both segments point the same
 *    horizontal way, which gives the patient's forward heading and the yaw offset between the
 *    two sensors' world frames.
 *
 * Body frame used everywhere after calibration: x = patient's right, y = forward, z = up. The game
 * screen is a mirror (patient's right = screen right), so the hand's frontal-plane projection is
 * simply (x, z).
 */

/** Upper-arm share of the acromion-to-wrist length (forearm gets the rest). */
const val UPPER_SHARE: Double = 0.55

/** Minimum elevation (deg) before the plane of elevation is meaningful. */
const val MIN_ELEVATION_FOR_PLANE: Double = 15.0

const val SAMPLES_PER_POSE: Int = 20

/** Maximum spread (deg) of the segment axis while "holding still". */
const val STILLNESS_LIMIT_DEG: Double = 4.0

private const val HALF_PI = PI / 2

data class Calibration(
    /** Upper-arm distal axis expressed in the upper sensor's frame. */
    val upperAxis: Vec3,
    /** Forearm distal axis expressed in the forearm sensor's frame. */
    val forearmAxis: Vec3?,
    /** Patient's forward heading in the upper sensor's world frame (rad). */
    val forwardHeading: Double,
    /** Yaw that maps forearm-sensor world vectors into the upper-sensor world frame (rad). */
    val forearmYawOffset: Double,
    /** `false` when the forward pose was skipped and the heading is estimated. */
    val headingMeasured: Boolean,
) {
    private fun toBody(world: Vec3): Vec3 = rotateAboutZ(world, HALF_PI - forwardHeading)

    /** A forearm sensor orientation expressed in the body frame. */
    fun forearmBodyOrientation(forearm: Quat): Quat = Quat.fromAxisAngle(Vec3.Z, HALF_PI - forwardHeading) *
        Quat.fromAxisAngle(Vec3.Z, forearmYawOffset) *
        forearm

    /**
     * Where the palm points in the forearm sensor's own frame, given the sensor orientation while
     * the forearm is held in its neutral position (mid-position, elbow straight: the palm faces
     * the body). Later palm directions are this vector turned by the sensor's orientation.
     */
    fun neutralPalmInSensor(
        forearm: Quat,
        side: Side,
    ): Vec3? {
        val axis = forearmAxis ?: return null
        val body = forearmBodyOrientation(forearm)
        val forearmDir = body.rotate(axis).normalized() ?: return null
        val palm = neutralPalmNormal(forearmDir, side)
        return body.conjugate().rotate(palm)
    }

    fun pose(
        upper: Quat,
        forearm: Quat?,
        side: Side,
    ): ArmPose {
        val upperDir = toBody(upper.rotate(upperAxis)).normalized() ?: Vec3.DOWN
        val forearmDir =
            if (forearm != null && forearmAxis != null) {
                toBody(rotateAboutZ(forearm.rotate(forearmAxis), forearmYawOffset)).normalized()
            } else {
                null
            }
        val elevationDeg = upperDir.angleTo(Vec3.DOWN).toDegrees()
        val planeDeg =
            if (elevationDeg >= MIN_ELEVATION_FOR_PLANE) {
                val lateral = side.sign * upperDir.x
                atan2(upperDir.y, lateral).toDegrees()
            } else {
                null
            }
        val elbowFlexionDeg = forearmDir?.let { upperDir.angleTo(it).toDegrees() }
        val elbowPoint = upperDir.scale(UPPER_SHARE)
        val handPoint = elbowPoint + (forearmDir ?: upperDir).scale(1.0 - UPPER_SHARE)
        return ArmPose(
            upperDir = upperDir,
            forearmDir = forearmDir,
            elevationDeg = elevationDeg,
            planeDeg = planeDeg,
            elbowFlexionDeg = elbowFlexionDeg,
            hand = Pt(handPoint.x, handPoint.z),
            elbow = Pt(elbowPoint.x, elbowPoint.z),
            forearmOrientation =
            if (forearm != null && forearmAxis != null) forearmBodyOrientation(forearm) else null,
        )
    }
}

data class ArmPose(
    val upperDir: Vec3,
    val forearmDir: Vec3?,
    /** Upper-arm angle from hanging straight down: 0 at rest, 90 horizontal, 180 overhead. */
    val elevationDeg: Double,
    /** Plane of elevation: 0 = frontal (abduction), +90 = forward (flexion), -90 = backward. */
    val planeDeg: Double?,
    /** 0 = elbow straight. */
    val elbowFlexionDeg: Double?,
    /** Frontal-plane projection of the hand in arm lengths, shoulder at origin. */
    val hand: Pt,
    /** Frontal-plane projection of the elbow in arm lengths. */
    val elbow: Pt,
    /** Forearm sensor orientation in the body frame (needs the forearm axis). */
    val forearmOrientation: Quat?,
)

sealed class AccumulateStatus {
    data class Collecting(
        val progress: Float,
    ) : AccumulateStatus()

    data object Moving : AccumulateStatus()

    data object Done : AccumulateStatus()
}

/** Collects samples while the patient holds a calibration pose still. */
class PoseAccumulator {
    private val upperQuats = mutableListOf<Quat>()

    private val forearmQuats = mutableListOf<Quat>()

    internal val upperSamples: List<Quat> get() = upperQuats

    internal val forearmSamples: List<Quat> get() = forearmQuats

    fun clear() {
        upperQuats.clear()
        forearmQuats.clear()
    }

    fun progress(): Float = minOf(upperQuats.size.toFloat() / SAMPLES_PER_POSE.toFloat(), 1.0f)

    /** Push a sample; restarts automatically if the arm moves. */
    fun push(
        upper: Quat,
        forearm: Quat?,
    ): AccumulateStatus {
        val first = upperQuats.firstOrNull()
        if (first != null) {
            // Compare gravity as seen by the sensor: spread means the arm moved.
            val a = first.conjugate().rotate(Vec3.DOWN)
            val b = upper.conjugate().rotate(Vec3.DOWN)
            if (a.angleTo(b).toDegrees() > STILLNESS_LIMIT_DEG) {
                clear()
                upperQuats.add(upper)
                if (forearm != null) forearmQuats.add(forearm)
                return AccumulateStatus.Moving
            }
        }
        upperQuats.add(upper)
        if (forearm != null) forearmQuats.add(forearm)
        return if (upperQuats.size >= SAMPLES_PER_POSE) {
            AccumulateStatus.Done
        } else {
            AccumulateStatus.Collecting(progress())
        }
    }

    fun hasForearm(): Boolean = forearmQuats.size * 2 >= upperQuats.size && forearmQuats.isNotEmpty()
}

private fun meanAxis(
    samples: List<Quat>,
    world: Vec3,
): Vec3? = samples.fold(Vec3.ZERO) { acc, q -> acc + q.conjugate().rotate(world) }.normalized()

data class RestCapture(
    val upperAxis: Vec3,
    val forearmAxis: Vec3?,
    /** Upper sensor orientation at rest (used for the heading fallback). */
    val upperRest: Quat,
)

/** Step 1: arm hanging at the side. */
fun captureRest(acc: PoseAccumulator): RestCapture? {
    if (acc.upperSamples.size < SAMPLES_PER_POSE) return null
    return RestCapture(
        upperAxis = meanAxis(acc.upperSamples, Vec3.DOWN) ?: return null,
        forearmAxis = if (acc.hasForearm()) meanAxis(acc.forearmSamples, Vec3.DOWN) else null,
        upperRest = acc.upperSamples.lastOrNull() ?: return null,
    )
}

/** Why the forward pose was refused; [message] is the hint shown to the user. */
sealed class ForwardPoseError(
    val message: String,
) {
    data class NotRaisedEnough(
        val elevationDeg: Double,
    ) : ForwardPoseError("Raise the arm further forward (now ${formatNoDecimals(elevationDeg)} deg, need at least 25 deg).")

    data class ElbowBent(
        val tiltDifferenceDeg: Double,
    ) : ForwardPoseError("Keep the elbow straight: the two sensors differ by ${formatNoDecimals(tiltDifferenceDeg)} deg in tilt.")

    final override fun toString(): String = message
}

/** Result of [captureForward] (Rust `Result<Calibration, ForwardPoseError>`). */
sealed class ForwardCaptureResult {
    data class Ok(
        val calibration: Calibration,
    ) : ForwardCaptureResult()

    data class Err(
        val error: ForwardPoseError,
    ) : ForwardCaptureResult()
}

/** Step 2: arm raised forward with the elbow straight. */
fun captureForward(
    rest: RestCapture,
    acc: PoseAccumulator,
): ForwardCaptureResult {
    var sumUCos = 0.0
    var sumUSin = 0.0
    var sumFCos = 0.0
    var sumFSin = 0.0
    var elevU = 0.0
    var elevF = 0.0
    val n = maxOf(acc.upperSamples.size, 1).toDouble()
    for (q in acc.upperSamples) {
        val d = q.rotate(rest.upperAxis)
        elevU += d.angleTo(Vec3.DOWN).toDegrees()
        val h = atan2(d.y, d.x)
        sumUCos += cos(h)
        sumUSin += sin(h)
    }
    elevU /= n
    if (elevU < 25.0) {
        return ForwardCaptureResult.Err(ForwardPoseError.NotRaisedEnough(elevU))
    }
    val forwardHeading = atan2(sumUSin, sumUCos)
    var forearmYawOffset = 0.0
    val axis = rest.forearmAxis
    if (axis != null && acc.hasForearm()) {
        val m = acc.forearmSamples.size.toDouble()
        for (q in acc.forearmSamples) {
            val d = q.rotate(axis)
            elevF += d.angleTo(Vec3.DOWN).toDegrees()
            val h = atan2(d.y, d.x)
            sumFCos += cos(h)
            sumFSin += sin(h)
        }
        elevF /= m
        if (abs(elevU - elevF) > 20.0) {
            return ForwardCaptureResult.Err(ForwardPoseError.ElbowBent(abs(elevU - elevF)))
        }
        forearmYawOffset = wrapAngle(forwardHeading - atan2(sumFSin, sumFCos))
    }
    return ForwardCaptureResult.Ok(
        Calibration(
            upperAxis = rest.upperAxis,
            forearmAxis = rest.forearmAxis,
            forwardHeading = forwardHeading,
            forearmYawOffset = forearmYawOffset,
            headingMeasured = true,
        ),
    )
}

/**
 * Rest-only calibration: elevation is exact, heading is estimated by assuming the upper sensor's
 * board normal (+Z) faces laterally (away from the body).
 */
fun calibrationWithoutForwardPose(
    rest: RestCapture,
    side: Side,
): Calibration {
    val lateral = rest.upperRest.rotate(Vec3.Z)
    val lateralHeading = horizontalHeading(lateral, 0.2) ?: 0.0
    return Calibration(
        upperAxis = rest.upperAxis,
        forearmAxis = rest.forearmAxis,
        forwardHeading = wrapAngle(lateralHeading + side.sign * HALF_PI),
        forearmYawOffset = 0.0,
        headingMeasured = false,
    )
}

/** Exponential smoothing for the 20 Hz hand position. */
class Smoother {
    private var value: Pt? = null

    fun update(
        sample: Pt,
        alpha: Double,
    ): Pt {
        val v = value
        val next =
            if (v != null) {
                Pt(v.x + alpha * (sample.x - v.x), v.y + alpha * (sample.y - v.y))
            } else {
                sample
            }
        value = next
        return next
    }

    fun reset() {
        value = null
    }
}

/** Rust `format!("{:.0}", x)`: ties round to even on the exact binary value; the sign is kept. */
private fun formatNoDecimals(x: Double): String = when {
    x.isNaN() -> "NaN"
    x.isInfinite() -> if (x > 0.0) "inf" else "-inf"
    else -> {
        val digits = BigDecimal(abs(x)).setScale(0, RoundingMode.HALF_EVEN).toPlainString()
        if (x.signum() < 0.0) "-$digits" else digits
    }
}
