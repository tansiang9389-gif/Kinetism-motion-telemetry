package com.kinetism.domain.game

import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.dist
import com.kinetism.domain.math.fmax
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppleTest {
    @Test
    fun outlineIsClosedAppleWithNotch() {
        val p = applePath(Pt(0.0, 0.0), 0.3)
        assertEquals(CHECKPOINTS, p.points.size)
        val first = p.points[0]
        val last = p.points.last()
        assertTrue(dist(first, last) < 0.3, "start and end meet near the stem")
        // Notch: points near the top are lower than the shoulders of the apple.
        val topY = p.points.fold(-Double.MAX_VALUE) { m, q -> fmax(m, q.y) }
        assertTrue(first.y < topY)
    }

    @Test
    fun followingTheOutlineCompletesWithHighScore() {
        val t = AppleTracer(applePath(Pt(0.5, -0.5), 0.25))
        val pts = t.path.points
        val events = mutableListOf<TraceEvent>()
        for (p in pts + pts.last()) {
            events += t.update(p, 0.1)
        }
        assertTrue(TraceEvent.Started in events)
        assertTrue(TraceEvent.Milestone(50) in events)
        assertTrue(TraceEvent.Completed in events)
        assertTrue(t.done)
        assertTrue(t.score() > 0.95, "score ${t.score()}")
    }

    @Test
    fun cannotSkipAheadOrScoreWithoutTracing() {
        val t = AppleTracer(applePath(Pt(0.5, -0.5), 0.25))
        // Not started: jumping to the middle does nothing.
        val mid = t.path.points[CHECKPOINTS / 2]
        t.update(mid, 0.1)
        assertFalse(t.started)
        t.update(t.startPoint(), 0.1)
        assertTrue(t.started)
        t.update(mid, 0.1)
        assertTrue(t.coverage() < 0.1, "lookahead prevents shortcuts")
        repeat(50) { t.update(Pt(3.0, 3.0), 0.1) }
        assertTrue(t.accuracy() < 0.1)
        assertTrue(t.score() < 0.1)
    }

    @Test
    fun slowTracingCostsAtMostHalfTheTimeBonusAfterThirtySeconds() {
        fun trace(dt: Double): AppleTracer {
            val t = AppleTracer(applePath(Pt(0.5, -0.5), 0.25))
            for (p in t.path.points) {
                t.update(p, dt)
            }
            assertTrue(t.done && t.coverage() == 1.0 && t.accuracy() == 1.0)
            return t
        }
        val quick = trace(0.1)
        assertTrue(quick.elapsed <= 30.0, "${quick.elapsed}")
        assertTrue(abs(quick.score() - 1.0) < 1e-12, "${quick.score()}")
        val slow = trace(2.0)
        assertTrue(slow.elapsed >= 90.0, "past the time floor: ${slow.elapsed}")
        assertTrue(abs(slow.score() - 0.925) < 1e-12, "${slow.score()}")
        assertTrue(slow.score() >= 0.9, "a perfect but slow apple still counts as clean")

        val t = quick
        for ((elapsed, score) in listOf(30.0 to 1.0, 60.0 to 0.9625, 90.0 to 0.925, 600.0 to 0.925)) {
            t.elapsed = elapsed
            assertTrue(abs(t.score() - score) < 1e-12, "after $elapsed s: ${t.score()}")
        }
    }
}
