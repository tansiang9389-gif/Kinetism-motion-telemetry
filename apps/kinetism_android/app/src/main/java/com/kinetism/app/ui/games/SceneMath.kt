package com.kinetism.app.ui.games

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.kinematics.ArmState
import com.kinetism.domain.kinematics.OrbitCamera
import com.kinetism.domain.kinematics.UPPER_SHARE
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.toDegrees
import com.kinetism.domain.math.toRadians
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * Pure 3D helpers of the game screen: the per-frame camera projection (the domain OrbitCamera's
 * projection without per-point allocation), the ray under a finger, and the simulator's reach
 * (inverse kinematics that puts the virtual wrist on a 3D point).
 */

/** Same near plane as the domain [OrbitCamera.project]. */
private const val NEAR_PLANE = 0.05

/**
 * [OrbitCamera.project] for a whole frame: the camera basis is computed once by [setup], then
 * every [project] writes its result into [x], [y] (pixels, viewport origin top left), [scale]
 * (pixels per arm length at that depth) and [depth], allocating nothing. The field of view spans
 * the shorter side of the screen (the domain camera's `viewportHeight`), so an upright phone
 * shows as much of the body across as a sideways one shows up and down.
 */
class Projector {
    var eyeX: Double = 0.0
        private set
    var eyeY: Double = 0.0
        private set
    var eyeZ: Double = 0.0
        private set
    private var rx = 1.0
    private var ry = 0.0
    private var rz = 0.0
    private var ux = 0.0
    private var uy = 0.0
    private var uz = 1.0
    private var fx = 0.0
    private var fy = 1.0
    private var fz = 0.0
    private var cameraDistance = 3.6

    var focal: Double = 1.0
        private set
    var centerX: Float = 0f
        private set
    var centerY: Float = 0f
        private set
    var ready: Boolean = false
        private set

    var x: Float = 0f
        private set
    var y: Float = 0f
        private set
    var scale: Float = 0f
        private set
    var depth: Double = 0.0
        private set

    /** Unit vector toward the light: upper left, toward the viewer (desktop `light_direction`). */
    var lightX: Double = 0.0
        private set
    var lightY: Double = 0.0
        private set
    var lightZ: Double = 1.0
        private set

    val eye: Vec3 get() = Vec3(eyeX, eyeY, eyeZ)

    fun setup(
        camera: OrbitCamera,
        width: Float,
        height: Float,
    ) {
        val position = camera.position()
        val basis = camera.basis()
        eyeX = position.x
        eyeY = position.y
        eyeZ = position.z
        rx = basis.right.x
        ry = basis.right.y
        rz = basis.right.z
        ux = basis.up.x
        uy = basis.up.y
        uz = basis.up.z
        fx = basis.forward.x
        fy = basis.forward.y
        fz = basis.forward.z
        cameraDistance = camera.distance
        focal = (min(width, height) * 0.5) / tan(camera.fovDeg.toRadians() * 0.5)
        centerX = width / 2f
        centerY = height / 2f
        val light = (basis.up.scale(0.7) - basis.right.scale(0.45) - basis.forward.scale(0.6)).normalized() ?: Vec3.Z
        lightX = light.x
        lightY = light.y
        lightZ = light.z
        ready = width > 0f && height > 0f
    }

    /** Projects a body-frame point; `false` when it is behind the near plane. */
    fun project(
        px: Double,
        py: Double,
        pz: Double,
    ): Boolean {
        val vx = px - eyeX
        val vy = py - eyeY
        val vz = pz - eyeZ
        val d = vx * fx + vy * fy + vz * fz
        if (d < NEAR_PLANE || !d.isFinite()) return false
        x = (centerX + (vx * rx + vy * ry + vz * rz) / d * focal).toFloat()
        y = (centerY - (vx * ux + vy * uy + vz * uz) / d * focal).toFloat()
        scale = (focal / d).toFloat()
        depth = d
        return true
    }

    fun project(p: Vec3): Boolean = project(p.x, p.y, p.z)

    /** Fade with distance for a depth cue (desktop `Scene::fade`). */
    fun fade(depth: Double): Float {
        val near = max(cameraDistance - 1.5, 0.5)
        return (1.0 - ((depth - near) / 4.0).coerceIn(0.0, 0.55)).toFloat()
    }

    /** Unnormalised direction of the ray under a pixel (unit depth along the view direction). */
    fun ray(
        sx: Float,
        sy: Float,
    ): Vec3 {
        val a = (sx - centerX) / focal
        val b = -(sy - centerY) / focal
        return Vec3(fx + rx * a + ux * b, fy + ry * a + uy * b, fz + rz * a + uz * b)
    }

