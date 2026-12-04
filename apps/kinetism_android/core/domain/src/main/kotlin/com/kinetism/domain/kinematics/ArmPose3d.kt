package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.toDegrees
import com.kinetism.domain.math.toRadians
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * Joint-space arm model (desktop `armpose.rs`): shoulder (3 degrees of freedom), elbow hinge and
 * forearm rotation, with forward kinematics. One chain, shared by the simulator, the PNF
 * patterns, the game and the 3D view.
 *
 * Body frame: x = patient's right, y = forward, z = up. Arm lengths are the patient's
 * (acromion-wrist = 1.0, upper arm UPPER_SHARE); segment lengths never change.
 *
 * Hierarchy: shoulder -> humerus -> elbow (hinge) -> forearm -> wrist -> hand.
 *
 * Shoulder, as in the ISB plane-of-elevation description, applied in order:
 * 1. plane of elevation `planeDeg` (0 = abduction, 90 = flexion, 180 = horizontal adduction across
 *    the body, negative = behind the body),
 * 2. elevation `elevationDeg` (0 = arm hanging, 90 = horizontal, 180 = overhead) about the
 *    horizontal axis perpendicular to that plane,
 * 3. axial rotation `axialDeg` about the humerus's own long axis (external rotation positive).
 *
 * Elbow: a hinge about the humerus's lateral axis. In anatomical position flexion brings the
 * forearm forward, and the hinge axis then turns with the humerus, so the bending plane always
 * follows the shoulder's axial rotation instead of being invented per pose.
 *
 * Forearm rotation (pronation positive) turns the forearm about its own long axis. It moves the
 * palm only; it cannot move the wrist.
 *
 * Hardware note: two IMUs report segment orientations, nothing else. This model is driven either
 * by those measurements (through the calibration) or by the simulator. Measured data is never
 * "corrected" to fit this model.
 */

/**
 * Anatomical shoulder/elbow/forearm angles. The same numbers describe the mirrored pose on the
 * left arm: side-dependent signs are built in below.
 */
data class JointPose(
    val planeDeg: Double,
    val elevationDeg: Double,
    /** Humeral rotation about its long axis, external positive. */
    val axialDeg: Double,
    /** 0 = straight elbow. */
    val elbowDeg: Double,
    /** Pronation positive, supination negative. */
    val pronationDeg: Double,
) {
    /** Humerus orientation: segment frame (long axis = down) to body frame. */
    fun humerus(side: Side): Quat {
        val plane = planeDeg.toRadians()
        val direction = Vec3(side.sign * cos(plane), sin(plane), 0.0)
        // Elevation turns the down-pointing arm toward `direction`.
        val swing = Quat.fromAxisAngle(Vec3.DOWN.cross(direction), elevationDeg.toRadians())
        // External rotation turns the front of the arm outward: positive about "down" for the
        // right arm, mirrored for the left.
        val axial = Quat.fromAxisAngle(Vec3.DOWN, side.sign * axialDeg.toRadians())
        return swing * axial
    }

    fun state(side: Side): ArmState = ArmState(
        humerus = humerus(side),
        elbowDeg = elbowDeg,
        pronationDeg = pronationDeg,
    )

    companion object {
        val REST =
            JointPose(
                planeDeg = 0.0,
                elevationDeg = 0.0,
                axialDeg = 0.0,
                elbowDeg = 0.0,
                pronationDeg = 0.0,
            )
    }
}

/** Plausible ranges `(low, high)` for simulated poses. Real sensor data is never clamped. */
data class JointLimits(
    val elevation: Pair<Double, Double>,
    val axial: Pair<Double, Double>,
    val elbow: Pair<Double, Double>,
    val pronation: Pair<Double, Double>,
) {
    fun clamp(pose: JointPose): JointPose {
        fun fix(
            v: Double,
            range: Pair<Double, Double>,
            fallback: Double,
        ): Double = if (v.isFinite()) v.coerceIn(range.first, range.second) else fallback

        return JointPose(
            planeDeg = if (pose.planeDeg.isFinite()) pose.planeDeg else 0.0,
            elevationDeg = fix(pose.elevationDeg, elevation, 0.0),
            axialDeg = fix(pose.axialDeg, axial, 0.0),
            elbowDeg = fix(pose.elbowDeg, elbow, 0.0),
            pronationDeg = fix(pose.pronationDeg, pronation, 0.0),
        )
    }

    companion object {
        val DEFAULT =
            JointLimits(
                elevation = 0.0 to 180.0,
                axial = -90.0 to 90.0,
                // No hyperextension, and no flexion beyond what the arm can do.
                elbow = 0.0 to 145.0,
                pronation = -90.0 to 90.0,
            )
    }
}

