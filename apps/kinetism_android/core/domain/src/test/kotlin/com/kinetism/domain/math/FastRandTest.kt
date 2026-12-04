package com.kinetism.domain.math

import kotlin.test.Test
import kotlin.test.assertEquals

class FastRandTest {
    @Test
    fun matchesTheFastrandCrateBitForBit() {
        // Reference values printed by fastrand 2.5.0 (the desktop's version) for the same seeds.
        val a = FastRand(42)
        assertEquals(listOf(-3859065376602572407L, 9105053682160394182L, -3607099748945196129L), List(3) { a.genU64() })
        val max = FastRand(-1L) // u64::MAX
        assertEquals(listOf(1205299102744794270L, 2332786255384219817L), List(2) { max.genU64() })
        val f = FastRand(7)
        assertEquals(listOf(0.773381802821399, 0.22248597705503864, 0.7182904091670301), List(3) { f.f64() })
        val b = FastRand(1)
        assertEquals(listOf(false, false, true, true, false, true, false, true), List(8) { b.bool() })
        val u = FastRand(11)
        assertEquals(listOf(4, 2, 2, 0, 0, 2, 3, 1), List(8) { u.usize(0 until 5) })
        val w = FastRand(11)
        assertEquals(listOf(3019551331L, 3873294833L), List(2) { w.genU32() })
        val wide = FastRand(3)
        assertEquals(listOf(1163132826, 633829029, 787462696), List(3) { wide.usize(10..2_000_000_010) })
    }

    @Test
    fun aCopyContinuesTheSameSequenceIndependently() {
        val rng = FastRand(5)
        rng.genU64()
        val copy = rng.copy()
        assertEquals(List(4) { rng.genU64() }, List(4) { copy.genU64() })
    }
}
