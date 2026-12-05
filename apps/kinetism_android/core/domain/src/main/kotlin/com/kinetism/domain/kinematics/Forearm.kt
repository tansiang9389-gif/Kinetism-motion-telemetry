package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.toDegrees
import com.kinetism.domain.math.wrapAngle
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2

/*
 * Forearm pronation/supination ("Forearm Rotation") from the two IMUs (desktop `forearm.rs`).
 *
 * Method:
 * 1. Put the forearm sensor's world frame into the upper sensor's world frame with the calibrated
 *    yaw offset, then take the forearm orientation relative to the upper arm:
 *    `rel = upper^-1 * forearm`. Moving the whole arm at the shoulder rotates both sensors
 *    equally and cancels out.
 * 2. With the forearm in its neutral position (thumb forward, elbow straight) store
 *    `relNeutral`. Later `delta = relNeutral^-1 * rel` is the forearm's rotation since neutral,
 *    in the forearm sensor's own frame.
 * 3. Swing-twist decomposition of `delta` about the forearm's distal axis (from the rest
 *    calibration, in sensor coordinates). The twist angle is the rotation about the forearm's own
 *    long axis. Elbow flexion has its hinge perpendicular to that axis, so it falls into the
 *    swing part.
 *
 * This is not wrist flexion, extension or deviation: no sensor sits on the hand, so those are not
 * measured at all.
 *
 * Limits: neither sensor has a magnetometer, so the yaw between the two sensors slowly drifts and
 * shows up as apparent forearm rotation. Capture the neutral position again when the reading at
 * neutral is no longer ~0.
 */

/**
 * Readings are ignored (not scored) when the rest of the forearm's motion (elbow flexion and any
 * other swing) is this large: twist is then ill-defined.
 */
const val MAX_SWING_DEG: Double = 160.0

/** Below this magnitude the forearm counts as neutral. */
const val NEUTRAL_DEADBAND_DEG: Double = 3.0

const val NEUTRAL_SAMPLES: Int = 20

/** Spread (deg) allowed between samples while the neutral position is held. */
const val NEUTRAL_STILLNESS_DEG: Double = 3.0

enum class RotationDirection(
    val label: String,
) {
    PRONATION("Pronation"),
    SUPINATION("Supination"),
    NEUTRAL("Neutral"),
}

enum class Unreliable(
    val label: String,
) {
    /** Neutral position not captured yet. */
    NOT_CALIBRATED("Set the forearm neutral position first"),

    /** No forearm orientation arrived. */
    NO_FOREARM_SENSOR("Forearm sensor not reporting"),

    /** The forearm's other motion is so large that its twist is ill-defined. */
    SWING_TOO_LARGE("Forearm rotation unreliable at this elbow angle"),

    /** The quaternions were not valid unit rotations. */
    INVALID_DATA("Invalid sensor data"),
}

data class ForearmRotation(
    /** Pronation positive, supination negative, in (-180, 180]. */
    val angleDeg: Double,
    val direction: RotationDirection,
    /** Rotation of the forearm other than its own twist (mostly elbow flexion). */
    val swingDeg: Double,
)

/** Result of [RotationCalibration.estimate] (Rust `Result<ForearmRotation, Unreliable>`). */
sealed class RotationResult {
    data class Ok(
        val rotation: ForearmRotation,
    ) : RotationResult()

    data class Err(
        val reason: Unreliable,
    ) : RotationResult()
}

/** Swing-twist decomposition: twist about the axis in (-pi, pi], and the remaining swing. */
data class SwingTwist(
    val twistRad: Double,
    val swingDeg: Double,
)

fun directionOf(angleDeg: Double): RotationDirection = when {
    angleDeg > NEUTRAL_DEADBAND_DEG -> RotationDirection.PRONATION
    angleDeg < -NEUTRAL_DEADBAND_DEG -> RotationDirection.SUPINATION
    else -> RotationDirection.NEUTRAL
}

/** Forearm orientation relative to the upper arm, both in the upper sensor's world frame. */
fun relativeOrientation(
    upper: Quat,
    forearm: Quat,
    yawOffset: Double,
): Quat? {
    val u = upper.normalized() ?: return null
    val f = forearm.normalized() ?: return null
    val inUpperWorld = Quat.fromAxisAngle(Vec3.Z, yawOffset) * f
    return (u.conjugate() * inUpperWorld).normalized()
}

/**
 * Swing-twist decomposition of [delta] about [axis] (unit, in the frame [delta] is expressed in).
 */
