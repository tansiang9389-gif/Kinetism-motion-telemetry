package com.kinetism.app.ui.games

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.kinetism.app.ui.session.LiveArm
import com.kinetism.app.ui.session.SensorPort
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.plans.PlanItem
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.TimedFrame
import com.kinetism.ui.theme.KinetismTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** Renders each 3D game mid-round (simulator autopilot) and saves screenshots to `app/build/screenshots/`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h380dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GameRenderTest {
    @get:Rule
    val compose = createComposeRule()

    private var now = 1_000_000_000_000L
    private val clock = { now }
    private val link = SensorLink(clock)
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
    private val patient = PatientRow(id = "10000000-0000-0000-0000-0000000000a1", patientCode = "PT-1", fullName = "Siti", affectedSide = "right")

    private fun tick(
        arm: LiveArm,
        seconds: Double,
        session: PlaySession? = null,
    ) {
        repeat((seconds / 0.02).roundToInt()) {
            now += 20_000_000L
            val state = arm.tick()
            session?.step(state, 0.02)
        }
    }

    private fun session(
        level: GameLevel,
        warmup: Boolean,
        seconds: Double,
        side: Side = Side.RIGHT,
    ): PlaySession {
        val arm = LiveArm(port, patient.id, side, clock)
        arm.connect(Source.SIMULATOR)
        arm.simRestPose()
        tick(arm, 0.2)
        arm.startRestCapture()
        tick(arm, 1.2)
        arm.simForwardPose()
        tick(arm, 0.2)
        arm.startForwardCapture()
        tick(arm, 1.2)
        val session = PlaySession(null)
        session.env = PlayEnv(arm, isDemo = true, patient, CoroutineScope(Dispatchers.Unconfined), emptyList()) { }
        val item = PlanItem("30000000-0000-0000-0000-0000000000b2", level.key, 2, "active_assisted", 2, true, "", "")
        session.start(RoundSpec(level, side, null, 2, if (warmup) null else item, warmup))
        session.autoPlay = true
        tick(arm, seconds, session)
        return session
    }

    private fun shot(
        name: String,
        session: PlaySession,
    ) {
        compose.setContent { KinetismTheme { GameStage(session, isDemo = true, onDone = {}) } }
        compose.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun pnfDiagonalMidSwipe() {
        val session = session(GameLevel.PNF_D2, warmup = false, seconds = 5.6)
        shot("game-pnf-d2", session)
        compose.onNodeWithText("Pause").assertExists()
    }

    @Test
    fun leftArmDiagonalIsMirrored() {
        val session = session(GameLevel.PNF_D1, warmup = false, seconds = 5.0, side = Side.LEFT)
        shot("game-pnf-d1-left", session)
    }

    @Test
    fun reachTargets() {
        val session = session(GameLevel.SUPINE, warmup = false, seconds = 4.4)
        shot("game-supine", session)
    }

    @Test
    fun appleWarmUp() {
        val session = session(GameLevel.APPLE_TRACE, warmup = true, seconds = 4.4)
        shot("game-apple", session)
    }

    @Test
    fun resultCard() {
        val session = session(GameLevel.ISOMETRIC, warmup = false, seconds = 40.0)
        shot("game-result", session)
        compose.onNodeWithText("Play again").assertExists()
    }
}
