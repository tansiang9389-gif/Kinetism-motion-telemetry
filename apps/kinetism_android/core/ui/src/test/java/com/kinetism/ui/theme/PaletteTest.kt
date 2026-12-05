package com.kinetism.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The palette's promises (DESIGN.md): readable text on every surface in Black and White, chips and
 * buttons readable on their own colour, and status colours that stay apart for colour-blind users.
 */
class PaletteTest {
    private val palettes = listOf("Black" to Palettes.Dark, "White" to Palettes.Light)

    private fun linear(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Color): Double = 0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)

    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertContrast(
        min: Double,
        what: String,
        fg: Color,
        bg: Color,
    ) {
        val ratio = contrast(fg, bg)
        assertTrue(ratio >= min, "$what: %.2f:1 (needs %.1f:1)".format(ratio, min))
    }

    @Test
    fun textIsReadableOnEverySurface() {
        for ((mode, p) in palettes) {
            for ((surface, bg) in listOf("canvas" to p.canvas, "surface" to p.surface, "raised" to p.raised)) {
                for ((token, fg) in listOf("text" to p.text, "muted" to p.muted, "faint" to p.faint, "primary" to p.primary)) {
                    assertContrast(4.5, "$mode $token on $surface", fg, bg)
                }
            }
        }
    }

    @Test
    fun buttonsAndBadgesAreReadableOnTheirOwnColour() {
        for ((mode, p) in palettes) {
            assertContrast(4.5, "$mode onPrimary on primary", p.onPrimary, p.primary)
            assertContrast(4.5, "$mode onInk on ink", p.onInk, p.ink)
            assertContrast(4.5, "$mode onDanger on danger", p.onDanger, p.danger)
        }
    }

    @Test
    fun chipWordsAreReadableOnTheirTint() {
        for ((mode, p) in palettes) {
            val tones = listOf("primary" to p.primary, "plan" to p.plan, "ink" to p.ink, "attention" to p.attention, "danger" to p.danger)
            for ((token, color) in tones) assertContrast(4.5, "$mode $token chip", color, p.tinted(color))
            assertContrast(4.5, "$mode pencil chip on surface", p.pencil, p.surface)
            assertContrast(4.5, "$mode pencil chip on canvas", p.pencil, p.canvas)
        }
    }

    @Test
    fun chartLinesAndStarsStandOutFromTheirBackground() {
        for ((mode, p) in palettes) {
            p.series.forEachIndexed { i, c -> assertContrast(3.0, "$mode series $i on surface", c, p.surface) }
            for ((name, c) in listOf("x" to p.axisX, "y" to p.axisY, "z" to p.axisZ, "magnitude" to p.magnitude)) {
                assertContrast(3.0, "$mode axis $name on its well", c, p.raised)
            }
            assertContrast(3.0, "$mode star on surface", p.star, p.surface)
            // Grid and guide lines must show on their well, yet stay quieter than any data line.
            val guide = contrast(p.guide.compositeOver(p.raised), p.raised)
            assertTrue(guide in 1.4..3.0, "$mode guide lines on their well: %.2f:1 (needs 1.4 to 3.0)".format(guide))
        }
    }

    @Test
    fun gradesAreAnInkRampWithoutRed() {
        for ((mode, p) in palettes) {
            val ramp = (0..5).map { luminance(p.gradeColor(it)) }
            val deeper = if (p.isDark) ramp.zipWithNext { a, b -> b > a } else ramp.zipWithNext { a, b -> b < a }
            assertTrue(deeper.all { it }, "$mode grades 0..5 step steadily toward ink: $ramp")
            assertEquals(p.ink, p.gradeColor(5), "$mode grade 5 is full ink")
            assertEquals(p.gradeColor(5), p.gradeColor(9), "$mode grades above 5 show as 5")
        }
    }

    // ---- Colour blindness (Machado, Oliveira and Fernandes 2009, severity 1.0)

    private val deutan = doubleArrayOf(0.367322, 0.860646, -0.227968, 0.280085, 0.672501, 0.047413, -0.011820, 0.042940, 0.968881)
    private val protan = doubleArrayOf(0.152286, 1.052583, -0.204868, 0.114503, 0.786281, 0.099216, -0.003882, -0.048116, 1.051998)
    private val tritan = doubleArrayOf(1.255528, -0.076749, -0.178779, -0.078411, 0.930809, 0.147602, 0.004733, 0.691367, 0.303900)
    private val normal = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)

    /** CIELAB (D65) of [c] as seen through simulation matrix [m] applied in linear RGB. */
    private fun lab(
        c: Color,
        m: DoubleArray,
    ): DoubleArray {
        val r0 = linear(c.red)
        val g0 = linear(c.green)
        val b0 = linear(c.blue)
        val r = (m[0] * r0 + m[1] * g0 + m[2] * b0).coerceIn(0.0, 1.0)
        val g = (m[3] * r0 + m[4] * g0 + m[5] * b0).coerceIn(0.0, 1.0)
        val b = (m[6] * r0 + m[7] * g0 + m[8] * b0).coerceIn(0.0, 1.0)
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883

        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116.0
        return doubleArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }

    private fun deltaE(
        a: DoubleArray,
        b: DoubleArray,
    ): Double = sqrt((a[0] - b[0]).pow(2) + (a[1] - b[1]).pow(2) + (a[2] - b[2]).pow(2))

    @Test
    fun statusColoursStayApartForColourBlindUsers() {
        for ((mode, p) in palettes) {
            val status = listOf("teal" to p.primary, "plan" to p.plan, "ink" to p.ink, "pencil" to p.pencil, "attention" to p.attention, "danger" to p.danger)
            for ((vision, m) in listOf("normal" to normal, "deutan" to deutan, "protan" to protan, "tritan" to tritan)) {
                for (i in status.indices) {
                    for (j in i + 1 until status.size) {
                        val d = deltaE(lab(status[i].second, m), lab(status[j].second, m))
                        assertTrue(d >= 12.0, "$mode $vision: ${status[i].first} vs ${status[j].first} only dE %.1f".format(d))
                    }
                }
            }
        }
    }

    // ---- Appearance

    @Test
    fun appearanceFollowsThePhoneUnlessBlackOrWhiteIsChosen() {
        assertTrue(Appearance.SYSTEM.isDark(systemDark = true))
        assertTrue(!Appearance.SYSTEM.isDark(systemDark = false))
        assertTrue(Appearance.BLACK.isDark(systemDark = false))
        assertTrue(!Appearance.WHITE.isDark(systemDark = true))
        for (key in listOf(null, "", "BLACK", "sepia")) assertEquals(Appearance.SYSTEM, Appearance.fromKey(key), "'$key' follows the phone")
        for (a in Appearance.entries) assertEquals(a, Appearance.fromKey(a.key))
    }
}
