package com.kinetism.app.ui.games

import androidx.compose.ui.text.TextLayoutResult
import com.kinetism.domain.game.FruitKind
import com.kinetism.domain.game.Rgb
import com.kinetism.domain.game.fruitColors
import com.kinetism.domain.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Visual-only effects of the 3D games (the desktop `game/fx.rs` juice, in 3D): fruit halves flying
 * apart, juice drops, score popups and target bursts. Fixed-size pools of primitives: spawning
 * and updating allocate nothing except a popup's text.
 */

private const val MAX_PARTICLES = 220
private const val MAX_HALVES = 16
private const val MAX_POPUPS = 10
private const val MAX_RINGS = 10

/** Gravity on the effects (arm lengths per second squared, body z is up). */
private const val GRAVITY = -3.2
private const val HALF_LIFE = 1.6
private const val RING_LIFE = 0.7

fun Rgb.argb(): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

class Effects3d {
    private val rng = Random(42)

    var particles: Int = 0
        private set
    val particlePos: DoubleArray = DoubleArray(MAX_PARTICLES * 3)
    private val particleVel = DoubleArray(MAX_PARTICLES * 3)
    val particleLife: DoubleArray = DoubleArray(MAX_PARTICLES)
    val particleMaxLife: DoubleArray = DoubleArray(MAX_PARTICLES)
    val particleSize: DoubleArray = DoubleArray(MAX_PARTICLES)
    val particleColor: IntArray = IntArray(MAX_PARTICLES)

    var halves: Int = 0
        private set
    val halfPos: DoubleArray = DoubleArray(MAX_HALVES * 3)
    private val halfVel = DoubleArray(MAX_HALVES * 3)
    val halfAngle: DoubleArray = DoubleArray(MAX_HALVES)
    private val halfSpin = DoubleArray(MAX_HALVES)
    val halfRadius: DoubleArray = DoubleArray(MAX_HALVES)
    val halfLife: DoubleArray = DoubleArray(MAX_HALVES)

    /** +1 / -1: which half of the fruit, relative to the cut. */
    val halfSide: DoubleArray = DoubleArray(MAX_HALVES)
    val halfSkin: IntArray = IntArray(MAX_HALVES)
    val halfFlesh: IntArray = IntArray(MAX_HALVES)

    var popups: Int = 0
        private set
    val popupPos: DoubleArray = DoubleArray(MAX_POPUPS * 3)
    val popupLife: DoubleArray = DoubleArray(MAX_POPUPS)
    val popupMaxLife: DoubleArray = DoubleArray(MAX_POPUPS)
    val popupText: Array<String> = Array(MAX_POPUPS) { "" }
    val popupColor: IntArray = IntArray(MAX_POPUPS)
    val popupBig: BooleanArray = BooleanArray(MAX_POPUPS)

    /** Laid-out popup text, filled in by the renderer the first time it draws the popup. */
    val popupLayout: Array<TextLayoutResult?> = arrayOfNulls(MAX_POPUPS)

    var rings: Int = 0
        private set
    val ringPos: DoubleArray = DoubleArray(MAX_RINGS * 3)
    val ringLife: DoubleArray = DoubleArray(MAX_RINGS)
    val ringColor: IntArray = IntArray(MAX_RINGS)

    fun clear() {
        particles = 0
        halves = 0
        popups = 0
        rings = 0
        popupLayout.fill(null)
    }

    fun update(dt: Double) {
        if (dt <= 0.0) return
        var i = 0
        while (i < particles) {
            particleLife[i] -= dt
            if (particleLife[i] <= 0.0) {
                removeParticle(i)
                continue
            }
            particleVel[i * 3 + 2] += GRAVITY * dt
            for (k in 0..2) particlePos[i * 3 + k] += particleVel[i * 3 + k] * dt
            i++
        }
        i = 0
        while (i < halves) {
            halfLife[i] -= dt
            if (halfLife[i] <= 0.0) {
                removeHalf(i)
                continue
            }
            halfVel[i * 3 + 2] += GRAVITY * dt
            for (k in 0..2) halfPos[i * 3 + k] += halfVel[i * 3 + k] * dt
            halfAngle[i] += halfSpin[i] * dt
            i++
        }
        i = 0
        while (i < popups) {
            popupLife[i] -= dt
            if (popupLife[i] <= 0.0) {
                removePopup(i)
                continue
            }
            popupPos[i * 3 + 2] += 0.25 * dt
            i++
        }
        i = 0
        while (i < rings) {
            ringLife[i] -= dt
            if (ringLife[i] <= 0.0) {
                removeRing(i)
                continue
            }
            i++
        }
    }

    /** Slice a fruit: two halves fly apart along the cut, juice sprays (desktop `Fx::slice`). */
    fun slice(
        pos: Vec3,
        kind: FruitKind,
        radius: Double,
        cutAngle: Double,
    ) {
        val colors = fruitColors(kind)
        val nx = -sin(cutAngle)
        val nz = cos(cutAngle)
        for (side in SIDES) {
            if (halves >= MAX_HALVES) break
            val i = halves++
            set3(halfPos, i, pos.x, pos.y, pos.z)
            set3(halfVel, i, nx * side * 0.45, 0.0, 0.35 + nz * side * 0.45)
            halfAngle[i] = cutAngle
            halfSpin[i] = side * (1.5 + rng.nextDouble() * 2.0)
            halfRadius[i] = radius
            halfLife[i] = HALF_LIFE
            halfSide[i] = side
            halfSkin[i] = colors.skin.argb()
            halfFlesh[i] = colors.flesh.argb()
        }
        val juice = colors.juice.argb()
        repeat(26) {
            // A random direction on the sphere, biased upward like the desktop spray.
            val zDir = rng.nextDouble() * 2.0 - 1.0
            val a = rng.nextDouble() * 2.0 * PI
            val ring = sqrt(max(0.0, 1.0 - zDir * zDir))
            val speed = 0.3 + rng.nextDouble() * 1.1
            spawnParticle(pos, ring * cos(a) * speed, ring * sin(a) * speed * 0.5, zDir * speed + 0.4, juice, 0.5 + rng.nextDouble() * 0.6, 0.008 + rng.nextDouble() * 0.016)
        }
    }

