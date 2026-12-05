package com.kinetism.domain.math

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Minimal 3D vector (port of desktop `math.rs`). World frame is Z-up. */
data class Vec3(
    val x: Double,
    val y: Double,
    val z: Double,
) {
    fun dot(o: Vec3): Double = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3): Vec3 = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

    fun length(): Double = sqrt(dot(this))

    fun scale(s: Double): Vec3 = Vec3(x * s, y * s, z * s)

    fun normalized(): Vec3? {
        val len = length()
        return if (len.isFinite() && len > 1e-9) scale(1.0 / len) else null
    }

    /** Angle between two vectors in radians (0..PI). */
    fun angleTo(o: Vec3): Double {
        val denom = length() * o.length()
        if (denom <= 1e-12) return 0.0
        return acos((dot(o) / denom).coerceIn(-1.0, 1.0))
    }

    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec3): Vec3 = Vec3(x - o.x, y - o.y, z - o.z)

    operator fun unaryMinus(): Vec3 = Vec3(-x, -y, -z)

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
        val X = Vec3(1.0, 0.0, 0.0)
        val Y = Vec3(0.0, 1.0, 0.0)
        val Z = Vec3(0.0, 0.0, 1.0)

        /** Gravity direction in a Z-up world frame. */
        val DOWN = Vec3(0.0, 0.0, -1.0)
    }
}

/** Unit quaternion (w + xi + yj + zk) representing a sensor-to-world rotation. */
data class Quat(
    val w: Double,
    val x: Double,
    val y: Double,
    val z: Double,
) {
    fun norm(): Double = sqrt(w * w + x * x + y * y + z * z)

    fun normalized(): Quat? {
        val n = norm()
        return if (n.isFinite() && n > 1e-6) Quat(w / n, x / n, y / n, z / n) else null
    }

    fun conjugate(): Quat = Quat(w, -x, -y, -z)

    /** Spherical interpolation along the shortest arc (`t` in 0..1). */
    fun slerp(
        other: Quat,
        t: Double,
    ): Quat {
        val tt = t.coerceIn(0.0, 1.0)
        var b = other
        var d = w * b.w + x * b.x + y * b.y + z * b.z
        if (d < 0.0) {
            b = Quat(-b.w, -b.x, -b.y, -b.z)
            d = -d
        }
        val s0: Double
        val s1: Double
        if (d > 0.9995) {
            s0 = 1.0 - tt
            s1 = tt
        } else {
            val theta0 = acos(d.coerceIn(-1.0, 1.0))
            val theta = theta0 * tt
            val sin0 = sin(theta0)
            s0 = cos(theta) - d * sin(theta) / sin0
            s1 = sin(theta) / sin0
        }
        return Quat(
            w * s0 + b.w * s1,
            x * s0 + b.x * s1,
            y * s0 + b.y * s1,
            z * s0 + b.z * s1,
        ).normalized() ?: this
    }

    /** Rotate a vector by this (unit) quaternion. */
    fun rotate(v: Vec3): Vec3 {
        val u = Vec3(x, y, z)
        val uv = u.cross(v)
        val uuv = u.cross(uv)
        return v + (uv.scale(w) + uuv).scale(2.0)
    }

    operator fun times(o: Quat): Quat = Quat(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
    )

    companion object {
        val IDENTITY = Quat(1.0, 0.0, 0.0, 0.0)

        /** Rotation of `angle` radians about `axis`. A zero axis falls back to world up. */
        fun fromAxisAngle(
            axis: Vec3,
            angle: Double,
        ): Quat {
            val a = axis.normalized() ?: Vec3.Z
            val s = sin(angle * 0.5)
            val c = cos(angle * 0.5)
            return Quat(c, a.x * s, a.y * s, a.z * s)
        }

        /** Shortest-arc rotation that maps unit vector `from` onto unit vector `to`. */
        fun fromTwoVectors(
            from: Vec3,
            to: Vec3,
        ): Quat {
            val f = from.normalized() ?: Vec3.X
            val t = to.normalized() ?: Vec3.X
            val d = f.dot(t)
            if (d >= 1.0 - 1e-12) return IDENTITY
            if (d <= -1.0 + 1e-12) {
                var axis = Vec3.X.cross(f)
                if (axis.length() < 1e-6) axis = Vec3.Y.cross(f)
                return fromAxisAngle(axis, PI)
            }
            val c = f.cross(t)
            return Quat(1.0 + d, c.x, c.y, c.z).normalized() ?: IDENTITY
        }
    }
}

/** Rotate a vector about the world Z (up) axis. */
fun rotateAboutZ(
    v: Vec3,
    angle: Double,
): Vec3 {
    val s = sin(angle)
    val c = cos(angle)
    return Vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
}

/** Heading (radians) of the horizontal projection of `v`, if it is not vertical. */
fun horizontalHeading(
    v: Vec3,
    minHorizontal: Double,
): Double? {
    val h = sqrt(v.x * v.x + v.y * v.y)
    return if (h < minHorizontal) null else atan2(v.y, v.x)
}

/** Wrap an angle to (-PI, PI]. */
fun wrapAngle(a: Double): Double {
    val twoPi = 2.0 * PI
    var r = a % twoPi
    if (r <= -PI) {
        r += twoPi
    } else if (r > PI) {
        r -= twoPi
    }
    return r
}

/** Rust `f64::to_radians`. */
fun Double.toRadians(): Double = this * (PI / 180.0)

/** Rust `f64::to_degrees`. */
fun Double.toDegrees(): Double = this * (180.0 / PI)
