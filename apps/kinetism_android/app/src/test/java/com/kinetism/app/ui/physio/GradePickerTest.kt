package com.kinetism.app.ui.physio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import com.kinetism.ui.components.KCard
import com.kinetism.ui.theme.KinetismTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.assertTrue

/** Every digit of the grade picker reads on its box, chosen or not, in Black and in White. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GradePickerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun everyGradeDigitIsReadableInBlackAndWhite() {
        var dark by mutableStateOf(true)
        var compact by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        compose.setContent {
            KinetismTheme(dark = dark) {
                KCard { GradePicker(selected, { selected = it }, compact = compact) }
            }
        }
        val unreadable = mutableListOf<String>()
        for (mode in listOf(true, false)) {
            for (small in listOf(false, true)) {
                for (choice in listOf<Int?>(null) + (0..5)) {
                    dark = mode
                    compact = small
                    selected = choice
                    compose.waitForIdle()
                    val pixels = compose.onRoot().captureToImage().toPixelMap()
                    for (grade in 0..5) {
                        // The digit's own box: the darkest and lightest pixels are the box and the ink of the digit.
                        val bounds = compose.onNodeWithContentDescription("Grade $grade,", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                        var lo = 1f
                        var hi = 0f
                        for (y in floor(bounds.top).toInt().coerceAtLeast(0) until ceil(bounds.bottom).toInt().coerceAtMost(pixels.height)) {
                            for (x in floor(bounds.left).toInt().coerceAtLeast(0) until ceil(bounds.right).toInt().coerceAtMost(pixels.width)) {
                                val l = pixels[x, y].luminance()
                                lo = minOf(lo, l)
                                hi = maxOf(hi, l)
                            }
                        }
                        val ratio = (hi + 0.05f) / (lo + 0.05f)
                        val state = "${if (mode) "Black" else "White"} ${if (small) "compact" else "full"} grade $grade${if (grade == choice) " (chosen)" else ""}"
                        if (ratio < 4.5f) unreadable += "$state: %.2f:1".format(ratio)
                    }
                }
            }
        }
        assertTrue(unreadable.isEmpty(), "digits below 4.5:1 on their box:\n" + unreadable.joinToString("\n"))
    }
}