    /** A ring and a few sparks where a target was reached or an apple finished. */
    fun burst(
        pos: Vec3,
        color: Int,
    ) {
        if (rings < MAX_RINGS) {
            val i = rings++
            set3(ringPos, i, pos.x, pos.y, pos.z)
            ringLife[i] = RING_LIFE
            ringColor[i] = color
        }
        repeat(14) {
            val a = rng.nextDouble() * 2.0 * PI
            val speed = 0.4 + rng.nextDouble() * 0.6
            spawnParticle(pos, cos(a) * speed, 0.0, sin(a) * speed + 0.3, color, 0.4 + rng.nextDouble() * 0.4, 0.008 + rng.nextDouble() * 0.01)
        }
    }

    fun popup(
        pos: Vec3,
        text: String,
        color: Int,
        big: Boolean,
    ) {
        if (popups >= MAX_POPUPS) removePopup(0)
        val i = popups++
        set3(popupPos, i, pos.x, pos.y, pos.z)
        val life = if (big) 1.6 else 1.0
        popupLife[i] = life
        popupMaxLife[i] = life
        popupText[i] = text
        popupColor[i] = color
        popupBig[i] = big
        popupLayout[i] = null
    }

    private fun spawnParticle(
        pos: Vec3,
        vx: Double,
        vy: Double,
        vz: Double,
        color: Int,
        life: Double,
        size: Double,
    ) {
        if (particles >= MAX_PARTICLES) return
        val i = particles++
        set3(particlePos, i, pos.x, pos.y, pos.z)
        set3(particleVel, i, vx, vy, vz)
        particleLife[i] = life
        particleMaxLife[i] = life
        particleSize[i] = size
        particleColor[i] = color
    }

    private fun removeParticle(i: Int) {
        val last = --particles
        copy3(particlePos, last, i)
        copy3(particleVel, last, i)
        particleLife[i] = particleLife[last]
        particleMaxLife[i] = particleMaxLife[last]
        particleSize[i] = particleSize[last]
        particleColor[i] = particleColor[last]
    }

    private fun removeHalf(i: Int) {
        val last = --halves
        copy3(halfPos, last, i)
        copy3(halfVel, last, i)
        halfAngle[i] = halfAngle[last]
        halfSpin[i] = halfSpin[last]
        halfRadius[i] = halfRadius[last]
        halfLife[i] = halfLife[last]
        halfSide[i] = halfSide[last]
        halfSkin[i] = halfSkin[last]
        halfFlesh[i] = halfFlesh[last]
    }

    private fun removePopup(i: Int) {
        // Keep the order (newest last) so overlapping popups stack the same way every frame.
        for (j in i until popups - 1) {
            copy3(popupPos, j + 1, j)
            popupLife[j] = popupLife[j + 1]
            popupMaxLife[j] = popupMaxLife[j + 1]
            popupText[j] = popupText[j + 1]
            popupColor[j] = popupColor[j + 1]
            popupBig[j] = popupBig[j + 1]
            popupLayout[j] = popupLayout[j + 1]
        }
        popups--
        popupLayout[popups] = null
    }

    private fun removeRing(i: Int) {
        val last = --rings
        copy3(ringPos, last, i)
        ringLife[i] = ringLife[last]
        ringColor[i] = ringColor[last]
    }

    fun ringProgress(i: Int): Float = (1.0 - ringLife[i] / RING_LIFE).toFloat()

    fun halfAlpha(i: Int): Float = (halfLife[i] / HALF_LIFE).coerceAtMost(1.0).toFloat()

    private companion object {
        val SIDES = doubleArrayOf(1.0, -1.0)

        fun set3(
            array: DoubleArray,
            i: Int,
            x: Double,
            y: Double,
            z: Double,
        ) {
            array[i * 3] = x
            array[i * 3 + 1] = y
            array[i * 3 + 2] = z
        }

        fun copy3(
            array: DoubleArray,
            from: Int,
            to: Int,
        ) {
            array[to * 3] = array[from * 3]
            array[to * 3 + 1] = array[from * 3 + 1]
            array[to * 3 + 2] = array[from * 3 + 2]
        }
    }
}

/** The blade trail: the newest blade-tip positions (desktop `TRAIL_POINTS`), oldest first. */
class Trail3d(
    private val capacity: Int = 28,
) {
    private val xyz = DoubleArray(capacity * 3)
    private var start = 0
    var count: Int = 0
        private set

    /** The newest blade tip, or `null` when tracking is lost (the trail is cleared). */
    fun push(p: Vec3?) {
        if (p == null) {
            clear()
            return
        }
        val slot = (start + count) % capacity
        xyz[slot * 3] = p.x
        xyz[slot * 3 + 1] = p.y
        xyz[slot * 3 + 2] = p.z
        if (count < capacity) count++ else start = (start + 1) % capacity
    }

    fun clear() {
        start = 0
        count = 0
    }

    fun x(i: Int): Double = xyz[((start + i) % capacity) * 3]

    fun y(i: Int): Double = xyz[((start + i) % capacity) * 3 + 1]

    fun z(i: Int): Double = xyz[((start + i) % capacity) * 3 + 2]
}
