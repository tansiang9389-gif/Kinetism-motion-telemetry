package com.kinetism.app.ui.games

import com.kinetism.app.ui.session.LiveArm
import com.kinetism.app.ui.session.SensorPort
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.Mode
import com.kinetism.domain.game.Stage
import com.kinetism.domain.game.pnf3d.ZONE_ENTER
import com.kinetism.domain.game.starsFor
import com.kinetism.domain.math.Quat
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.plans.PlanItem
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.TimedFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A whole round through the simulator, the live arm and the session, as the screen runs it (no Android). */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaySessionTest {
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
    private val spoken = mutableListOf<String>()
    private val speaker =
        object : GameSpeaker {
            override fun speak(
                text: String,
                urgent: Boolean,
            ) {
                spoken += text
            }

            override fun stop() = Unit

            override fun shutdown() = Unit
        }
    private val saved = mutableListOf<GameSessionRow>()
    private val patient = PatientRow(id = "10000000-0000-0000-0000-0000000000a1", patientCode = "PT-1", fullName = "Siti", affectedSide = "right")
    private val itemId = "30000000-0000-0000-0000-0000000000b2"

    @BeforeTest
    fun setMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun tick(
        arm: LiveArm,
        seconds: Double,
    ) {
        repeat((seconds / 0.02).roundToInt()) {
            now += 20_000_000L
            arm.tick()
        }
    }

    private fun calibratedArm(side: Side): LiveArm {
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
        assertTrue(arm.state.value.isCalibrated, "simulator calibration: ${arm.state.value.message}")
        return arm
    }

    private fun session(
        arm: LiveArm,
        isDemo: Boolean,
    ): PlaySession {
        val session = PlaySession(speaker)
        session.env = PlayEnv(arm, isDemo, patient, CoroutineScope(UnconfinedTestDispatcher()), emptyList()) { saved += it }
        return session
    }

    private fun item(
        key: String,
        reps: Int,
    ) = PlanItem(itemId, key, 2, "active_assisted", reps, caregiverRequired = true, caregiverInstructions = "", resistanceNote = "")

    /** Ticks the arm and steps the round at 50 Hz, as the screen's frame loop does, until the result or [seconds]. */
    private fun play(
        arm: LiveArm,
        session: PlaySession,
        seconds: Double,
    ) {
        repeat((seconds / 0.02).roundToInt()) {
            now += 20_000_000L
            session.step(arm.tick(), 0.02)
            if (session.result != null) return
        }
    }

    @Test
    fun aDemoReachRoundPlayedByTheSimulatorIsSavedAsSimulatorData() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = true)
        session.start(RoundSpec(GameLevel.SUPINE, Side.RIGHT, null, 1, item("supine_lift", 1), warmup = false))
        session.autoPlay = true
        play(arm, session, 60.0)
        val result = assertNotNull(session.result, "the simulator's autopilot finishes the round")
        assertEquals(SaveState.Saved, result.save)
        assertEquals(100.0, result.scorePercent, "every target reached")
        val row = saved.single()
        assertEquals(MeasurementRow.DATA_SOURCE_SIMULATOR, row.dataSource)
        assertEquals("supine_lift", row.exerciseKey)
        assertEquals("active_assisted", row.assistanceMode)
        assertEquals(itemId, row.planItemId)
        assertEquals(1, row.reps)
        assertTrue("Go!" in spoken)
        assertTrue(spoken.last().startsWith("Brilliant! 100 percent"), spoken.last())
    }

    @Test
    fun theSimulatorInARealAccountIsPracticeOnly() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = false)
        session.start(RoundSpec(GameLevel.ANTI_GRAVITY, Side.RIGHT, 90.0, 1, item("antigravity_raise", 1), warmup = false))
        session.autoPlay = true
        play(arm, session, 60.0)
        val result = assertNotNull(session.result)
        assertEquals(SaveState.NotSaved(PRACTICE_NOT_SAVED), result.save)
        assertTrue(saved.isEmpty(), "simulator rounds of a real account are never saved")
        assertTrue(spoken.last().startsWith("Practice round:"), spoken.last())
        assertTrue(assertNotNull(session.game).practice)
    }

    @Test
    fun autoPlayWalksTheDiagonalAndSlicesTheFruit() {
        val arm = calibratedArm(Side.LEFT)
        val session = session(arm, isDemo = true)
        session.start(RoundSpec(GameLevel.PNF_D2, Side.LEFT, null, 1, item("pnf_d2", 1), warmup = false))
        session.autoPlay = true
        play(arm, session, 60.0)
        val result = assertNotNull(session.result, "one rep of the reference movement")
        assertEquals(1, result.reps)
        assertTrue(result.scorePercent >= 80.0, "score ${result.scorePercent}")
        val row = saved.single()
        assertEquals("pnf_d2", row.exerciseKey)
        assertEquals(result.scorePercent, row.gameScore)
        assertTrue("Go!" in spoken)
    }

    @Test
    fun theWarmUpIsNeverSavedEvenInTheDemo() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = true)
        session.start(assertNotNull(roundSpec(PlayTarget.Warmup, Side.RIGHT, null)))
        session.autoPlay = true
        play(arm, session, 120.0)
        val result = assertNotNull(session.result, "the autopilot traces all three apples")
        assertEquals(3, result.reps)
        assertEquals(SaveState.NotSaved(PRACTICE_NOT_SAVED), result.save)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun aTouchOnTheStartRingPutsTheVirtualHandThere() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = false)
        session.start(RoundSpec(GameLevel.PNF_D1, Side.RIGHT, null, 2, item("pnf_d1", 2), warmup = false))
        // The renderer sets the projector up every frame; here the test does it.
        session.projector.setup(session.camera, 1600f, 720f)
        val round = assertIs<Mode.Pnf3d>(assertNotNull(session.game).mode).round
        val start = round.trajectory.start
        assertTrue(session.projector.project(start))
        session.simTouch(session.projector.x, session.projector.y)
        play(arm, session, 0.6)
        val wrist = assertNotNull(session.live?.skeleton).wrist
        assertTrue((wrist - start).length() < ZONE_ENTER * 0.5, "wrist $wrist, start $start")
        // Held there after "Go", the rep starts.
        play(arm, session, 3.5)
        assertEquals(1, round.rep)
        assertEquals(0 to 2, session.hud.repDone to session.hud.repTotal, "the tally: none of the two reps done yet")
    }

    @Test
    fun theHudScoreIsTheMeanOfTheRepsDoneSoFar() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = true)
        session.start(RoundSpec(GameLevel.PNF_D1, Side.RIGHT, null, 2, item("pnf_d1", 2), warmup = false))
        session.autoPlay = true
        play(arm, session, 0.1)
        assertNull(session.hud.scorePercent, "a dash until the first rep")
        var steps = 0
        while (session.hud.repDone < 1 && session.result == null && steps++ < 3_000) play(arm, session, 0.02)
        assertEquals(1 to 2, session.hud.repDone to session.hud.repTotal)
        val rep = assertIs<Mode.Pnf3d>(assertNotNull(session.game).mode).round.results.single()
        val mean = rep.spatialScore * 100.0
        assertTrue(mean > 0.0, "the first rep scored: $mean")
        assertEquals(mean.roundToInt(), session.hud.scorePercent, "one rep of two: its own quality, not half of it")
        assertEquals(starsFor(mean), session.hud.stars)
    }

    @Test
    fun pausingFreezesTheCountdownAndTheClock() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = false)
        session.start(RoundSpec(GameLevel.TABLETOP, Side.RIGHT, null, 1, item("tabletop_slide", 1), warmup = false))
        play(arm, session, 1.1)
        assertEquals(2, session.hud.countdown)
        val game = assertNotNull(session.game)
        val before = assertIs<Stage.Countdown>(game.stage).secondsLeft
        session.togglePause()
        play(arm, session, 5.0)
        assertEquals(before, assertIs<Stage.Countdown>(game.stage).secondsLeft, "the countdown waits while paused")
        session.togglePause()
        play(arm, session, 3.0)
        assertEquals(Stage.Playing, game.stage)
        assertTrue("Go!" in spoken)
    }

    @Test
    fun aRoundNeverStartsBeforeTheSensorsAreCalibrated() {
        val arm = LiveArm(port, patient.id, Side.RIGHT, clock)
        arm.connect(Source.SIMULATOR)
        tick(arm, 0.5)
        val session = session(arm, isDemo = true)
        session.start(RoundSpec(GameLevel.PNF_D1, Side.RIGHT, null, 1, item("pnf_d1", 1), warmup = false))
        assertEquals(PlayStage.BRIEFING, session.stage, "the briefing and its calibration step come first")
        assertNull(session.game)
    }

    @Test
    fun playAgainAfterTheCalibrationWasLostCalibratesFirst() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = true)
        val spec = RoundSpec(GameLevel.SUPINE, Side.RIGHT, null, 1, item("supine_lift", 1), warmup = false)
        session.start(spec)
        session.autoPlay = true
        play(arm, session, 60.0)
        assertNotNull(session.result)
        // Between rounds the simulator is restarted: its calibration does not survive that.
        arm.disconnect()
        arm.connect(Source.SIMULATOR)
        tick(arm, 0.5)
        assertFalse(arm.state.value.isCalibrated)
        session.playAgain()
        assertEquals(PlayStage.BRIEFING, session.stage, "back to the briefing to calibrate again")
        assertNull(session.game)
        assertEquals(spec, session.spec, "the briefing is for the same exercise")
    }

    @Test
    fun itHurtsStopsTheRoundUnsavedAndTheBriefingSaysToRest() {
        val arm = calibratedArm(Side.RIGHT)
        val session = session(arm, isDemo = true)
        val spec = RoundSpec(GameLevel.PNF_D1, Side.RIGHT, null, 2, item("pnf_d1", 2), warmup = false)
        session.start(spec)
        session.autoPlay = true
        play(arm, session, 6.0)
        session.togglePause()
        session.stopForPain()
        assertEquals(PlayStage.BRIEFING, session.stage)
        assertNull(session.game)
        assertNull(session.result)
        assertTrue(saved.isEmpty(), "a round stopped for pain is never saved")
        assertTrue(session.stoppedForPain)
        assertEquals(PAIN_LINE, spoken.last())
        session.start(spec)
        assertFalse(session.stoppedForPain, "the next round clears the advice")
        assertEquals(PlayStage.PLAYING, session.stage)
    }
}
