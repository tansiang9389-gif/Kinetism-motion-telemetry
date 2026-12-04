package com.kinetism.domain.game

import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.asU8
import com.kinetism.domain.math.dist
import com.kinetism.domain.math.fmin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/* Level 0: trace an apple outline with the hand (desktop `game/apple.rs`). */

const val CHECKPOINTS: Int = 96
private const val LOOKAHEAD = 6
private const val TAU = 2.0 * PI

data class ApplePath(
    val points: List<Pt>,
    val center: Pt,
    val radius: Double,
)

/** Apple-shaped closed outline, starting just right of the stem notch and running clockwise (on screen, y up). */
fun applePath(
    center: Pt,
    radius: Double,
): ApplePath {
    fun wrap(a: Double): Double {
        var r = a % TAU
        if (r > PI) r -= TAU
        if (r < -PI) r += TAU
        return r
    }
    val start = 0.32
    val points =
        (0 until CHECKPOINTS).map { i ->
            val theta = start + (TAU - 2.0 * start) * i.toDouble() / (CHECKPOINTS - 1).toDouble()
            val notchArg = wrap(theta) / 0.42
            val notch = 1.0 - 0.24 * exp(-(notchArg * notchArg))
            val dimpleArg = wrap(theta - PI) / 0.45
            val dimple = 1.0 - 0.07 * exp(-(dimpleArg * dimpleArg))
            val s = sin(theta)
            val bulge = 1.0 + 0.05 * (s * s)
            val r = radius * notch * dimple * bulge
            Pt(center.x + 1.06 * r * sin(theta), center.y + r * cos(theta))
        }
    return ApplePath(points, center, radius)
}

sealed class TraceEvent {
    data object Started : TraceEvent()

    data class Milestone(
        val percent: Int,
    ) : TraceEvent()

    data object Completed : TraceEvent()
}

class AppleTracer(
    val path: ApplePath,
) {
    var next: Int = 0
        private set
    var started: Boolean = false
        private set
    var done: Boolean = false
        private set
    val tolerance: Double = (path.radius * 0.32).coerceIn(0.055, 0.095)
    var elapsed: Double = 0.0
    private var onPath = 0.0
    private var tracedTime = 0.0
    private var milestone = 0

    fun startPoint(): Pt = path.points[0]

    fun coverage(): Double = next.toDouble() / path.points.size.toDouble()

    /** Share of tracing time spent on the outline. */
    fun accuracy(): Double = if (tracedTime <= 0.0) {
        if (done) 1.0 else 0.0
    } else {
        (onPath / tracedTime).coerceIn(0.0, 1.0)
    }

    /** 0..1 score: coverage, accuracy and a gentle time component. */
    fun score(): Double {
        val time =
            if (elapsed <= 30.0) {
                1.0
            } else {
                (1.0 - (elapsed - 30.0) / 120.0).coerceIn(0.5, 1.0)
            }
        return 0.55 * coverage() + 0.30 * accuracy() + 0.15 * time * coverage()
    }

    fun update(
        hand: Pt,
        dt: Double,
    ): List<TraceEvent> {
        val events = mutableListOf<TraceEvent>()
        if (done) return events
        if (!started) {
            if (dist(hand, startPoint()) <= tolerance * 1.6) {
                started = true
                next = 1
                events.add(TraceEvent.Started)
            }
            return events
        }
        elapsed += dt
        tracedTime += dt
        val n = path.points.size
        val windowStart = maxOf(next - 3, 0)
        val windowEnd = minOf(next + 3, n - 1)
        val nearest = (windowStart..windowEnd).fold(Double.POSITIVE_INFINITY) { m, i -> fmin(m, dist(hand, path.points[i])) }
        if (nearest <= tolerance) {
            onPath += dt
        }
        val last = minOf(next + LOOKAHEAD, n - 1)
        val reached = (next..last).reversed().firstOrNull { dist(hand, path.points[it]) <= tolerance }
        if (reached != null) {
            next = reached + 1
        }
        val percent = (coverage() * 100.0).asU8()
        for (m in intArrayOf(25, 50, 75)) {
            if (percent >= m && milestone < m) {
                milestone = m
                events.add(TraceEvent.Milestone(m))
            }
        }
        if (next >= n) {
            done = true
            events.add(TraceEvent.Completed)
        }
        return events
    }

    /** An independent copy of this tracer (Rust `Clone`). */
    fun deepCopy(): AppleTracer {
        val c = AppleTracer(path)
        c.next = next
        c.started = started
        c.done = done
        c.elapsed = elapsed
        c.onPath = onPath
        c.tracedTime = tracedTime
        c.milestone = milestone
        return c
    }
}
