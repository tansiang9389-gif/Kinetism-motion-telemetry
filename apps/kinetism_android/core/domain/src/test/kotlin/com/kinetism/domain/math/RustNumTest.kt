package com.kinetism.domain.math

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RustNumTest {
    @Test
    fun roundsHalfAwayFromZeroLikeRust() {
        assertEquals(3.0, 2.5.roundHalfAway())
        assertEquals(-3.0, (-2.5).roundHalfAway())
        assertEquals(0.0, 0.49999999999999994.roundHalfAway())
        assertEquals(80.0, 79.96.roundHalfAway())
        assertEquals(1.0, 0.5.roundHalfAway())
    }

    @Test
    fun maxAndMinIgnoreNaNLikeRust() {
        assertEquals(2.0, fmax(Double.NaN, 2.0))
        assertEquals(2.0, fmax(2.0, Double.NaN))
        assertEquals(-1.0, fmin(Double.NaN, -1.0))
        assertTrue(fmax(Double.NaN, Double.NaN).isNaN())
    }

    @Test
    fun euclideanRemainderAndCastsSaturate() {
        assertEquals(350.0, (-10.0).remEuclid(360.0), 1e-12)
        assertEquals(0, (-1.5).asU8())
        assertEquals(255, 300.7.asU8())
        assertEquals(0, Double.NaN.asU8())
        assertEquals(1.0, 0.0.signum())
        assertEquals(-1.0, (-0.0).signum())
    }
}
