package com.kinetism.app.ui.session

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aMeasurementCalibratesBeforeItMeasures() {
        waitForText("Try the demo")
        compose.onAllNodesWithText("As a patient and caregiver").onFirst().performScrollTo().performClick()
        waitForText("Hello, Siti", substring = true)
        waitForText("Shoulder: lift to the side")
        compose.onAllNodesWithText("Shoulder: lift to the side").onFirst().performScrollTo()
        // The measurement screen runs a per-frame loop: drive the clock by hand from here on.
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText("Shoulder: lift to the side").onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        waitForText("STEP 1 · SET UP")
        compose.onAllNodesWithText("Continue").onFirst().performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        waitForText("STEP 2 · CALIBRATE")
        waitForText("Calibrate the sensors")
        assertTrue(!shown("STEP 3 · MEASURE") && !shown("Record attempt"), "nothing is measured before the calibration")
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "assess-calibrate.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
