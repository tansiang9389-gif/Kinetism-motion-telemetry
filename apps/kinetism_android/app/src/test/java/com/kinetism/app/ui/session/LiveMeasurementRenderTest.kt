package com.kinetism.app.ui.session

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.TimedFrame
import com.kinetism.ui.theme.KinetismTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.test.assertTrue

/**
 * The live measurement (desktop "Step 5 · Live measurement") on a calibrated simulated arm driven
 * by a fake clock, as [LiveArmTest] drives it: the MMT estimate leads, the grade fan shows the
 * arm's zone and the zone the try reached, and the degrees and the reasons fold away until asked for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveMeasurementRenderTest {
    @get:Rule
    val compose = createComposeRule()

    private var now = 1_000_000_000_000L
    private val link = SensorLink { now }

    private val port =
        object : SensorPort {
            override fun source(): Source = link.source()

            override fun stats(): LinkStats = link.stats()

            override fun drain(): List<TimedFrame> = link.drain()

            override fun pushSimulated(
                upper: Quat,
                forearm: Quat?,
            ) = link.pushSimulated(FrameParser.encode(upper, forearm))

            override fun connect(
                source: Source,
                udpPort: Int,
            ) = link.reset(source, if (source == Source.SIMULATOR) LinkState.Simulated else LinkState.Idle)
        }

    private val arm = LiveArm(port, "p1", Side.RIGHT) { now }

    private fun run(seconds: Double) {
        repeat(Math.round(seconds / 0.02).toInt()) {
            now += 20_000_000L
            arm.tick()
        }
    }

    /** Calibrates the simulated arm with both poses, the arm then hanging straight. */
    private fun calibrate() {
        arm.connect(Source.SIMULATOR)
        arm.simRestPose()
        run(0.2)
        arm.startRestCapture()
        run(1.2)
        arm.simForwardPose()
        run(0.2)
        arm.startForwardCapture()
        run(1.2)
        assertTrue(arm.state.value.isCalibrated, "calibrated: ${arm.state.value.message}")
        arm.simSetAngles(elevationDeg = 0.0, planeDeg = 0.0, elbowDeg = 0.0)
        run(0.3)
        arm.resetPeaks()
    }

    /** Lifts the calibrated arm to [peak] and lowers it to [rest]. */
    private fun liftTo(
        peak: Double,
        rest: Double,
    ) {
        calibrate()
        arm.simSetAngles(elevationDeg = peak, planeDeg = 0.0)
        run(0.5)
        arm.simSetAngles(elevationDeg = rest, planeDeg = 0.0)
        run(0.5)
    }

    /** Bends the calibrated arm's elbow to [peak] and lowers the forearm to [rest]. */
    private fun bendTo(
        peak: Double,
        rest: Double,
    ) {
        calibrate()
        arm.simSetAngles(elevationDeg = 0.0, planeDeg = 0.0, elbowDeg = peak)
        run(0.5)
        arm.simSetAngles(elevationDeg = 0.0, planeDeg = 0.0, elbowDeg = rest)
        run(0.5)
    }

    private fun show(
        move: Movement,
        title: String,
    ) {
        val session = AssessSession(Side.RIGHT, null).apply { stage = AssessStage.LIVE }
        val live = arm.state.value
        compose.setContent {
            KinetismTheme(dark = true) {
                KScaffold(title = title, subtitle = "Right arm", onBack = {}) {
                    AssessSteps(current = 2)
                    LiveStage(
                        move = move,
                        live = live,
                        session = session,
                        arm = arm,
                        sizes = Anthropometrics(),
                        isDemo = true,
                        outbox = emptyList(),
                        finishLabel = "Next: elbow test",
                        onRecord = {},
                        onFinish = {},
                        onSkip = {},
                        onConnectSensor = {},
                    )
                }
            }
        }
    }

    private fun shot(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theLiveMeasurementLeadsWithTheMmtEstimateAndFoldsTheDegreesAway() {
        liftTo(peak = 88.0, rest = 40.0)
        show(Movement.SHOULDER_ABDUCTION, "Shoulder test")
        // Graded at the peak (88°) though the arm is down at 40° now.
        compose.onNodeWithContentDescription("Live MMT estimate: grade 3 of 5, Against gravity. An estimate: your physiotherapist checks it.").assertExists()
        compose.onNodeWithContentDescription("Step 3 of 3: Live MMT").assertExists()
        compose.onNodeWithContentDescription("Now in the grade 2 zone. This try reached the grade 3 zone.", substring = true).assertExists()
        compose.onNodeWithText("Record").assertExists()
        assertTrue(compose.onAllNodesWithText("Typical range", substring = true).fetchSemanticsNodes().isEmpty(), "the degrees are folded away")
        assertTrue(compose.onAllNodesWithText("Completes the test range", substring = true).fetchSemanticsNodes().isEmpty(), "the reasons are folded away")
        shot("live-measurement")

        compose.onNodeWithContentDescription("Why this grade").performClick()
        compose.onNodeWithText("Completes the test range", substring = true).assertExists()
        compose.onNodeWithText("Show").performScrollTo().performClick()
        compose.onNodeWithText("Typical range", substring = true).assertExists()
        compose.onNodeWithText("Hide").assertExists()
    }

    @Test
    fun theElbowFanTurnsWithTheForearmAndMarksTheReachedZone() {
        bendTo(peak = 110.0, rest = 60.0)
        val live = arm.state.value
        val peak = live.peak(Movement.ELBOW_FLEXION)
        val reached = gradeAttempt(live.attempt(Movement.ELBOW_FLEXION, Anthropometrics())).grade
        show(Movement.ELBOW_FLEXION, "Elbow test")
        compose.onNodeWithContentDescription("Live MMT estimate: grade $reached of 5", substring = true).assertExists()
        compose.onNodeWithContentDescription("This try reached the grade $reached zone.", substring = true).assertExists()
        assertTrue(compose.onAllNodesWithContentDescription("tested by your physiotherapist", substring = true).fetchSemanticsNodes().isEmpty(), "the elbow is graded up to 5 by the app")
        assertTrue(peak > 100.0, "peak $peak")
        shot("live-measurement-elbow")
    }
}
