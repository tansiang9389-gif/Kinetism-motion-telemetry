package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.toRadians
import com.kinetism.domain.math.wrapAngle
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tan

/*
 * 3D arm model: forward kinematics and the orbit camera used by the 3D view (desktop `arm3d.rs`).
 *
 * Everything here is derived from segment *orientations*. No IMU position is integrated, so
 * absolute hand position is never measured: the wrist is placed by chaining the two segment
 * directions from a fixed shoulder, using the same fixed segment-length split as the 2D game
 * (UPPER_SHARE).
 *
 * Body frame (after calibration): x = patient's right, y = forward, z = up. Units are arm lengths
 * (acromion to wrist = 1.0).
 *
 * Known limits, shown in the UI as well:
 * - The shoulder is fixed at the origin. There is no trunk sensor, so trunk lean or
 *   shoulder-girdle movement is not visible.
 * - There is no hand sensor. The hand and blade are rigidly aligned with the forearm, so their
 *   orientation is inferred, not measured wrist articulation.
 */

/** Length of the drawn hand beyond the wrist (arm lengths). Inferred, not measured. */
const val HAND_LENGTH: Double = 0.12

/** Length of the virtual blade beyond the hand (arm lengths). */
const val BLADE_LENGTH: Double = 0.30

const val MIN_DISTANCE: Double = 1.4
const val MAX_DISTANCE: Double = 8.0
private const val MAX_PITCH = 1.45
private const val NEAR_PLANE = 0.05

data class ArmSkeleton(
    val shoulder: Vec3,
    val elbow: Vec3,
    val wrist: Vec3,
    /** End of the drawn hand (inferred: continues the forearm axis). */
    val handTip: Vec3,
    /** End of the virtual blade. */
    val bladeTip: Vec3,
    val upperDir: Vec3,
    val forearmDir: Vec3,
    /**
     * Unit vector out of the palm side of the hand. Display only: it is the neutral palm
     * direction turned by the estimated forearm rotation.
     */
    val palmNormal: Vec3,
    /**
     * Unit vector along the thumb side of the hand (perpendicular to the forearm and the palm
     * normal). Display only, like [palmNormal].
     */
    val thumbDir: Vec3,
    /**
     * `false` when no forearm sensor reports: the forearm then simply continues the upper arm and
     * must not be read as a measurement.
     */
    val forearmMeasured: Boolean,
)

/**
 * Neutral (mid-position, thumb forward) palm direction for a forearm pointing along [forearmDir]:
 * medial, projected perpendicular to the forearm.
 */
internal fun neutralPalmNormal(
    forearmDir: Vec3,
    side: Side,
): Vec3 {
    val medial = Vec3.X.scale(-side.sign)
    for (reference in listOf(medial, Vec3.Y)) {
        val perpendicular = reference - forearmDir.scale(reference.dot(forearmDir))
        val n = perpendicular.normalized()
        if (n != null) return n
    }
    return Vec3.X
}

/**
 * Chain the two segments from the shoulder.
 *
 * [forearmDir] is `null` when the forearm sensor is missing. [pronationDeg] is the estimated
 * forearm rotation (pronation positive, supination negative) or `null` when it is unknown or
 * unreliable.
 */
fun skeleton(
    upperDir: Vec3,
    forearmDir: Vec3?,
    pronationDeg: Double?,
    side: Side,
): ArmSkeleton {
    val upper = upperDir.normalized() ?: Vec3.DOWN
    val forearmMeasured = forearmDir != null
    val forearm = forearmDir?.normalized() ?: upper
    val shoulder = Vec3.ZERO
    val elbow = upper.scale(UPPER_SHARE)
    val wrist = elbow + forearm.scale(1.0 - UPPER_SHARE)
    val handTip = wrist + forearm.scale(HAND_LENGTH)
    val bladeTip = handTip + forearm.scale(BLADE_LENGTH)
    val neutral = neutralPalmNormal(forearm, side)
    // Pronation is a rotation about the distal axis, with the sign flipped for the right arm.
    val pronation = pronationDeg?.takeIf { it.isFinite() } ?: 0.0
    val twist = Quat.fromAxisAngle(forearm, -side.sign * pronation.toRadians())
    val palmNormal = twist.rotate(neutral)
    // Mid-position, hanging arm: palm medial, thumb forward. Mirrored per arm.
    val thumbDir = forearm.cross(palmNormal).scale(side.sign).normalized() ?: Vec3.Y
    return ArmSkeleton(
        shoulder = shoulder,
        elbow = elbow,
        wrist = wrist,
        handTip = handTip,
        bladeTip = bladeTip,
        upperDir = upper,
        forearmDir = forearm,
        palmNormal = palmNormal,
        thumbDir = thumbDir,
        forearmMeasured = forearmMeasured,
    )
}

