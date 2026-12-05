package com.kinetism.domain.game

import com.kinetism.domain.math.FastRand
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.fmax
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/* Visual-only effects: blade trail, juice, flying halves, splats and popups (desktop `game/fx.rs`). */

private const val TRAIL_SECONDS = 0.4
private const val GRAVITY = -3.2
private const val TAU = 2.0 * PI

/** An RGB colour, each channel 0..255 (Rust `[u8; 3]`). */
data class Rgb(
    val r: Int,
    val g: Int,
    val b: Int,
)

data class FruitColors(
    val skin: Rgb,
    val flesh: Rgb,
    val juice: Rgb,
)

fun fruitColors(kind: FruitKind): FruitColors = when (kind) {
    FruitKind.APPLE -> FruitColors(Rgb(214, 40, 40), Rgb(255, 244, 214), Rgb(255, 214, 120))
    FruitKind.ORANGE -> FruitColors(Rgb(245, 140, 20), Rgb(255, 190, 70), Rgb(255, 160, 40))
    FruitKind.WATERMELON -> FruitColors(Rgb(46, 140, 60), Rgb(235, 60, 70), Rgb(240, 60, 80))
    FruitKind.LEMON -> FruitColors(Rgb(250, 214, 40), Rgb(255, 245, 160), Rgb(250, 230, 90))
    FruitKind.PLUM -> FruitColors(Rgb(130, 40, 140), Rgb(240, 190, 90), Rgb(200, 70, 170))
}

class Particle(
    var pos: Pt,
    var vel: Pt,
    val color: Rgb,
    var life: Double,
    val maxLife: Double,
    val size: Double,
)

class Half(
    var pos: Pt,
    var vel: Pt,
    var angle: Double,
    val spin: Double,
    val kind: FruitKind,
    val radius: Double,
    /** Which half of the fruit (+1 / -1) relative to the cut line. */
    val side: Double,
    var life: Double,
)

class Splat(
    val pos: Pt,
    val color: Rgb,
    val radius: Double,
    var life: Double,
)

class Popup(
    var pos: Pt,
    val text: String,
    val color: Rgb,
    var life: Double,
    val big: Boolean,
)

class Blast(
    val pos: Pt,
    var life: Double,
)

/** One blade trail sample: where the hand was at effect time [time] (seconds). */
data class TrailPoint(
    val pos: Pt,
    val time: Double,
)

/** Effect state; the no-argument constructor is the desktop `Fx::default()` (seed 42). */
class Fx {
    val trail: ArrayDeque<TrailPoint> = ArrayDeque()
    val particles: MutableList<Particle> = mutableListOf()
    val halves: MutableList<Half> = mutableListOf()
    val splats: MutableList<Splat> = mutableListOf()
    val popups: MutableList<Popup> = mutableListOf()
    val blasts: MutableList<Blast> = mutableListOf()
    var shake: Double = 0.0
        private set
    var time: Double = 0.0
        private set
    private val rng = FastRand(42)

    fun addTrail(p: Pt) {
        trail.addLast(TrailPoint(p, time))
    }

    fun update(dt: Double) {
        time += dt
        val now = time
        while (trail.firstOrNull()?.let { now - it.time > TRAIL_SECONDS } == true) {
            trail.removeFirst()
        }
        for (p in particles) {
            p.vel = Pt(p.vel.x, p.vel.y + GRAVITY * dt)
            p.pos = Pt(p.pos.x + p.vel.x * dt, p.pos.y + p.vel.y * dt)
            p.life -= dt
        }
        particles.retainAll { it.life > 0.0 }
        for (h in halves) {
            h.vel = Pt(h.vel.x, h.vel.y + GRAVITY * dt)
            h.pos = Pt(h.pos.x + h.vel.x * dt, h.pos.y + h.vel.y * dt)
            h.angle += h.spin * dt
            h.life -= dt
        }
        halves.retainAll { it.life > 0.0 }
        for (s in splats) {
            s.life -= dt
        }
        splats.retainAll { it.life > 0.0 }
        for (p in popups) {
            p.pos = Pt(p.pos.x, p.pos.y + 0.25 * dt)
            p.life -= dt
        }
        popups.retainAll { it.life > 0.0 }
        for (b in blasts) {
            b.life -= dt
        }
        blasts.retainAll { it.life > 0.0 }
        shake = fmax(shake - dt * 2.5, 0.0)
    }

    /** Slice a fruit: two halves fly apart along the cut, juice sprays. */
    fun slice(
        pos: Pt,
        kind: FruitKind,
        radius: Double,
        cutAngle: Double,
    ) {
        val juice = fruitColors(kind).juice
        val normal = Pt(-sin(cutAngle), cos(cutAngle))
        for (side in doubleArrayOf(1.0, -1.0)) {
            halves.add(
                Half(
                    pos = pos,
                    vel = Pt(normal.x * side * 0.45, 0.35 + normal.y * side * 0.45),
                    angle = cutAngle,
                    spin = side * (1.5 + rng.f64() * 2.0),
                    kind = kind,
                    radius = radius,
                    side = side,
                    life = 1.6,
                ),
            )
        }
        repeat(26) {
            val a = rng.f64() * TAU
            val speed = 0.3 + rng.f64() * 1.1
            val life = 0.5 + rng.f64() * 0.6
            val size = 0.008 + rng.f64() * 0.016
            particles.add(Particle(pos, Pt(cos(a) * speed, sin(a) * speed + 0.4), juice, life, 1.1, size))
        }
        repeat(5) {
            val a = rng.f64() * TAU
            val d = radius * 0.9 * rng.f64()
            val splatRadius = radius * (0.25 + rng.f64() * 0.4)
            splats.add(Splat(Pt(pos.x + cos(a) * d, pos.y + sin(a) * d), juice, splatRadius, 3.0))
        }
    }

    fun bomb(pos: Pt) {
        blasts.add(Blast(pos, 0.8))
        shake = 1.0
        repeat(30) {
            val a = rng.f64() * TAU
            val speed = 0.6 + rng.f64() * 1.4
            val color = if (rng.bool()) Rgb(255, 170, 40) else Rgb(90, 90, 90)
            val life = 0.4 + rng.f64() * 0.5
            val size = 0.01 + rng.f64() * 0.02
            particles.add(Particle(pos, Pt(cos(a) * speed, sin(a) * speed), color, life, 0.9, size))
        }
    }

    fun popup(
        pos: Pt,
        text: String,
        color: Rgb,
        big: Boolean,
    ) {
        popups.add(Popup(pos, text, color, if (big) 1.6 else 1.0, big))
    }
}
