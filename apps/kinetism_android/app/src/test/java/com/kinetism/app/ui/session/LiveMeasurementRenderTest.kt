package com.kinetism.app.ui.session

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import com.kinetism.ui.components.StepBar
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
 * by a fake clock, as [LiveArmTest] drives it: the MMT estimate leads and the degrees are folded
 * away until asked for.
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

    /** Calibrates the simulated arm, then lifts it to [peak] and lowers it to [rest]. */
    private fun liftTo(
        peak: Double,
        rest: Double,
    ) {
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
        arm.simSetAngles(elevationDeg = 0.0, planeDeg = 0.0)
        run(0.3)
        arm.resetPeaks()
        arm.simSetAngles(elevationDeg = peak, planeDeg = 0.0)
        run(0.5)
        arm.simSetAngles(elevationDeg = rest, planeDeg = 0.0)
        run(0.5)
    }

    @Test
    fun theLiveMeasurementLeadsWithTheMmtEstimateAndFoldsTheDegreesAway() {
        liftTo(peak = 88.0, rest = 40.0)
        val session = AssessSession(Side.RIGHT, null).apply { stage = AssessStage.LIVE }
        val live = arm.state.value
        compose.setContent {
            KinetismTheme(dark = true) {
                KScaffold(title = "MMT test", subtitle = "Test 1 of 2: shoulder test · right arm", onBack = {}) {
                    StepBar(listOf("Set up", "Calibrate", "Live measurement"), current = 2)
                    LiveStage(
                        move = Movement.SHOULDER_ABDUCTION,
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
        // Graded at the peak (88°) though the arm is down at 40° now.
        compose.onNodeWithContentDescription("Live MMT estimate: grade 3 of 5, Against gravity. An estimate: your physiotherapist checks it.").assertExists()
        compose.onNodeWithText("Step 3 · Live measurement").assertExists()
        assertTrue(compose.onAllNodesWithText("Typical range", substring = true).fetchSemanticsNodes().isEmpty(), "the degrees are folded away")
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "live-measurement.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        compose.onNodeWithText("Show").performScrollTo().performClick()
        compose.onNodeWithText("Typical range", substring = true).assertExists()
        compose.onNodeWithText("Hide").assertExists()
    }
}