/**
 * The arm in the form forward kinematics needs: a shoulder orientation that can be interpolated
 * by quaternion slerp, plus elbow and forearm angles.
 */
data class ArmState(
    val humerus: Quat,
    val elbowDeg: Double,
    val pronationDeg: Double,
) {
    /** Orientation of the forearm segment before its own rotation. */
    private fun forearmSwing(): Quat = humerus * Quat.fromAxisAngle(Vec3.X, elbowDeg.toRadians())

    /** Forearm orientation including pronation/supination. */
    fun forearmOrientation(side: Side): Quat = forearmSwing() * Quat.fromAxisAngle(Vec3.DOWN, -side.sign * pronationDeg.toRadians())

    /** Long-axis directions `(upper arm, forearm)` pointing away from the shoulder. */
    fun directions(): Pair<Vec3, Vec3> = Pair(humerus.rotate(Vec3.DOWN), forearmSwing().rotate(Vec3.DOWN))

    /**
     * The arm in the body frame. The palm comes from the forearm's full orientation (humerus,
     * elbow and forearm roll), so humeral rotation and the elbow's bending plane turn the hand
     * too, not only pronation.
     */
    fun skeleton(side: Side): ArmSkeleton {
        val (upper, forearm) = directions()
        // Hanging arm, mid-position: the palm faces the body (medial).
        val palm = forearmOrientation(side).rotate(Vec3.X.scale(-side.sign))
        return skeletonWithHand(upper, forearm, palm, side)
    }
}

/**
 * Smooth value of a joint-angle trajectory at time [t].
 *
 * [keys] are `(time, value)` pairs with strictly increasing times (usually 0 to 1). Between keys
 * the value follows a monotone cubic (PCHIP), so it is continuous, has a continuous slope, never
 * overshoots a key and never reverses direction except at a key where the trajectory itself
 * turns.
 */
fun track(
    keys: List<Pair<Double, Double>>,
    t: Double,
): Double {
    val n = keys.size
    if (n == 0) return 0.0
    if (n == 1) return keys[0].second
    val tc = if (t.isFinite()) t.coerceIn(keys[0].first, keys[n - 1].first) else keys[0].first
    // Secant slopes and the tangent at each key.
    val secant = keys.zipWithNext { a, b -> (b.second - a.second) / (b.first - a.first) }
    val tangent = DoubleArray(n)
    tangent[0] = secant[0]
    tangent[n - 1] = secant[n - 2]
    for (i in 1 until n - 1) {
        if (secant[i - 1] * secant[i] > 0.0) {
            val h0 = keys[i].first - keys[i - 1].first
            val h1 = keys[i + 1].first - keys[i].first
            val w1 = 2.0 * h1 + h0
            val w2 = h1 + 2.0 * h0
            tangent[i] = (w1 + w2) / (w1 / secant[i - 1] + w2 / secant[i])
        }
    }
    val found = (0 until n - 1).firstOrNull { tc <= keys[it + 1].first }
    val i = found ?: (n - 2)
    val (t0, v0) = keys[i]
    val (t1, v1) = keys[i + 1]
    val h = t1 - t0
    val x = (tc - t0) / h
    val x2 = x * x
    val x3 = x * x * x
    return (2.0 * x3 - 3.0 * x2 + 1.0) * v0 +
        (x3 - 2.0 * x2 + x) * h * tangent[i] +
        (-2.0 * x3 + 3.0 * x2) * v1 +
        (x3 - x2) * h * tangent[i + 1]
}

/** The same keys played backwards in time (an extension from its flexion). */
fun reversedKeys(keys: List<Pair<Double, Double>>): List<Pair<Double, Double>> = keys.asReversed().map { (t, v) -> Pair(1.0 - t, v) }

/**
 * Elevation (deg from hanging) and plane of elevation (deg) of an upper-arm direction, for reading
 * back what a state means.
 */
fun elevationAndPlane(
    upperDir: Vec3,
    side: Side,
): Pair<Double, Double> {
    val elevation = upperDir.angleTo(Vec3.DOWN).toDegrees()
    val plane = atan2(upperDir.y, side.sign * upperDir.x).toDegrees()
    return Pair(elevation, plane)
}
