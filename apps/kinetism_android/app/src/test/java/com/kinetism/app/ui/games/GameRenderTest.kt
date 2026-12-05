package com.kinetism.app.ui.games

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.kinetism.app.ui.session.LiveArm
import com.kinetism.app.ui.session.SensorPort
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.Mode
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Renders each 3D game mid-round (simulator autopilot) and saves screenshots to `app/build/screenshots/`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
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
        planToday: PlanToday? = null,
    ) {
        compose.setContent { KinetismTheme { GameStage(session, isDemo = true, onDone = {}, planToday = planToday) } }
        compose.waitForIdle()
        save(name)
    }

    private fun save(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun pnfDiagonalMidSwipe() {
        val session = session(GameLevel.PNF_D2, warmup = false, seconds = 5.6)
        shot("game-pnf-d2", session)
        compose.onNodeWithContentDescription("Pause").assertExists()
        // Three watch-style fields: reps, the running score with its stars, the shoulder angle.
        compose.onNodeWithContentDescription("of 2 reps", substring = true).assertExists()
        compose.onNodeWithContentDescription("Score", substring = true).assertExists()
        compose.onNodeWithContentDescription("degrees, best", substring = true).assertExists()
        compose.onNodeWithText("End round").assertExists()
    }

    @Test
    fun theGameStaysBlackInWhiteMode() {
        val session = session(GameLevel.PNF_D1, warmup = false, seconds = 3.0)
        compose.setContent { KinetismTheme(dark = false) { GameStage(session, isDemo = true, onDone = {}) } }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val pixel = Color(bitmap.getPixel(3, bitmap.height / 2))
        assertTrue(pixel.luminance() < 0.05f, "the scene stays black in White mode: $pixel")
        // The HUD is themed black too: beside its icon, the pause button's face is a dark well.
        val pause = compose.onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot
        val face = Color(bitmap.getPixel((pause.left + pause.width * 0.2f).toInt(), pause.center.y.toInt()))
        assertTrue(face.luminance() < 0.1f, "the HUD stays dark in White mode: $face")
        compose.onNodeWithContentDescription("of 2 reps", substring = true).assertExists()
    }

    @Test
    fun pausingOffersAOneTapStopForPain() {
        val session = session(GameLevel.PNF_D1, warmup = false, seconds = 4.0)
        compose.setContent { KinetismTheme { GameStage(session, isDemo = true, onDone = {}) } }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithText("It hurts, stop now").assertExists()
        compose.onNodeWithText("Resume").assertExists()
        compose.onNodeWithText("Simulator: saved to the demo only.").assertExists()
        save("game-paused")
        compose.onNodeWithText("It hurts, stop now").performClick()
        compose.waitForIdle()
        assertEquals(PlayStage.BRIEFING, session.stage, "the round ends at once")
        assertTrue(session.stoppedForPain, "the briefing tells the patient to rest")
        assertNull(session.result, "nothing to save")
    }

    @Test
    fun theHudBandsStayClearAtTheLargestText() {
        RuntimeEnvironment.setFontScale(2.0f)
        val session = session(GameLevel.PNF_D1, warmup = false, seconds = 4.0)
        // The tallest bottom band: the simulator without auto-play also shows how to drag the hand.
        session.autoPlay = false
        shot("game-pnf-d1-large-text", session)
        val height = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        val top = compose.onNodeWithTag(HUD_TOP_TAG).fetchSemanticsNode().boundsInRoot.bottom / height
        val bottom = compose.onNodeWithTag(HUD_BOTTOM_TAG).fetchSemanticsNode().boundsInRoot.top / height
        println("HUD bands at 2x text: top band ends %.3f, bottom band starts %.3f".format(top, bottom))
        // The scene's key points sit between 0.16 and 0.68 of the height (see the framing test below).
        assertTrue(top <= 0.16f, "the top band ends above the scene: $top")
        assertTrue(bottom >= 0.68f, "the bottom band starts below the scene: $bottom")
        compose.onNodeWithText("Simulator").assertExists()
        compose.onNodeWithText("Drag on the scene to move the hand").assertExists()
    }

    @Test
    fun uprightEveryGameStaysBetweenTheTopAndBottomControls() {
        // An upright 411 x 891 dp phone at xxhdpi; the HUD keeps the top and bottom bands.
        val width = 1233f
        val height = 2673f
        val outside = mutableListOf<String>()
        for (level in GameLevel.entries) {
            for (side in Side.entries) {
                val session = session(level, warmup = level == GameLevel.APPLE_TRACE, seconds = 1.0, side = side)
                val p = session.projector
                p.setup(session.camera, width, height)
                for (point in keyPoints(session.game?.mode)) {
                    val shown = p.project(point)
                    val x = p.x / width
                    val y = p.y / height
                    println("$level $side x=%.3f y=%.3f".format(x, y))
                    if (!shown || x !in 0.06f..0.94f || y !in 0.16f..0.68f) outside += "$level $side x=%.3f y=%.3f".format(x, y)
                }
            }
        }
        assertTrue(outside.isEmpty(), outside.joinToString("\n"))
    }

    /** The places a player must reach: the diagonal and its fruit, the reach targets, the apple outline. */
    private fun keyPoints(mode: Mode?): List<Vec3> = when (mode) {
        is Mode.Pnf3d -> (0..20).map { mode.round.trajectory.point(it / 20.0) } + mode.round.fruits.map { it.pos }
        is Mode.Reach -> mode.round.targets.map { it.anchor(mode.round.reach) }
        is Mode.Apple3d -> mode.round.tracer.path.points
        else -> error("not a 3D game: $mode")
    }

    @Test
    @Config(qualifiers = "w800dp-h380dp-land-xhdpi")
    fun sidewaysTabletsKeepTheSideLayout() {
        val session = session(GameLevel.PNF_D1, warmup = false, seconds = 5.0)
        shot("game-pnf-d1-sideways", session)
        compose.onNodeWithContentDescription("Pause").assertExists()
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
        // This round completed the third of the day's four exercises.
        shot("game-result", session, PlanToday(total = 4, done = 3, fresh = 2))
        compose.onNodeWithText("Play again").assertExists()
        compose.onNodeWithText("Done").assertExists()
        compose.onNodeWithContentDescription("of 3 stars", substring = true).assertExists()
        compose.onNodeWithContentDescription("3 of 4 exercises done today").assertExists()
        compose.onNodeWithText("One exercise left today").assertExists()
    }
}
