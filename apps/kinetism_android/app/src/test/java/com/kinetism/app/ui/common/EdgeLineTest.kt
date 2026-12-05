package com.kinetism.app.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import com.kinetism.app.settings.EdgeLine
import com.kinetism.ui.theme.KinetismTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/** The opt-in line for one-sided neglect sits on the chosen edge of the screen, and nowhere when off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class EdgeLineTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theLineShowsOnlyOnTheChosenEdge() = checkEdges(LayoutDirection.Ltr)

    @Test
    fun theLineKeepsItsSideInRightToLeftLanguages() = checkEdges(LayoutDirection.Rtl)

    private fun checkEdges(direction: LayoutDirection) {
        var edge by mutableStateOf(EdgeLine.OFF)
        compose.setContent {
            KinetismTheme {
                CompositionLocalProvider(LocalEdgeLine provides edge, LocalLayoutDirection provides direction) {
                    KScaffold(title = "Today") { Text("Hello") }
                }
            }
        }
        compose.onNodeWithTag(EDGE_LINE_TAG).assertDoesNotExist()
        val width = compose.onRoot().fetchSemanticsNode().size.width

        edge = EdgeLine.LEFT
        compose.waitForIdle()
        val left = compose.onNodeWithTag(EDGE_LINE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(left.left < 1f && left.height > 400f, "$direction: a full-height line on the left: $left")

        edge = EdgeLine.RIGHT
        compose.waitForIdle()
        val right = compose.onNodeWithTag(EDGE_LINE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(right.right > width - 1f, "$direction: on the right edge: $right of $width")
    }
}
