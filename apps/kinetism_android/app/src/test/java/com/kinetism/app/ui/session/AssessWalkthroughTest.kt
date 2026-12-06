package com.kinetism.app.ui.session

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.kinetism.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.test.assertTrue

/** A measurement of the arm (a test) goes through calibration before anything is measured. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AssessWalkthroughTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForDescription(text: String) = compose.waitUntil(15_000) { described(text) }

    private fun described(text: String) = compose.onAllNodesWithContentDescription(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aMeasurementCalibratesBeforeItMeasures() {
        waitForText("Try the demo")
        compose.onAllNodesWithText("As a patient and caregiver").onFirst().performScrollTo().performClick()
        waitForText("Today's exercise flow")
        // The arm checks are tiles on the Exercises tab.
        compose.onNode(hasText("Exercises") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        waitForDescription("Check the shoulder")
        compose.onAllNodesWithContentDescription("Check the shoulder", substring = true).onFirst().performScrollTo()
        // The measurement screen runs a per-frame loop: drive the clock by hand from here on.
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithContentDescription("Check the shoulder", substring = true).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        waitForDescription("Step 1 of 3: Sensors")
        waitForDescription("Sensor map")
        // performScrollTo needs the automatic clock; scroll the set-up page by hand to its button.
        val button = compose.onAllNodesWithText("Start").onFirst().fetchSemanticsNode().positionInRoot.y
        compose.onAllNodes(hasScrollAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, button - 600f) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithText("Start").onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        waitForDescription("Step 2 of 3: Calibrate")
        waitForDescription("Pose 1, Rest")
        waitForText("Capture")
        assertTrue(!shown("Record") && !described("Live MMT estimate") && !described("Grade zones"), "nothing is measured before the calibration")
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "assess-calibrate.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
