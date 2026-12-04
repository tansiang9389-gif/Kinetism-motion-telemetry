package com.kinetism.domain.math

/**
 * Rust `Iterator::sum::<f64>()`: the fold starts at -0.0, so an empty sum is -0.0 (Kotlin's
 * `sum()` starts at +0.0). Only the sign of a zero result can differ.
 */
internal fun Iterable<Double>.rustSum(): Double = fold(-0.0) { acc, v -> acc + v }
