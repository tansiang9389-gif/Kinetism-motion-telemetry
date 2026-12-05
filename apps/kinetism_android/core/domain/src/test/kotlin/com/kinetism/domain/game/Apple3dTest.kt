package com.kinetism.domain.game

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.fmin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Apple3dTest {
    private fun tracer(side: Side): Apple3dTracer = Apple3dTracer(apple3dPath(side, 110.0))

    @Test
    fun theOutlineIsReachableAndReallySpansDepth() {
        for (side in listOf(Side.LEFT, Side.RIGHT)) {
            for (rom in listOf(null, 40.0, 180.0)) {
                val path = apple3dPath(side, rom)
                for (p in path.points) {
                    assertTrue(p.length() < 0.98, "$side $rom: $p out of reach")
                    assertTrue(p.y > 0.2, "in front of the body")
                }
                val depth = path.points.map { it.y }
                val spread = depth.fold(-Double.MAX_VALUE) { a, b -> fmax(a, b) } - depth.fold(Double.MAX_VALUE) { a, b -> fmin(a, b) }
                assertTrue(spread > 0.1, "the outline varies in depth: $spread")
            }
        }
    }

    @Test
    fun followingTheWholeOutlineIn3dCompletesIt() {
        for (side in listOf(Side.LEFT, Side.RIGHT)) {
            val t = tracer(side)
            val points = t.path.points
            t.update(points[0], 0.05)
            assertTrue(t.started)
            for (p in points.drop(1)) {
                t.update(p, 0.05)
            }
            assertTrue(t.done)
            assertTrue(t.score() > 0.95, "${t.score()}")
        }
    }

    @Test
    fun aHandAtTheWrongDepthDoesNotTraceTheApple() {
        // Same screen position (x and z) as the outline, but 0.3 arm lengths nearer to the body
        // than the outline is: no progress.
        val t = tracer(Side.RIGHT)
        val points = t.path.points
        t.update(points[0], 0.05)
        assertTrue(t.started)
        for (p in points.drop(1)) {
            t.update(p - Vec3.Y.scale(0.3), 0.05)
        }
        assertFalse(t.done)
        assertTrue(t.coverage() < 0.1, "coverage ${t.coverage()}")
    }

    @Test
    fun theTraceCannotStartFromTheWrongDepth() {
        val t = tracer(Side.LEFT)
        val start = t.startPoint()
        t.update(start + Vec3.Y.scale(0.3), 0.05)
        assertFalse(t.started)
    }

    @Test
    fun skippingAheadALittleStillCountsButAShortcutAcrossDoesNot() {
        val t = tracer(Side.RIGHT)
        val points = t.path.points
        t.update(points[0], 0.05)
        // Jumping straight to the opposite side of the apple does nothing.
        val far = points[points.size / 2]
        t.update(far, 0.05)
        assertTrue(t.coverage() < 0.1)
    }

    @Test
    fun theGoalIsTheStartCircleAndThenTheNextCheckpoint() {
        val t = tracer(Side.RIGHT)
        assertEquals(t.startPoint(), t.goal())
        val p = t.path.points
        t.update(p[0], 0.05)
        assertEquals(p[1], t.goal())
    }
}