fun swingTwist(
    delta: Quat,
    axis: Vec3,
): SwingTwist? {
    val a = axis.normalized() ?: return null
    val unit = delta.normalized() ?: return null
    // q and -q are the same rotation: use the one with w >= 0 so angles stay in range.
    val d = if (unit.w < 0.0) Quat(-unit.w, -unit.x, -unit.y, -unit.z) else unit
    val along = Vec3(d.x, d.y, d.z).dot(a)
    // No twist part means a half-turn about an axis perpendicular to `axis`: all swing, twist undefined.
    val twist =
        Quat(d.w, a.x * along, a.y * along, a.z * along).normalized()
            ?: return SwingTwist(0.0, 180.0)
    val twistRad = wrapAngle(2.0 * atan2(along, d.w))
    val swing = (d * twist.conjugate()).normalized() ?: return null
    val swingDeg = (2.0 * acos(abs(swing.w).coerceIn(0.0, 1.0))).toDegrees()
    return SwingTwist(twistRad, swingDeg)
}

/** Forearm neutral captured for the rotation estimate. Build it with [RotationCalibration.create]. */
class RotationCalibration private constructor(
    /** Forearm orientation relative to the upper arm at the neutral position. */
    private val neutralRel: Quat,
    /** Forearm distal axis in the forearm sensor's frame. */
    private val axis: Vec3,
    /** Yaw that maps forearm-sensor world vectors into the upper sensor's world frame. */
    private val yawOffset: Double,
    /** Where the palm points in the forearm sensor's frame (from the neutral capture). */
    val palmSensor: Vec3?,
) {
    /** Attach the palm direction measured at the neutral capture. */
    fun withPalm(palmSensor: Vec3?): RotationCalibration = RotationCalibration(neutralRel, axis, yawOffset, palmSensor?.normalized())

    /** Estimate the forearm rotation for one pair of sensor orientations. */
    fun estimate(
        upper: Quat,
        forearm: Quat?,
        side: Side,
    ): RotationResult {
        val f = forearm ?: return RotationResult.Err(Unreliable.NO_FOREARM_SENSOR)
        val rel = relativeOrientation(upper, f, yawOffset) ?: return RotationResult.Err(Unreliable.INVALID_DATA)
        val delta = neutralRel.conjugate() * rel
        val parts = swingTwist(delta, axis) ?: return RotationResult.Err(Unreliable.INVALID_DATA)
        if (parts.swingDeg > MAX_SWING_DEG) return RotationResult.Err(Unreliable.SWING_TOO_LARGE)
        // Positive twist about the distal axis is supination for the right arm.
        val angleDeg = -side.sign * parts.twistRad.toDegrees()
        return RotationResult.Ok(
            ForearmRotation(
                angleDeg = angleDeg,
                direction = directionOf(angleDeg),
                swingDeg = parts.swingDeg,
            ),
        )
    }

    companion object {
        /** Build from a captured neutral relative orientation; `null` for invalid inputs. */
        fun create(
            neutralRel: Quat,
            forearmAxis: Vec3,
            yawOffset: Double,
        ): RotationCalibration? = RotationCalibration(
            neutralRel = neutralRel.normalized() ?: return null,
            axis = forearmAxis.normalized() ?: return null,
            yawOffset = yawOffset,
            palmSensor = null,
        )
    }
}

sealed class NeutralStatus {
    data class Collecting(
        val progress: Float,
    ) : NeutralStatus()

    /** The forearm moved: collection restarted. */
    data object Moving : NeutralStatus()

    data class Done(
        val mean: Quat,
    ) : NeutralStatus()
}

/** Collects relative orientations while the neutral position is held still. */
class NeutralAccumulator {
    private val samples = mutableListOf<Quat>()

    fun progress(): Float = minOf(samples.size.toFloat() / NEUTRAL_SAMPLES.toFloat(), 1.0f)

    fun push(rel: Quat): NeutralStatus {
        val unit = rel.normalized()
        if (unit == null) {
            samples.clear()
            return NeutralStatus.Moving
        }
        val first = samples.firstOrNull()
        if (first != null) {
            val spread =
                (first.conjugate() * unit).normalized()?.let { d ->
                    (2.0 * acos(abs(d.w).coerceIn(0.0, 1.0))).toDegrees()
                } ?: 180.0
            if (spread > NEUTRAL_STILLNESS_DEG) {
                samples.clear()
                samples.add(unit)
                return NeutralStatus.Moving
            }
        }
        samples.add(unit)
        if (samples.size < NEUTRAL_SAMPLES) {
            return NeutralStatus.Collecting(progress())
        }
        // Mean of nearby quaternions: align hemispheres, sum, normalise.
        val head = samples[0]
        var sumW = 0.0
        var sumX = 0.0
        var sumY = 0.0
        var sumZ = 0.0
        for (q in samples) {
            val sign = if (head.w * q.w + head.x * q.x + head.y * q.y + head.z * q.z < 0.0) -1.0 else 1.0
            sumW += sign * q.w
            sumX += sign * q.x
            sumY += sign * q.y
            sumZ += sign * q.z
        }
        samples.clear()
        val mean = Quat(sumW, sumX, sumY, sumZ).normalized()
        return if (mean != null) NeutralStatus.Done(mean) else NeutralStatus.Moving
    }
}
