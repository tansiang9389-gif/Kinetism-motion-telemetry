package com.kinetism.app.ui.patient

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kinetism.app.MainActivity
import com.kinetism.data.demo.DemoSeed
import com.kinetism.domain.clinical.Side
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertNotNull

/** Today's exercise flow in the demo: steps open their screens, and done steps move the day on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayFlowWalkthroughTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    /** The demo patient's day once the demo has synced, with no massage ticked yet. */
    private fun demoFlow(): TodayFlow {
        val world = DemoSeed.build(Instant.now())
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val siti = world.patients.first { it.patientCode == "SYN-001" }
        val plan = assertNotNull(patientPlans(world.plans.filter { it.patientId == siti.id }, Instant.now()).current)
        val lines = exerciseLines(plan, world.games.filter { it.patientId == siti.id }, today, zone)
        val side = siti.affectedSide?.let(Side::fromKey)
        return todayFlow(mmtTestDoneToday(world.assessments.filter { it.patientId == siti.id }, side, today, zone), lines, emptySet())
    }

    private fun openPatientDemo(): TodayFlow {
        waitForText("Try the demo")
        compose.onAllNodesWithText("As a patient and caregiver").onFirst().performScrollTo().performClick()
        val flow = demoFlow()
        waitForText("${flow.done} of ${flow.total} done")
        return flow
    }

    @Test
    fun aMassageTickedOffMovesTheDayOn() {
        val flow = openPatientDemo()
        compose.onAllNodesWithText("3. Massage the arm").onFirst().performScrollTo().performClick()
        waitForText("For the caregiver")
        waitForText("After the 1st exercise")
        compose.onAllNodesWithText("Massage done").onFirst().performScrollTo().performClick()
        waitForText("${flow.done + 1} of ${flow.total} done")
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "today-massage-done.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // The day ends with its trophy, locked until every step is done.
        compose.onAllNodesWithText("Your daily goal").onFirst().performScrollTo()
        waitForText("Finish all ${flow.total} steps to complete your day.")
        val end = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "today-flow-end.png")).use { end.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theMmtTestStartsWithTheSetUpOfBothTests() {
        openPatientDemo()
        compose.onAllNodesWithText("1. MMT test").onFirst().performScrollTo()
        // The measurement screen runs a per-frame loop: drive the clock by hand from here on.
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText("1. MMT test").onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Step 1 of 3: Sensors").fetchSemanticsNodes().isNotEmpty() }
        waitForText("Shoulder test")
        waitForText("Test 1 of 2")
    }
}
