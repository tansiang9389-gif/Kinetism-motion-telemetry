package com.kinetism.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.kinetism.ui.theme.KinType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/** A reading sized by its intrinsics (a row of tiles of equal height, an intrinsic width) is sized like one measured directly. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadingTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun intrinsicSizesMatchTheMeasuredReading() {
        compose.setContent {
            Column {
                Reading("96", "°", KinType.tile, Color.White, Modifier.testTag("measured"))
                Box(Modifier.height(IntrinsicSize.Min).testTag("tall")) { Reading("96", "°", KinType.tile, Color.White) }
                Row(Modifier.width(IntrinsicSize.Max).testTag("wide")) { Reading("96", "°", KinType.tile, Color.White) }
            }
        }
        val measured = compose.onNodeWithTag("measured").fetchSemanticsNode().size
        val tall = compose.onNodeWithTag("tall").fetchSemanticsNode().size
        val wide = compose.onNodeWithTag("wide").fetchSemanticsNode().size
        println("Reading 96°: measured $measured, intrinsic height box $tall, intrinsic width row $wide")
        assertEquals(measured.height, tall.height, "no empty space under the reading")
        assertEquals(measured.width, wide.width, "an intrinsic width fits the reading")
    }
}
