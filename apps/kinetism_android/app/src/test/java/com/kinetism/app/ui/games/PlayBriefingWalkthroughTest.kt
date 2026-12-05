package com.kinetism.app.ui.games

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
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

/** Starts the next exercise of the demo patient's approved plan from Today: the play screen's briefing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayBriefingWalkthroughTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theDemoPatientOpensAnApprovedExercise() {
        waitForText("Try the demo")
        compose.onAllNodesWithText("As a patient and caregiver").onFirst().performScrollTo().performClick()
        // Today's one teal action starts the next exercise of the plan ("Start PNF D2 …").
        waitForText("Next: ", substring = true)
        compose.onAllNodesWithText("Start ", substring = true).onFirst().performScrollTo()
        // The play screen runs a per-frame loop: drive the clock by hand from here on.
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText("Start ", substring = true).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        waitForText("From your approved plan")
        waitForText("Stop if it hurts", substring = true)
        waitForText("Caregiver required")
        // Calibration comes before every game: the briefing shows it, and Start waits for it.
        waitForText("Before you play")
        waitForText("Calibrate the sensors")
        waitForText("Connect a sensor first.")
        compose.onNodeWithText("Start").assertIsNotEnabled()
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "game-briefing.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // performScrollTo needs the automatic clock; scroll the briefing by hand to its calibration card.
        val card = compose.onAllNodesWithText("Calibrate the sensors").onFirst().fetchSemanticsNode().positionInRoot.y
        compose.onAllNodes(hasScrollAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, card - 360f) }
        compose.mainClock.advanceTimeBy(1_000)
        val calibrate = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "game-calibrate.png")).use { calibrate.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theWarmUpOpensFromTodayAndIsPracticeOnly() {
        waitForText("Try the demo")
        compose.onAllNodesWithText("As a patient and caregiver").onFirst().performScrollTo().performClick()
        // Wait for the plan above the warm-up link, so the link no longer moves while it is tapped.
        waitForText("Next: ", substring = true)
        waitForText("Warm up first: draw the apple")
        compose.onAllNodesWithText("Warm up first: draw the apple").onFirst().performScrollTo()
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText("Warm up first: draw the apple").onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        waitForText("Warm-up · practice")
        waitForText("Practice only: warm-up rounds are never saved.")
    }
}
