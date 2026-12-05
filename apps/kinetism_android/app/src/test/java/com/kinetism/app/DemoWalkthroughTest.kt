package com.kinetism.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Walks the demo as a patient and as a physiotherapist through the real activity,
 * navigation and screens (synthetic data, simulated sensor), and saves screenshots to
 * `app/build/screenshots/` for review and the README.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
open class DemoWalkthroughTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    /** Screenshot name suffix: the phone here is light, so Match phone shows White. */
    protected open val suffix = ""

    private fun shot(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "$name$suffix.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    /** A sub-screen is open: its title is shown together with a Back button (home has none). */
    private fun waitForScreen(title: String) {
        waitForText(title)
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(text: String) {
        compose
            .onAllNodesWithText(text)
            .onFirst()
            .performScrollTo()
            .performClick()
    }

    private fun back() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun patientDemoWalksThroughHomePlanProgressAndMeasurement() {
        waitForText("Try the demo")
        shot("01-welcome")
        tap("As a patient and caregiver")
        waitForText("Hello, Siti", substring = true)
        // The demo plan arrives after the first frame: wait for it, so both modes show the same home.
        waitForText("Today's exercises")
        compose.onNodeWithText("DEMO", substring = true).assertExists()
        shot("02-patient-home")

        tap("My exercise plan")
        waitForScreen("My exercise plan")
        shot("03-patient-plan")
        back()

        tap("My progress")
        waitForScreen("Progress")
        shot("04-patient-progress")
        back()

        compose.onNodeWithContentDescription("Settings").performClick()
        waitForScreen("Settings")
        shot("05-patient-settings")
        back()

        // Sensor and measurement screens run a per-frame loop: drive the clock by hand.
        compose
            .onAllNodesWithText("Shoulder: lift to the side")
            .onFirst()
            .performScrollTo()
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText("Shoulder: lift to the side").onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Shoulder abduction", substring = true)).fetchSemanticsNodes().isNotEmpty() || compose.onAllNodes(hasText("Check my arm")).fetchSemanticsNodes().isNotEmpty() }
        shot("06-patient-assess")
    }

    @Test
    fun physioDemoReviewsPatientsPlansAndGrades() {
        waitForText("Try the demo")
        tap("As a physiotherapist")
        waitForText("Patients")
        waitForText("Lim Wei Jie", substring = true)
        shot("10-physio-patients")

        tap("Lim Wei Jie (demo)")
        waitForText("to confirm", substring = true)
        shot("11-physio-patient-detail")

        compose
            .onAllNodesWithText("to confirm", substring = true)
            .onFirst()
            .performScrollTo()
            .performClick()
        waitForText("Confirm grade", substring = true)
        shot("12-physio-confirm-grade")
        back()

        compose
            .onAllNodesWithText("to review", substring = true)
            .onFirst()
            .performScrollTo()
            .performClick()
        waitForText("Request changes")
        shot("13-physio-plan-review")
        back()
        back()

        tap("Add patient")
        waitForText("New patient")
        shot("14-physio-new-patient")
    }
}