/**
 * Like [skeleton], but the palm direction comes from the forearm's full orientation (shoulder
 * rotation, elbow and forearm roll together) instead of being re-derived from the forearm
 * direction and a rotation angle. [palmHint] is projected perpendicular to the forearm.
 */
fun skeletonWithHand(
    upperDir: Vec3,
    forearmDir: Vec3?,
    palmHint: Vec3,
    side: Side,
): ArmSkeleton {
    val sk = skeleton(upperDir, forearmDir, null, side)
    val f = sk.forearmDir
    val n = (palmHint - f.scale(palmHint.dot(f))).normalized() ?: return sk
    return sk.copy(
        palmNormal = n,
        thumbDir = f.cross(n).scale(side.sign).normalized() ?: sk.thumbDir,
    )
}

/** The reference pose shown beside the live arm: arm hanging, elbow straight. */
fun neutralSkeleton(side: Side): ArmSkeleton = skeleton(Vec3.DOWN, Vec3.DOWN, 0.0, side)

/** Distance from [point] to the segment [a]-[b]. */
fun segmentPointDistance(
    a: Vec3,
    b: Vec3,
    point: Vec3,
): Double {
    val ab = b - a
    val len2 = ab.dot(ab)
    if (len2 < 1e-12) return (point - a).length()
    val t = ((point - a).dot(ab) / len2).coerceIn(0.0, 1.0)
    return (point - (a + ab.scale(t))).length()
}

data class Projected(
    /** Pixels from the viewport centre; x right, y down. */
    val x: Double,
    val y: Double,
    /** Distance along the view direction (arm lengths); larger is farther. */
    val depth: Double,
)

/** Camera basis vectors in the body frame. */
data class CameraBasis(
    val right: Vec3,
    val up: Vec3,
    val forward: Vec3,
)

/**
 * Orbit camera around a target point. At `yaw = 0, pitch = 0` it looks from behind the patient,
 * so the patient's right is screen right (the same mirror convention as the 2D game).
 * The no-argument constructor is the desktop `OrbitCamera::default()`.
 */
data class OrbitCamera(
    var yaw: Double = 0.45,
    var pitch: Double = 0.25,
    var distance: Double = 3.6,
    var target: Vec3 = Vec3(0.0, 0.25, -0.2),
    var fovDeg: Double = 40.0,
) {
    fun orbit(
        dYaw: Double,
        dPitch: Double,
    ) {
        if (dYaw.isFinite()) {
            yaw = wrapAngle(yaw + dYaw)
        }
        if (dPitch.isFinite()) {
            pitch = (pitch + dPitch).coerceIn(-MAX_PITCH, MAX_PITCH)
        }
    }

    /** Multiplicative zoom: positive [amount] moves closer. */
    fun zoom(amount: Double) {
        if (amount.isFinite()) {
            distance = (distance * exp(-amount)).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        }
    }

    private fun directionToCamera(): Vec3 = Vec3(sin(yaw) * cos(pitch), -cos(yaw) * cos(pitch), sin(pitch))

    fun position(): Vec3 = target + directionToCamera().scale(distance)

    fun basis(): CameraBasis {
        val forward = -directionToCamera()
        val right = forward.cross(Vec3.Z).normalized() ?: Vec3.X
        val up = right.cross(forward)
        return CameraBasis(right, up, forward)
    }

    /**
     * Perspective projection into a viewport of the given pixel height. `null` when the point is
     * behind the near plane.
     */
    fun project(
        p: Vec3,
        viewportHeight: Double,
    ): Projected? {
        val (right, up, forward) = basis()
        val v = p - position()
        val depth = v.dot(forward)
        if (depth < NEAR_PLANE || !depth.isFinite()) return null
        val focal = (viewportHeight * 0.5) / tan(fovDeg.toRadians() * 0.5)
        return Projected(
            x = v.dot(right) / depth * focal,
            y = -v.dot(up) / depth * focal,
            depth = depth,
        )
    }

    companion object {
        /** Straight-behind view: the 2D game's orientation. */
        fun behind(): OrbitCamera = OrbitCamera(yaw = 0.0, pitch = 0.0)
    }
}
