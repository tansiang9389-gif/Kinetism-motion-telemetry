package com.kinetism.domain.math

import kotlin.math.sqrt

/**
 * 2D point used by the games (desktop `game::Pt = [f64; 2]`): arm lengths with the
 * shoulder at the origin, x to the patient's right (mirror view) and y up.
 */
data class Pt(
    val x: Double,
    val y: Double,
) {
    operator fun plus(o: Pt): Pt = Pt(x + o.x, y + o.y)

    operator fun minus(o: Pt): Pt = Pt(x - o.x, y - o.y)

    fun scale(s: Double): Pt = Pt(x * s, y * s)

    companion object {
        val ZERO = Pt(0.0, 0.0)
    }
}

fun add(
    a: Pt,
    b: Pt,
): Pt = Pt(a.x + b.x, a.y + b.y)

fun sub(
    a: Pt,
    b: Pt,
): Pt = Pt(a.x - b.x, a.y - b.y)

fun scale(
    a: Pt,
    s: Double,
): Pt = Pt(a.x * s, a.y * s)

fun lerp(
    a: Pt,
    b: Pt,
    t: Double,
): Pt = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

fun dist(
    a: Pt,
    b: Pt,
): Double {
    val dx = a.x - b.x
    val dy = a.y - b.y
    return sqrt(dx * dx + dy * dy)
}

/** Distance from point `p` to segment `a`-`b`. */
fun segPointDistance(
    a: Pt,
    b: Pt,
    p: Pt,
): Double {
    val ab = sub(b, a)
    val len2 = ab.x * ab.x + ab.y * ab.y
    if (len2 < 1e-12) return dist(a, p)
    val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len2).coerceIn(0.0, 1.0)
    return dist(lerp(a, b, t), p)
}
