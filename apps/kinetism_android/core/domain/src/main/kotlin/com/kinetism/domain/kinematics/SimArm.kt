package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.toDegrees
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

private const val HALF_PI = PI / 2

/**
 * Synthesises sensor quaternions for a known arm pose (simulator and tests; desktop
 * `kinematics::SimArm`). Mutable like the desktop struct: set the angles, then read [quats].
 */
class SimArm(
    var side: Side,
) {
    var elevationDeg: Double = 0.0

    var planeDeg: Double = 0.0

    var elbowDeg: Double = 0.0

    /** Forearm rotation about its own axis: pronation positive, supination negative. */
    var pronationDeg: Double = 0.0

    /** Humeral rotation about the upper arm's long axis, external positive. */
    var axialDeg: Double = 0.0

    /** A scripted shoulder orientation that replaces elevation/plane/axial. */
    var humerus: Quat? = null

    /** Heading the patient faces in the upper sensor's world frame. */
    var facing: Double = 0.7

    /** Yaw difference between the two sensors' world frames. */
    var forearmWorldYaw: Double = -1.1

    // Sensor +X along the segment, rotated arbitrarily about it.
    var upperMount: Quat = Quat.fromTwoVectors(Vec3.X, Vec3.DOWN) * Quat.fromAxisAngle(Vec3.X, 0.4)

    var forearmMount: Quat = Quat.fromTwoVectors(Vec3.Y, Vec3.DOWN) * Quat.fromAxisAngle(Vec3.Y, -0.9)

    /** Straight-elbow pose whose hand projects onto `(x, up)` (arm lengths). */
    fun setHandTarget(
        x: Double,
        up: Double,
    ) {
        humerus = null
        var hx = x
        var z = up
        val r = sqrt(hx * hx + z * z)
        if (r > 0.999) {
            hx *= 0.999 / r
            z *= 0.999 / r
        }
        val y = sqrt(fmax(1.0 - hx * hx - z * z, 0.0))
        elevationDeg = acos((-z).coerceIn(-1.0, 1.0)).toDegrees()
        planeDeg = atan2(y, side.sign * hx).toDegrees()
        elbowDeg = 0.0
    }

    /** Take shoulder, elbow and forearm rotation from a joint-space state. */
    fun applyState(state: ArmState) {
        humerus = state.humerus
        elbowDeg = state.elbowDeg
        pronationDeg = state.pronationDeg
    }

    /** Slider control: drop any scripted shoulder orientation. */
    fun clearScriptedShoulder() {
        humerus = null
    }

    private fun bodyDirections(): Pair<Quat, Quat> {
        val state =
            ArmState(
                humerus =
                humerus ?: JointPose(
                    planeDeg = planeDeg,
                    elevationDeg = elevationDeg,
                    axialDeg = axialDeg,
                    elbowDeg = 0.0,
                    pronationDeg = 0.0,
                ).humerus(side),
                elbowDeg = elbowDeg,
                pronationDeg = pronationDeg,
            )
        return Pair(state.humerus, state.forearmOrientation(side))
    }

    /** Quaternions as the firmware would report them: `(upper, forearm)`. */
    fun quats(): Pair<Quat, Quat> {
        val (upperBody, forearmBody) = bodyDirections()
        val toWorld = Quat.fromAxisAngle(Vec3.Z, facing - HALF_PI)
        val forearmWorld = Quat.fromAxisAngle(Vec3.Z, -forearmWorldYaw)
        return Pair(
            toWorld * upperBody * upperMount,
            forearmWorld * toWorld * forearmBody * forearmMount,
        )
    }
}