    /** The point under a pixel at the depth of [anchor] (the plane through it facing the camera). */
    fun pointAtDepthOf(
        sx: Float,
        sy: Float,
        anchor: Vec3,
    ): Vec3? {
        val depthOfAnchor = (anchor.x - eyeX) * fx + (anchor.y - eyeY) * fy + (anchor.z - eyeZ) * fz
        if (depthOfAnchor < NEAR_PLANE || !depthOfAnchor.isFinite()) return null
        return eye + ray(sx, sy).scale(depthOfAnchor)
    }

    /** Distance from [p] to the ray under a pixel. */
    fun distanceToRay(
        sx: Float,
        sy: Float,
        p: Vec3,
    ): Double {
        val dir = ray(sx, sy).normalized() ?: return Double.POSITIVE_INFINITY
        val w = p - eye
        val along = w.dot(dir)
        return (w - dir.scale(along)).length()
    }
}

/** Nearest and farthest wrist distance the simulated arm reaches (elbow bent about 140°, nearly straight). */
const val SIM_MIN_REACH: Double = 0.34
const val SIM_MAX_REACH: Double = 0.995

private fun perpendicular(
    axis: Vec3,
    hint: Vec3,
): Vec3 {
    for (h in arrayOf(hint, Vec3.Y, Vec3.Z, Vec3.X)) {
        val p = (h - axis.scale(h.dot(axis))).normalized()
        if (p != null) return p
    }
    return Vec3.X
}

/**
 * Joint state that puts the simulated wrist on [target] (body frame, arm lengths): the elbow bends
 * as much as the distance needs (clamped to [SIM_MIN_REACH]..[SIM_MAX_REACH]), and the elbow hangs
 * down and slightly out, as a relaxed arm does. Simulator only: real sensor data is never fitted.
 */
fun reachState(
    target: Vec3,
    side: Side,
): ArmState {
    val a = UPPER_SHARE
    val b = 1.0 - UPPER_SHARE
    val dir = target.normalized() ?: Vec3.DOWN
    val raw = target.length()
    val d = if (raw.isFinite()) raw.coerceIn(SIM_MIN_REACH, SIM_MAX_REACH) else SIM_MAX_REACH
    val elbow = acos(((d * d - a * a - b * b) / (2.0 * a * b)).coerceIn(-1.0, 1.0))
    val shoulder = acos(((a * a + d * d - b * b) / (2.0 * a * d)).coerceIn(-1.0, 1.0))
    val swivel = perpendicular(dir, Vec3(side.sign * 0.3, 0.0, -1.0))
    val upper = (dir.scale(cos(shoulder)) + swivel.scale(sin(shoulder))).normalized() ?: dir
    val forearm = (dir.scale(d) - upper.scale(a)).normalized() ?: upper
    // The elbow hinge bends the forearm toward the humerus frame's +y.
    val bend = (forearm - upper.scale(forearm.dot(upper))).normalized() ?: perpendicular(upper, Vec3.Y)
    return ArmState(humerus = frameRotation(upper, bend), elbowDeg = elbow.toDegrees(), pronationDeg = 0.0)
}

/** Rotation taking the humerus segment frame (long axis -z, hinge plane +y) onto [upper] and [bend]. */
private fun frameRotation(
    upper: Vec3,
    bend: Vec3,
): Quat {
    val c = upper.cross(bend)
    // Columns: x -> c, y -> bend, z -> -upper.
    val m00 = c.x
    val m01 = bend.x
    val m02 = -upper.x
    val m10 = c.y
    val m11 = bend.y
    val m12 = -upper.y
    val m20 = c.z
    val m21 = bend.z
    val m22 = -upper.z
    val trace = m00 + m11 + m22
    val q =
        when {
            trace > 0.0 -> {
                val s = sqrt(trace + 1.0) * 2.0
                Quat(0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
            }

            m00 > m11 && m00 > m22 -> {
                val s = sqrt(1.0 + m00 - m11 - m22) * 2.0
                Quat((m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s)
            }

            m11 > m22 -> {
                val s = sqrt(1.0 + m11 - m00 - m22) * 2.0
                Quat((m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s)
            }

            else -> {
                val s = sqrt(1.0 + m22 - m00 - m11) * 2.0
                Quat((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s)
            }
        }
    return q.normalized() ?: Quat.IDENTITY
}

/** Moves [from] toward [to] by at most [maxStep] (arm lengths). */
fun approach(
    from: Vec3,
    to: Vec3,
    maxStep: Double,
): Vec3 {
    val delta = to - from
    val dist = delta.length()
    if (!dist.isFinite() || dist <= maxStep || dist < 1e-9) return to
    return from + delta.scale(maxStep / dist)
}
