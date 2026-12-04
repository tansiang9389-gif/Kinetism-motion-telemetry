package com.kinetism.domain.math

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.truncate

/*
 * Rust numeric semantics that differ from Kotlin's defaults. Ported code must use
 * these wherever the Rust source relies on them, so results match the desktop app.
 */

/** Rust `f64::max`: a NaN argument is ignored (Kotlin's `max` would return NaN). */
fun fmax(
    a: Double,
    b: Double,
): Double = when {
    a.isNaN() -> b
    b.isNaN() -> a
    else -> kotlin.math.max(a, b)
}

/** Rust `f64::min`: a NaN argument is ignored (Kotlin's `min` would return NaN). */
fun fmin(
    a: Double,
    b: Double,
): Double = when {
    a.isNaN() -> b
    b.isNaN() -> a
    else -> kotlin.math.min(a, b)
}

/** Rust `f64::round`: half away from zero (Kotlin's `round` is half to even). */
fun Double.roundHalfAway(): Double {
    if (!isFinite()) return this
    val t = truncate(this)
    return if (abs(this - t) >= 0.5) t + sign(this) else t
}

/** Rust `f64::rem_euclid`: the result is never negative. */
fun Double.remEuclid(m: Double): Double {
    val r = this % m
    return if (r < 0.0) r + abs(m) else r
}

/** Rust `f64::signum`: 1.0 for +0.0 and positive, -1.0 for -0.0 and negative, NaN for NaN. */
fun Double.signum(): Double = when {
    isNaN() -> Double.NaN
    this > 0.0 || (this == 0.0 && 1.0 / this > 0.0) -> 1.0
    else -> -1.0
}

/** Rust `value as u8`: truncates toward zero and saturates (NaN becomes 0). */
fun Double.asU8(): Int = if (isNaN()) 0 else toInt().coerceIn(0, 255)

/** Rust `value as u32`: truncates toward zero and saturates (NaN becomes 0). */
fun Double.asU32(): Long = if (isNaN()) 0L else toLong().coerceIn(0L, 4_294_967_295L)

/** Rust `value as i64`: truncates toward zero and saturates (NaN becomes 0). */
fun Double.asI64(): Long = if (isNaN()) 0L else toLong()
