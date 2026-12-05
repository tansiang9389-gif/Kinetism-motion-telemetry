package com.kinetism.domain.math

/**
 * The `fastrand` 2.5.0 `Rng` (WyRand) used by the desktop games, bit for bit: the same
 * seed gives the same fruit, bombs and effects as the desktop app. Only the methods the
 * games call are ported. u64 values are carried in a [Long] with the same bit pattern.
 */
class FastRand(
    seed: Long,
) {
    private var state: Long = seed

    /** A generator that continues from this one's current state (Rust `Rng::clone`). */
    fun copy(): FastRand = FastRand(state)

    /** Rust `gen_u64`: the next raw 64-bit output. */
    fun genU64(): Long {
        val s = state + WY_CONST_0
        state = s
        val t = s xor WY_CONST_1
        return (s * t) xor mulHigh(s.toULong(), t.toULong()).toLong()
    }

    /** Rust `gen_u32`: the low 32 bits of [genU64], as an unsigned value. */
    fun genU32(): Long = genU64() and 0xFFFF_FFFFL

    /** Rust `f64`: uniform in `0 until 1`. */
    fun f64(): Double {
        while (true) {
            val x = (genU64() ushr 1).toDouble() * F64_MUL
            if (x < 1.0) return x
        }
    }

    /** Rust `bool`: `u8(..) % 2 == 0`, where `u8(..)` truncates [genU32]. */
    fun bool(): Boolean = (genU32() and 0xFF) % 2L == 0L

    /** Rust `usize(range)` on a 64-bit target: uniform in [range] (bounds included). */
    fun usize(range: IntRange): Int {
        require(range.first >= 0 && !range.isEmpty()) { "empty range: $range" }
        val len = (range.last.toLong() - range.first.toLong() + 1L).toULong()
        return range.first + genModU64(len).toInt()
    }

    /** Rust `gen_mod_u64`: Lemire's unbiased `0 until n`. */
    private fun genModU64(n: ULong): ULong {
        var r = genU64().toULong()
        var hi = mulHigh(r, n)
        var lo = r * n
        if (lo < n) {
            val t = (0UL - n) % n
            while (lo < t) {
                r = genU64().toULong()
                hi = mulHigh(r, n)
                lo = r * n
            }
        }
        return hi
    }

    private companion object {
        const val WY_CONST_0: Long = 0x2d35_8dcc_aa6c_78a5L
        const val WY_CONST_1: Long = -0x7447_b46c_69d1_5337L // 0x8bb8_4b93_962e_acc9 as u64

        /** `1.0 / (1u64 << 63) as f64`. */
        const val F64_MUL: Double = 1.0 / 9_223_372_036_854_775_808.0

        private const val LOW_32: ULong = 0xFFFF_FFFFUL

        /** Upper 64 bits of the 128-bit product `a * b`. */
        fun mulHigh(
            a: ULong,
            b: ULong,
        ): ULong {
            val aLo = a and LOW_32
            val aHi = a shr 32
            val bLo = b and LOW_32
            val bHi = b shr 32
            val loLo = aLo * bLo
            val hiLo = aHi * bLo
            val loHi = aLo * bHi
            val cross = (loLo shr 32) + (hiLo and LOW_32) + loHi
            return aHi * bHi + (hiLo shr 32) + (cross shr 32)
        }
    }
}
