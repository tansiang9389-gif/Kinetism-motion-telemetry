package com.kinetism.app.ui.games

import com.kinetism.app.ui.patient.visiblePlans
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.FruitKind
import com.kinetism.domain.game.Game
import com.kinetism.domain.game.GameEvent
import com.kinetism.domain.game.HOLD_SECONDS
import com.kinetism.domain.game.Hand
import com.kinetism.domain.game.Mode
import com.kinetism.domain.game.TARGET_SECONDS
import com.kinetism.domain.game.pnf3d.PnfEvent
import com.kinetism.domain.math.Pt
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.model.GameSession
import com.kinetism.domain.model.SOURCE_ANDROID
import com.kinetism.domain.plans.PlanItem
import com.kinetism.ui.body.hasMoveFrames
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayLogicTest {
    private val patientId = "10000000-0000-0000-0000-0000000000a1"
    private val itemId = "30000000-0000-0000-0000-0000000000a1"
    private val now: Instant = Instant.parse("2026-12-05T10:00:00Z")

    private fun session(
        level: GameLevel = GameLevel.PNF_D2,
        score: Double = 82.5,
        accuracy: Double = 77.0,
    ) = GameSession(
        id = "game-1-abcd",
        patientId = patientId,
        patientName = "A",
        side = Side.LEFT,
        level = level,
        scorePercent = score,
        points = 640,
        stars = 2,
        reps = 8,
        cleanReps = 6,
        bombsHit = 1,
        maxCombo = 4,
        accuracyPercent = accuracy,
        completionPercent = 100.0,
        durationSeconds = 61.5,
        maxElevationDeg = 120.0,
        recordedAt = Instant.parse("2026-11-30T10:00:00Z"),
        source = SOURCE_ANDROID,
    )

    private fun item(
        id: String = itemId,
        key: String = "pnf_d2",
        mode: String = "active",
        reps: Int? = 8,
    ) = PlanItem(
        id = id,
        exerciseKey = key,
        exerciseLevel = 2,
        assistanceMode = mode,
        reps = reps,
        caregiverRequired = false,
        caregiverInstructions = "",
        resistanceNote = "",
    )

    // ---- The saved row (desktop `game_row`)

    @Test
    fun aRoundRowNamesTheExerciseAndCarriesTheSessionFacts() {
        val row = assertNotNull(gameSessionRow(session(), item(), "8f1c2d9e-0000-4000-8000-000000000001", simulated = false))
        assertEquals("8f1c2d9e-0000-4000-8000-000000000001", row.clientId)
        assertEquals(patientId, row.patientId)
        assertEquals(itemId, row.planItemId)
        assertEquals("Level 2 - PNF D2 Slice", row.gameName)
        assertEquals("pnf_d2", row.exerciseKey)
        assertEquals("active", row.assistanceMode)
        assertEquals(8, row.reps)
        assertEquals(6, row.cleanReps)
        assertEquals(61.5, row.durationS)
        assertEquals(120.0, row.maxAngleDeg)
        assertEquals(77.0, row.spatialScore)
        assertEquals(82.5, row.gameScore)
        assertEquals(MeasurementRow.DATA_SOURCE_LIVE, row.dataSource)
        assertEquals("2026-11-30T10:00:00Z", row.recordedAt)
        // Forearm rotation is scored separately and never invented.
        assertNull(row.rotationScore)
        assertNull(row.romDeg)
    }

    @Test
    fun theResultsJsonHasTheDesktopKeys() {
        val results = assertNotNull(gameSessionRow(session(), item(), "c", simulated = false)).results
        assertEquals(setOf("side", "level_index", "points", "stars", "bombs_hit", "max_combo", "completion_percent"), results.keys)
        assertEquals("left", results.getValue("side").jsonPrimitive.content)
        assertEquals(2, results.getValue("level_index").jsonPrimitive.int)
        assertEquals(640L, results.getValue("points").jsonPrimitive.long)
        assertEquals(2, results.getValue("stars").jsonPrimitive.int)
        assertEquals(1, results.getValue("bombs_hit").jsonPrimitive.int)
        assertEquals(4, results.getValue("max_combo").jsonPrimitive.int)
        assertEquals(100.0, results.getValue("completion_percent").jsonPrimitive.double)
    }

    @Test
    fun scoresAreClampedToThePercentRangeTheDatabaseAccepts() {
        val high = assertNotNull(gameSessionRow(session(score = 130.0, accuracy = -5.0), item(), "c", simulated = false))
        assertEquals(100.0, high.gameScore)
        assertEquals(0.0, high.spatialScore)
        val broken = assertNotNull(gameSessionRow(session(score = Double.NaN, accuracy = Double.POSITIVE_INFINITY), item(), "c", simulated = false))
        assertEquals(0.0, broken.gameScore)
        assertEquals(0.0, broken.spatialScore)
    }

    @Test
    fun roundsThatCannotBeUploadedHaveNoRow() {
        assertNull(gameSessionRow(session(GameLevel.APPLE_TRACE), item(key = "apple_trace"), "c", simulated = false), "the apple is not a plan exercise")
        assertNull(gameSessionRow(session(), item(id = "not-a-uuid"), "c", simulated = false), "only server item ids upload")
    }

    @Test
    fun theSimulatorIsPracticeInARealAccountAndLabelledInTheDemo() {
        val live = decideSave(session(), item(), warmup = false, simulatorUsed = false, isDemo = false, clientId = "c")
        assertEquals(MeasurementRow.DATA_SOURCE_LIVE, assertNotNull(live.row).dataSource)
        assertNull(live.notSavedReason)

        val simulated = decideSave(session(), item(), warmup = false, simulatorUsed = true, isDemo = false, clientId = "c")
        assertNull(simulated.row, "simulator data is never saved in a real account")
        assertEquals(PRACTICE_NOT_SAVED, simulated.notSavedReason)

        val demo = decideSave(session(), item(), warmup = false, simulatorUsed = true, isDemo = true, clientId = "c")
        assertEquals(MeasurementRow.DATA_SOURCE_SIMULATOR, assertNotNull(demo.row).dataSource)

        assertTrue(isPracticeRound(warmup = false, simulatorUsed = true, isDemo = false))
        assertFalse(isPracticeRound(warmup = false, simulatorUsed = true, isDemo = true))
    }

    @Test
    fun theWarmUpAndRoundsWithoutAPlanItemAreNeverSaved() {
        assertNull(decideSave(session(GameLevel.APPLE_TRACE), null, warmup = true, simulatorUsed = false, isDemo = true, clientId = "c").row)
        assertNull(decideSave(session(), null, warmup = false, simulatorUsed = false, isDemo = false, clientId = "c").row)
        assertNotNull(decideSave(session(GameLevel.APPLE_TRACE), item(key = "apple_trace"), false, false, false, "c").notSavedReason)
    }

    // ---- Reps and the round

    @Test
    fun repsComeFromThePlanOrTheLevelDefault() {
        assertEquals(8, roundReps(null, GameLevel.PNF_D1))
        assertEquals(8, roundReps(0, GameLevel.PNF_D2))
        assertEquals(5, roundReps(5, GameLevel.PNF_D2))
        for (level in GameLevel.REACH + GameLevel.ACTIVE) {
            assertEquals(3, roundReps(null, level), "$level")
            assertEquals(3, roundReps(-2, level), "$level")
        }
        assertEquals(6, roundReps(6, GameLevel.TABLETOP))
    }

    @Test
    fun aPlanItemBuildsTheMatching3dRound() {
        val pnf = assertNotNull(roundSpec(PlayTarget.Exercise(plan(), item(key = "pnf_d1", reps = null), GameLevel.PNF_D1), Side.LEFT, 110.0))
        val game = buildGame(pnf)
        val round = assertIs<Mode.Pnf3d>(game.mode).round
        assertEquals(8, round.config.reps)
        assertNull(round.config.rotation, "plan rounds never score forearm rotation")
        assertEquals(Side.LEFT, round.config.side)
        assertFalse(game.practice)

        val reach = assertNotNull(roundSpec(PlayTarget.Exercise(plan(), item(key = "supine_lift", reps = 4), GameLevel.SUPINE), Side.RIGHT, null))
        assertEquals(4, assertIs<Mode.Reach>(buildGame(reach).mode).round.reps)

        val warmup = assertNotNull(roundSpec(PlayTarget.Warmup, Side.RIGHT, null))
        val apple = buildGame(warmup)
        assertIs<Mode.Apple3d>(apple.mode)
        assertTrue(apple.practice, "the warm-up is practice")
        assertNull(roundSpec(PlayTarget.Unavailable("t", "m"), Side.RIGHT, null))
    }

    // ---- Plan item lookup

    private fun itemRow(
        id: String,
        key: String = "pnf_d1",
    ) = PlanItemRow(id = id, exerciseKey = key, exerciseLevel = 2, assistanceMode = "active_assisted", prescribedReps = 6, caregiverRequired = true)

    private fun planRow(
        id: String,
        status: String,
        items: List<PlanItemRow>,
        validUntil: String? = "2027-01-01T00:00:00Z",
    ) = PlanRow(id = id, patientId = patientId, version = 1, status = status, validUntil = validUntil, createdAt = "2026-11-01T00:00:00Z", items = items)

    private fun plan() = assertNotNull(visiblePlans(listOf(planRow("p", "approved", listOf(itemRow(itemId))))).firstOrNull())

    @Test
    fun onlyItemsOfACurrentlyApprovedPlanArePlayable() {
        val rows =
            listOf(
                planRow("approved", "approved", listOf(itemRow("a1"), itemRow("a2", "tabletop_slide"), itemRow("a3", "shoulder_shrug"))),
                planRow("pending", "pending", listOf(itemRow("p1")), validUntil = null),
                planRow("expired", "approved", listOf(itemRow("e1")), validUntil = "2026-12-01T00:00:00Z"),
                planRow("rejected", "rejected", listOf(itemRow("r1")), validUntil = null),
            )
        val playable = assertIs<PlayTarget.Exercise>(resolvePlayTarget("a2", rows, now))
        assertEquals(GameLevel.TABLETOP, playable.level)
        assertEquals("approved", playable.plan.id)
        assertEquals(6, playable.item.reps)

        assertEquals("Waiting for Physiotherapist Approval", assertIs<PlayTarget.Unavailable>(resolvePlayTarget("p1", rows, now)).title)
        assertEquals("Your exercise plan has ended", assertIs<PlayTarget.Unavailable>(resolvePlayTarget("e1", rows, now)).title)
        assertEquals("This plan was not approved", assertIs<PlayTarget.Unavailable>(resolvePlayTarget("r1", rows, now)).title)
        assertEquals("Exercise not found", assertIs<PlayTarget.Unavailable>(resolvePlayTarget("nope", rows, now)).title)
        assertEquals("No game for this exercise yet", assertIs<PlayTarget.Unavailable>(resolvePlayTarget("a3", rows, now)).title)
        assertEquals(PlayTarget.Warmup, resolvePlayTarget(WARMUP_APPLE_ID, emptyList(), now))
    }

    // ---- Range of motion and history

    private fun measurement(
        movement: String,
        side: String,
        peak: Double?,
    ) = MeasurementRow(clientId = "c", patientId = patientId, movement = movement, side = side, peakAngleDeg = peak, recordedAt = "2026-11-30T10:00:00Z")

    @Test
    fun theRangeOfMotionIsTheBestAbductionPeakOnTheAffectedSide() {
        val rows =
            listOf(
                measurement("shoulder_abduction", "right", 95.0),
                measurement("shoulder_abduction", "right", 110.0),
                measurement("shoulder_abduction", "left", 150.0),
                measurement("elbow_flexion", "right", 140.0),
                measurement("shoulder_abduction", "right", null),
                measurement("shoulder_abduction", "right", Double.NaN),
            )
        assertEquals(110.0, bestAbductionPeak(rows, Side.RIGHT))
        assertEquals(150.0, bestAbductionPeak(rows, Side.LEFT))
        assertNull(bestAbductionPeak(emptyList(), Side.RIGHT))
    }

    private fun played(
        key: String,
        score: Double?,
    ) = GameSessionRow(
        clientId = "c-$key-$score",
        patientId = patientId,
        planItemId = itemId,
        gameName = key,
        exerciseKey = key,
        assistanceMode = "active",
        gameScore = score,
        recordedAt = "2026-11-30T10:00:00Z",
    )

    @Test
    fun theBestScoreBeforeAndTheUnlockLineFollowTheDesktop() {
        val rows = listOf(played("pnf_d1", 64.0), played("pnf_d1", 72.5), played("pnf_d2", 95.0), played("pnf_d1", null))
        assertEquals(72.5, bestScoreBefore(rows, "pnf_d1"))
        assertNull(bestScoreBefore(rows, "tabletop_slide"))

        assertTrue(assertNotNull(unlockLine(GameLevel.PNF_D1, 85.0, 72.5, saved = true)).startsWith("New level unlocked: Level 2 - PNF D2 Slice"))
        assertTrue(unlockedNow(GameLevel.APPLE_TRACE, 79.9, 80.0), "80% is the unlock line")
        assertFalse(unlockedNow(GameLevel.PNF_D1, 90.0, 85.0), "already unlocked before")
        assertNull(unlockLine(GameLevel.PNF_D1, 85.0, 90.0, saved = true))
        assertEquals("Score 80% to unlock the next level - keep going!", unlockLine(GameLevel.PNF_D1, 60.0, null, saved = true))
        assertNull(unlockLine(GameLevel.PNF_D2, 85.0, null, saved = true), "no level after D2")
        assertNull(unlockLine(GameLevel.TABLETOP, 50.0, null, saved = true), "reach games are not in the chain")
        assertNull(unlockLine(GameLevel.PNF_D1, 85.0, 70.0, saved = false), "practice never unlocks")
    }

    // ---- The result card

    @Test
    fun theHudScoreOfAReachGameIsTheShareOfTargetsReachedSoFar() {
        val game = Game.newReach(GameLevel.TABLETOP, Side.RIGHT, null, 2)
        val round = assertIs<Mode.Reach>(game.mode).round
        val perRound = round.targets.size

        fun hit() {
            val t = assertNotNull(round.current())
            round.update(Hand(t.dir, t.anchor(round.reach)), HOLD_SECONDS + 0.01)
        }

        fun miss() {
            val t = assertNotNull(round.current())
            round.update(Hand(t.dir.scale(-1.0), t.anchor(round.reach).scale(-1.0)), TARGET_SECONDS)
        }
        assertNull(runningScore(game), "a dash before the first target")
        miss()
        repeat(perRound - 1) { hit() }
        assertEquals(1, round.rep, "the first round is over")
        hit()
        hit()
        // The round in progress counts too: all but one of the targets tried were reached.
        assertEquals(100.0 * (perRound + 1) / (perRound + 2), assertNotNull(runningScore(game)), 1e-9)
        while (!round.finished()) hit()
        assertEquals(game.scorePercent(), assertNotNull(runningScore(game)), 1e-9, "it meets the result at the end")
    }

    @Test
    fun theResultSummaryNamesRepsCleanRepsAndTheShoulder() {
        assertEquals("8 reps · 7 clean · shoulder up to 96°", resultSummary(GameLevel.PNF_D2, 8, 7, 95.6))
        assertEquals("3 apples · 2 perfect · shoulder up to 0°", resultSummary(GameLevel.APPLE_TRACE, 3, 2, Double.NaN))
    }

    @Test
    fun theResultArcCountsTodaysExercisesAndFillsTheOneThisRoundCompleted() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 12, 5)
        val p = assertNotNull(visiblePlans(listOf(planRow("p", "approved", listOf(itemRow("a1"), itemRow("a2", "pnf_d2"), itemRow("a3", "tabletop_slide"))))).firstOrNull())

        fun round(
            key: String,
            id: String,
            at: String = "2026-12-05T09:00:00Z",
        ) = played(key, 80.0).copy(clientId = id, recordedAt = at)
        val yesterday = round("pnf_d1", "old", "2026-12-04T09:00:00Z")
        assertEquals(PlanToday(3, 1, 0), planToday(p, listOf(yesterday), "a2", "new", today, zone), "this round counts before it reaches the history, and fills in")
        assertEquals(PlanToday(3, 1, 0), planToday(p, listOf(yesterday, round("pnf_d2", "new")), "a2", "new", today, zone), "and once it has")
        assertEquals(PlanToday(3, 1, null), planToday(p, listOf(round("pnf_d2", "first"), round("pnf_d2", "new")), "a2", "new", today, zone), "a second round of the day fills nothing new")
        assertEquals(PlanToday(3, 0, null), planToday(p, emptyList(), "a2", null, today, zone), "a round not kept counts for nothing")
        assertNull(planToday(null, emptyList(), "a2", "new", today, zone))
        assertEquals("One exercise left today", leftTodayText(PlanToday(3, 2, 1).left))
        assertEquals("2 exercises left today", leftTodayText(2))
        assertEquals("All exercises done today", leftTodayText(0))
    }

    // ---- The exercise screen

    @Test
    fun theExerciseScreenCountsThisExercisesRoundsAndShowsTheNewestScoresOldestFirst() {
        fun round(
            key: String,
            score: Double?,
            at: String,
        ) = played(key, score).copy(clientId = "$key-$at", recordedAt = at)
        val rows =
            listOf(
                round("pnf_d1", 70.0, "2026-12-04T09:00:00Z"),
                round("pnf_d1", 64.0, "2026-11-28T09:00:00Z"),
                round("pnf_d2", 99.0, "2026-12-05T09:00:00Z"),
                round("pnf_d1", null, "2026-12-01T09:00:00Z"),
                round("pnf_d1", 88.0, "2026-12-05T09:00:00Z"),
                round("pnf_d1", 72.0, "2026-11-30T09:00:00Z"),
                round("pnf_d1", 81.0, "2026-12-02T09:00:00Z"),
                round("pnf_d1", 77.0, "2026-12-03T09:00:00Z"),
            )
        val stats = roundStats(rows, "pnf_d1")
        assertEquals(7, stats.rounds, "every round of the exercise, also one without a score")
        assertEquals(88.0, stats.best, "never another exercise's score")
        assertEquals(listOf(72.0, 81.0, 77.0, 70.0, 88.0), stats.last, "the five newest scores, oldest first")
        assertEquals(RoundStats(0, null, emptyList()), roundStats(rows, "tabletop_slide"))
    }

    @Test
    fun theDotsUnderThePictureSayWhereTheExerciseIsInThePlan() {
        val p = assertNotNull(visiblePlans(listOf(planRow("p", "approved", listOf(itemRow("a1"), itemRow("a2", "pnf_d2"), itemRow("a3", "tabletop_slide"))))).firstOrNull())
        assertEquals(2 to 3, planPosition(p, p.items[1]))
        assertNull(planPosition(p, p.items[0].copy(id = "elsewhere")))
    }

    @Test
    fun everyGameButTheWarmUpShowsHowToMoveInThreeStills() {
        for (level in GameLevel.entries) {
            val steps = moveSteps(level)
            if (level == GameLevel.APPLE_TRACE) {
                assertTrue(steps.isEmpty())
            } else {
                assertEquals(3, steps.size, level.key)
                assertTrue(hasMoveFrames(level.key), "${level.key} has its stills")
            }
            assertTrue(moveCue(level).isNotBlank())
        }
    }

    // ---- Voice

    @Test
    fun voiceLinesFollowTheDesktopEvents() {
        assertEquals(VoiceLine("Go!", true), voiceLine(GameEvent.Go))
        assertEquals(VoiceLine("Slice the fruit!", false), voiceLine(GameEvent.RepStarted(1)))
        assertNull(voiceLine(GameEvent.RepStarted(2)))
        assertEquals(VoiceLine("Combo 3!", false), voiceLine(GameEvent.RepDone(clean = true, combo = 3)))
        assertEquals(VoiceLine("Good effort. Follow the dotted line.", false), voiceLine(GameEvent.RepDone(clean = false, combo = 0)))
        assertNull(voiceLine(GameEvent.RepDone(clean = true, combo = 0)))
        assertEquals(VoiceLine("Careful! Stay on the diagonal.", true), voiceLine(GameEvent.BombHit(Pt.ZERO)))
        assertEquals(VoiceLine("Great start! Follow the outline.", false), voiceLine(GameEvent.TraceStarted))
        assertEquals(VoiceLine("Halfway there!", false), voiceLine(GameEvent.TraceMilestone(50)))
        assertNull(voiceLine(GameEvent.TraceMilestone(25)))
        assertEquals(VoiceLine("Perfect apple!", true), voiceLine(GameEvent.Apple3dDone(0.95)))
        assertEquals(VoiceLine("Apple done!", true), voiceLine(GameEvent.Apple3dDone(0.5)))
        assertNull(voiceLine(GameEvent.FruitSliced(Pt.ZERO, FruitKind.LEMON, true)))
        assertNull(voiceLine(GameEvent.TargetReached))
        assertNull(voiceLine(GameEvent.ReachedTop))
        assertNull(voiceLine(GameEvent.Finished(90.0, 3)), "the finished line needs the round")
    }

    @Test
    fun aDiscardedRepIsSaidAndShown() {
        assertEquals(VoiceLine(REP_NOT_COUNTED, true), rawVoiceLine(PnfEvent.RepDiscarded))
        assertEquals("Movement tracking unavailable. This rep was not counted", REP_NOT_COUNTED)
        assertNull(rawVoiceLine(PnfEvent.TrackingLost))
        assertEquals(listOf(REP_NOT_COUNTED), feedbackLines(PnfEvent.RepDiscarded))
        assertEquals(listOf("Round complete"), feedbackLines(PnfEvent.Finished))
        assertNull(feedbackLines(PnfEvent.ReachedTop))
    }

    @Test
    fun theFinishedLineDependsOnPracticeUnlockAndStars() {
        assertEquals("Practice round: 84 percent.", finishedLine(84.0, 2, practice = true, unlocked = true).text)
        assertEquals("Amazing! 84 percent. New level unlocked!", finishedLine(84.0, 2, practice = false, unlocked = true).text)
        assertEquals("Brilliant! 93 percent, three stars!", finishedLine(93.0, 3, practice = false, unlocked = false).text)
        assertEquals("Well done! 84 percent.", finishedLine(84.0, 2, practice = false, unlocked = false).text)
        assertEquals("Good work! 40 percent. Let's try again.", finishedLine(40.0, 0, practice = false, unlocked = false).text)
        assertTrue(finishedLine(40.0, 0, practice = false, unlocked = false).urgent)
    }

    @Test
    fun anEmptyScoreReadsAsZeroNotMinusZero() {
        // The domain's empty Rust-style sum is -0.0 before the first apple is done.
        assertEquals("0%", percentText(-0.0))
        assertEquals("0%", percentText(Double.NaN))
        assertEquals("83%", percentText(82.5))
    }
}
