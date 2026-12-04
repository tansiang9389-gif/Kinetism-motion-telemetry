package com.kinetism.domain.game

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.pnf3d.Frame
import com.kinetism.domain.game.pnf3d.PnfPattern
import com.kinetism.domain.game.pnf3d.RotationRule
import com.kinetism.domain.game.pnf3d.Trajectory
import com.kinetism.domain.kinematics.RotationDirection
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.dist
import com.kinetism.domain.math.lerp
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.model.GameSession
import com.kinetism.domain.model.Patient
import com.kinetism.domain.model.SOURCE_ANDROID
import com.kinetism.domain.model.UNLOCK_SCORE_PERCENT
import com.kinetism.domain.model.newId
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.nextDown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class GameTest {
    /** The desktop's `Local` time zone, fixed so the streak tests do not depend on the machine. */
    private val zone: ZoneId = ZoneId.of("Asia/Kuala_Lumpur")

    private fun session(
        level: GameLevel,
        score: Double,
        at: Instant?,
    ): GameSession = GameSession(
        id = newId("g"),
        patientId = "p",
        patientName = "P",
        side = Side.RIGHT,
        level = level,
        scorePercent = score,
        points = 0,
        stars = starsFor(score),
        reps = 1,
        cleanReps = 0,
        bombsHit = 0,
        maxCombo = 0,
        accuracyPercent = 0.0,
        completionPercent = 0.0,
        durationSeconds = 0.0,
        maxElevationDeg = 0.0,
        recordedAt = at,
        source = "test",
    )

    private fun patient(): Patient = Patient(id = "p1", name = "Pat", code = "PT-1", arm = null, affectedSide = null, updatedAt = null)

    private fun Game.appleRound(): AppleRound = (mode as? Mode.Apple)?.round ?: fail("level 0 is the apple")

    private fun Game.pnfRound(): PnfRound = (mode as? Mode.Pnf)?.round ?: fail("a 2D PNF round")

    private fun Game.round3d() = (mode as? Mode.Pnf3d)?.round ?: fail("a 3D round")

    @Test
    fun a3dAppleRoundBecomesALevel0SessionAndAGapStopsTheClock() {
        val game = Game.newApple3d(Side.RIGHT, 120.0)
        game.updateApple3d(null, 0.0, 3.1)
        assertEquals(Stage.Playing, game.stage)
        repeat(100) { game.updateApple3d(null, 0.0, 0.1) }
        assertEquals(0.0, game.elapsed, "no tracking, no clock")
        var finished = false
        repeat(APPLES_PER_ROUND) {
            val round = (game.mode as? Mode.Apple3d)?.round ?: fail("a 3D apple round")
            for (p in round.tracer.path.points) {
                game.updateApple3d(Hand.fromWrist(p), 50.0, 0.05)
            }
            // Wait out the pause between apples.
            repeat(40) {
                if (game.updateApple3d(null, 0.0, 0.05).any { it is GameEvent.Finished }) {
                    finished = true
                }
            }
        }
        assertTrue(finished && game.stage == Stage.Finished)
        val session = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(GameLevel.APPLE_TRACE, session.level)
        assertEquals(APPLES_PER_ROUND, session.reps)
        assertTrue(session.scorePercent > 90.0, "${session.scorePercent}")
        assertEquals(50.0, session.maxElevationDeg)
    }

    @Test
    fun aReachRoundBecomesASessionWithItsOwnLevelAndHonestFields() {
        val game = Game.newReach(GameLevel.SUPINE, Side.RIGHT, 120.0, 1)
        game.updateReach(null, 0.0, 3.1)
        assertEquals(Stage.Playing, game.stage)
        val round = (game.mode as? Mode.Reach)?.round ?: fail("a reach round")
        val dirs = round.targets.map { it.dir }
        for (dir in dirs) {
            repeat(30) { game.updateReach(Hand.fromWrist(dir.scale(0.9)), 70.0, 0.05) }
        }
        assertEquals(Stage.Finished, game.stage)
        val session = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(GameLevel.SUPINE, session.level)
        assertEquals(Triple(1, 1, 0), Triple(session.reps, session.cleanReps, session.bombsHit))
        assertTrue(abs(session.scorePercent - 100.0) < 1e-9)
        assertEquals(70.0, session.maxElevationDeg)
    }

    @Test
    fun aSensorGapDoesNotRunTheReachClockOrTheDuration() {
        val game = Game.newReach(GameLevel.TABLETOP, Side.LEFT, null, 1)
        game.updateReach(null, 0.0, 3.1)
        repeat(100) { game.updateReach(null, 0.0, 0.1) }
        assertEquals(0.0, game.elapsed)
        assertEquals(0.0, game.scorePercent())
    }

    @Test
    fun unlocksFollowEightyPercentRule() {
        val now = Instant.now()
        val low = session(GameLevel.APPLE_TRACE, 79.9, now)
        val high = session(GameLevel.APPLE_TRACE, 80.0, now)
        assertTrue(isUnlocked(emptyList(), GameLevel.APPLE_TRACE, false))
        assertFalse(isUnlocked(listOf(low), GameLevel.PNF_D1, false))
        assertTrue(isUnlocked(listOf(low, high), GameLevel.PNF_D1, false))
        assertFalse(isUnlocked(listOf(high), GameLevel.PNF_D2, false))
        assertTrue(isUnlocked(emptyList(), GameLevel.PNF_D2, true))
    }

    @Test
    fun streakCountsConsecutiveLocalDays() {
        val today = LocalDate.now(zone)

        fun at(daysAgo: Long): Instant = today
            .minusDays(daysAgo)
            .atTime(12, 0)
            .atZone(zone)
            .toInstant()
        val g = listOf(0L, 1L, 2L, 4L).map { session(GameLevel.APPLE_TRACE, 50.0, at(it)) }
        assertEquals(3, streakDays(g, today, zone))
        assertEquals(2, streakDays(g.drop(1), today, zone), "yesterday keeps the streak alive")
        assertEquals(0, streakDays(g.drop(3), today, zone))
    }

    @Test
    fun starsAndGeometryAreSane() {
        assertEquals(3, starsFor(95.0))
        assertEquals(2, starsFor(80.0))
        assertEquals(1, starsFor(61.0))
        assertEquals(0, starsFor(10.0))
        for (rom in listOf(null, 30.0, 90.0, 170.0)) {
            for (side in listOf(Side.LEFT, Side.RIGHT)) {
                val (c, r) = appleGeometry(rom, side)
                assertTrue(dist(c, Pt(0.0, 0.0)) + r <= 0.93, "apple stays reachable")
                assertTrue(c.x * side.sign > 0.0, "apple on the measured side")
            }
        }
        assertTrue(reachFromRom(40.0) < reachFromRom(150.0))
    }

    @Test
    fun appleRoundCompletesAfterThreeApples() {
        val game = Game.new(GameLevel.APPLE_TRACE, Side.RIGHT, 110.0, 8, true, 1)
        val events = game.update(Pt(0.0, 0.0), 0.0, 3.1).toMutableList()
        assertTrue(GameEvent.Go in events)
        repeat(APPLES_PER_ROUND) {
            val tracer = game.appleRound().tracer
            val pts = tracer.path.points
            for (p in pts) {
                events += game.update(p, 70.0, 0.1)
            }
            events += game.update(pts.last(), 70.0, 0.1)
            repeat(20) { events += game.update(pts[0], 70.0, 0.1) }
        }
        assertEquals(Stage.Finished, game.stage)
        assertTrue(events.any { it is GameEvent.Finished && it.stars == 3 })
        val s = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(3, s.reps)
        assertTrue(s.scorePercent > 90.0)
        assertEquals(70.0, s.maxElevationDeg)
    }

    @Test
    fun skippingEndsPnfRoundWithPartialScore() {
        val game = Game.new(GameLevel.PNF_D1, Side.LEFT, null, 8, false, 2)
        game.update(Pt(0.0, 0.0), 0.0, 3.1)
        val last = game.skip().lastOrNull()
        assertTrue(last is GameEvent.Finished && last.stars == 0, "$last")
        assertTrue(game.scorePercent() == 0.0)
    }

    @Test
    fun starThresholdsAreInclusiveAtSixtyEightyAndNinetyPercent() {
        for ((score, stars) in listOf(
            Double.NaN to 0,
            0.0 to 0,
            60.0.nextDown() to 0,
            60.0 to 1,
            UNLOCK_SCORE_PERCENT.nextDown() to 1,
            UNLOCK_SCORE_PERCENT to 2,
            90.0.nextDown() to 2,
            90.0 to 3,
            100.0 to 3,
        )) {
            assertEquals(stars, starsFor(score), "$score%")
        }
        assertEquals(80.0, UNLOCK_SCORE_PERCENT, "two stars is exactly the score that unlocks the next level")
    }

    @Test
    fun savedScoreStarsAndUnlockAgreeAtTheRoundingBoundary() {
        val game = Game.new(GameLevel.APPLE_TRACE, Side.RIGHT, null, 8, true, 1)
        val round = game.appleRound()
        round.scores = MutableList(APPLES_PER_ROUND) { 0.7996 }
        round.done = APPLES_PER_ROUND
        assertTrue(game.scorePercent() < UNLOCK_SCORE_PERCENT, "raw score ${game.scorePercent()}")
        val s = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(80.0, s.scorePercent, "saved rounded to 0.1 %")
        assertEquals(starsFor(s.scorePercent), s.stars, "the saved stars match the saved score")
        assertEquals(2, game.stars(), "the result screen and level menu agree")
        assertTrue(isUnlocked(listOf(s), GameLevel.PNF_D1, false), "a saved 80 % unlocks level 1")
    }

    @Test
    fun streakIgnoresUndatedGamesAndCountsABusyDayOnce() {
        val today = LocalDate.of(2026, 3, 18)

        fun at(
            daysAgo: Long,
            hour: Int,
        ): Instant = today
            .minusDays(daysAgo)
            .atTime(hour, 0)
            .atZone(zone)
            .toInstant()

        fun game(
            level: GameLevel,
            at: Instant?,
        ): GameSession = session(level, 70.0, Instant.now()).copy(recordedAt = at)
        val games =
            listOf(
                game(GameLevel.APPLE_TRACE, at(0, 8)),
                game(GameLevel.PNF_D1, at(0, 12)),
                game(GameLevel.PNF_D2, at(0, 21)),
                game(GameLevel.APPLE_TRACE, at(1, 9)),
                game(GameLevel.PNF_D1, at(1, 18)),
                game(GameLevel.APPLE_TRACE, null),
                game(GameLevel.PNF_D1, null),
                game(GameLevel.APPLE_TRACE, at(3, 10)),
            )
        assertEquals(2, streakDays(games, today, zone), "five games over today and yesterday make a 2-day streak")
        assertEquals(0, streakDays(games.subList(5, 7), today, zone), "undated games only")
        assertEquals(
            1,
            streakDays(listOf(games[3], games[5], games[6]), today, zone),
            "undated games do not count as playing today",
        )
        assertEquals(0, streakDays(emptyList(), LocalDate.MIN, zone), "no day before the first date")
    }

    @Test
    fun aPauseOrSensorDropoutNeverBecomesOneLongSlice() {
        val game = Game.new(GameLevel.PNF_D2, Side.RIGHT, 150.0, 2, false, 11)
        assertTrue(GameEvent.Go in game.update(Pt(0.0, 0.0), 40.0, 3.1))
        val path = game.pnfRound().path
        assertTrue(GameEvent.RepStarted(1) in game.update(path.start, 40.0, 0.05))

        fun cleanSlices(events: List<GameEvent>): Int = events.count { it is GameEvent.FruitSliced && it.clean }
        val joined = game.deepCopy()
        assertEquals(
            3,
            cleanSlices(joined.update(path.end, 120.0, 0.05)),
            "joined across the gap, one jump to the top cuts every fruit cleanly",
        )

        // Paused (or no sensor data) at the basket while the hand moves to the top.
        game.interrupt()
        val events = game.update(path.end, 120.0, 0.05)
        assertTrue(events.none { it is GameEvent.FruitSliced }, "nothing is sliced across the gap: $events")
        assertTrue(GameEvent.ReachedTop in events, "the hand did reach the top")
    }

    @Test
    fun pnfLevelPlaysThroughTheGameLoopToASavedSession() {
        val game = Game.new(GameLevel.PNF_D2, Side.RIGHT, 150.0, 2, false, 11)
        assertTrue(game.update(Pt(0.0, 0.0), 40.0, 1.0).isEmpty(), "countdown still running")
        assertEquals(Stage.Countdown(2.0), game.stage)
        assertTrue(GameEvent.Go in game.update(Pt(0.0, 0.0), 40.0, 2.5))
        assertEquals(0.0, game.maxElevation, "the countdown does not count elevation")
        val path = game.pnfRound().path
        val events = mutableListOf<GameEvent>()
        repeat(2) {
            events += game.update(path.start, 100.0, 0.05)
            for (i in 0..60) {
                // Sensor glitches must not count as shoulder elevation.
                val glitch = if (i % 2 == 0) Double.NaN else Double.POSITIVE_INFINITY
                events += game.update(path.point(i.toDouble() / 60.0), glitch, 0.05)
            }
            events += game.update(path.end, 120.0, 0.05)
            for (i in 0..30) {
                events += game.update(lerp(path.end, path.start, i.toDouble() / 30.0), 100.0, 0.05)
            }
        }
        assertEquals(Stage.Finished, game.stage)
        assertEquals(2, events.count { it is GameEvent.RepStarted })
        assertEquals(6, events.count { it is GameEvent.FruitSliced && it.clean }, "every fruit sliced cleanly")
        assertEquals(2, events.count { it == GameEvent.ReachedTop })
        assertTrue(GameEvent.RepDone(clean = true, combo = 2) in events)
        assertTrue(events.any { it is GameEvent.Finished && it.stars == 3 }, "finished with three stars")

        val s = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(
            listOf<Any>(GameLevel.PNF_D2, Side.RIGHT, 2, 2, 0, 2),
            listOf<Any>(s.level, s.side, s.reps, s.cleanReps, s.bombsHit, s.maxCombo),
        )
        assertEquals(100.0, s.completionPercent)
        assertTrue(s.scorePercent >= 95.0, "score ${s.scorePercent}")
        assertTrue(s.accuracyPercent >= 95.0, "accuracy ${s.accuracyPercent}")
        assertEquals(120.0, s.maxElevationDeg, "non-finite elevation samples are ignored")
        assertEquals(game.points(), s.points)
        assertEquals("p1" to SOURCE_ANDROID, s.patientId to s.source)
        assertTrue(s.durationSeconds > 0.0)

        assertTrue(game.update(path.start, 170.0, 0.05).isEmpty(), "a finished game ignores input")
        assertTrue(game.skip().isEmpty(), "nothing to skip after the round")
        assertEquals(120.0, game.maxElevation)
    }

    @Test
    fun skippingApplesScoresPartialTracingAndWaitsForThePause() {
        val game = Game.new(GameLevel.APPLE_TRACE, Side.LEFT, null, 8, true, 4)
        assertTrue(GameEvent.Go in game.update(Pt(0.0, 0.0), 0.0, 3.1))
        val tracer = game.appleRound().tracer
        val pts = tracer.path.points
        for (p in pts.subList(0, pts.size / 4)) {
            game.update(p, 60.0, 0.1)
        }
        val events = game.skip()
        val sliced = events.singleOrNull() as? GameEvent.AppleSliced ?: fail("expected one sliced apple, got $events")
        val score = sliced.score
        val round = game.appleRound()
        val coverage = round.tracer.coverage()
        assertEquals(round.tracer.score(), score, "a skipped apple keeps its tracing score")
        assertTrue(coverage > 0.15 && coverage < 0.5, "partial outline traced: $coverage")
        assertTrue(score > 0.0 && score < 0.8, "partial credit: $score")
        assertTrue(game.skip().isEmpty(), "skip is ignored while the next apple is coming")

        for (apple in 2..APPLES_PER_ROUND) {
            repeat(15) { game.update(Pt(3.0, 3.0), 60.0, 0.1) }
            val skipped = game.skip()
            val first = skipped.firstOrNull()
            assertTrue(first is GameEvent.AppleSliced && first.score == 0.0, "untraced apple $apple scores zero: $skipped")
            assertEquals(
                apple == APPLES_PER_ROUND,
                skipped.any { it is GameEvent.Finished },
                "the round ends after the last apple",
            )
        }
        assertEquals(Stage.Finished, game.stage)
        val expected = score / APPLES_PER_ROUND.toDouble() * 100.0
        assertTrue(
            abs(game.scorePercent() - expected) < 1e-9,
            "skipped apples count as zero: ${game.scorePercent()} vs $expected",
        )
        assertEquals(0, game.stars())
        val s = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(listOf<Any>(GameLevel.APPLE_TRACE, Side.LEFT, 3, 0), listOf<Any>(s.level, s.side, s.reps, s.cleanReps))
        assertTrue(s.completionPercent < 20.0, "completion ${s.completionPercent}")
        assertTrue(game.skip().isEmpty(), "nothing to skip after the round")
    }

    private fun frame3d(
        path: Trajectory,
        t: Double,
    ): Frame {
        val wrist = path.point(t)
        return Frame(wrist, wrist + path.tangent(t).scale(0.42), null)
    }

    /** One clean rep along the 3D path: dwell at the start, swipe, return. */
    private fun play3dRep(
        game: Game,
        path: Trajectory,
    ): List<GameEvent> {
        val events = mutableListOf<GameEvent>()
        repeat(8) { events += game.update3d(frame3d(path, 0.0), 50.0, 0.05).first }
        for (i in 1..60) {
            val t = i.toDouble() / 60.0
            events += game.update3d(frame3d(path, t), 80.0 + t * 40.0, 0.05).first
        }
        for (i in 1..20) {
            val t = 1.0 - i.toDouble() / 20.0
            events += game.update3d(frame3d(path, t), 60.0, 0.05).first
        }
        return events
    }

    @Test
    fun a3dRoundCountsDownScoresStarsAndSavesLikeThe2dGame() {
        val game = Game.new3d(GameLevel.PNF_D2, Side.RIGHT, 150.0, 2, null)
        val round = game.round3d()
        val path = round.trajectory
        assertEquals(PnfPattern.D2_FLEXION, round.config.pattern)
        // The countdown does not score or count elevation.
        val (countdown, _) = game.update3d(frame3d(path, 0.0), 90.0, 1.0)
        assertTrue(countdown.isEmpty() && game.stage is Stage.Countdown)
        assertEquals(0.0, game.maxElevation)
        assertTrue(GameEvent.Go in game.update3d(null, 0.0, 3.0).first)

        val events = play3dRep(game, path).toMutableList()
        events += play3dRep(game, path)
        assertEquals(Stage.Finished, game.stage)
        assertTrue(events.any { it is GameEvent.Finished && it.stars == 3 }, "$events")
        assertTrue(game.finalScore() > 90.0, "${game.finalScore()}")
        assertEquals(3, game.stars())
        assertTrue(game.maxElevation >= 120.0 - 1e-9, "elevation is tracked")
        val fruit = events.count { it is GameEvent.FruitSliced }
        assertTrue(fruit >= 6, "fruit was sliced in 3D: $fruit")

        val session = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(GameLevel.PNF_D2, session.level)
        assertEquals(Triple(2, 2, 0), Triple(session.reps, session.cleanReps, session.bombsHit))
        assertTrue(abs(session.completionPercent - 100.0) < 1e-9)
        assertTrue(session.accuracyPercent > 90.0)
        assertEquals(game.finalScore(), session.scorePercent)
    }

    @Test
    fun a3dRoundWithoutTrackingScoresNothing() {
        val game = Game.new3d(GameLevel.PNF_D1, Side.LEFT, null, 3, null)
        game.update3d(null, 0.0, 3.1)
        assertEquals(Stage.Playing, game.stage)
        repeat(400) {
            game.interrupt()
            val (events, _) = game.update3d(null, 0.0, 0.05)
            assertTrue(events.isEmpty(), "$events")
        }
        assertEquals(0L, game.points())
        assertTrue(game.finalScore() == 0.0)
        assertEquals(0, game.stars())
        val session = game.toSession(patient(), Instant.now(), SOURCE_ANDROID)
        assertEquals(0, session.reps)
        assertTrue(session.accuracyPercent == 0.0)
        // Ending early finishes the round with no credit.
        val last = game.skip().lastOrNull()
        assertTrue(last is GameEvent.Finished && last.stars == 0, "$last")
    }

    @Test
    fun a3dRoundUsesThePatientsRangeForItsReachAndBothLevelsPickTheirDiagonal() {
        val full = Game.new3d(GameLevel.PNF_D1, Side.RIGHT, 150.0, 5, null)
        val small = Game.new3d(GameLevel.PNF_D1, Side.RIGHT, 60.0, 5, null)
        val a = full.round3d()
        val b = small.round3d()
        assertTrue(a.config.reach > b.config.reach)
        assertTrue((a.trajectory.end - b.trajectory.end).length() > 0.1, "a smaller range shortens the diagonal")
        assertEquals(PnfPattern.D1_FLEXION, a.config.pattern)
        val c = Game.new3d(GameLevel.PNF_D2, Side.LEFT, null, 5, null).round3d()
        assertEquals(PnfPattern.D2_FLEXION to Side.LEFT, c.config.pattern to c.config.side)
    }

    /** One clean rep with the forearm turning toward supination by [peak] degrees. */
    private fun play3dRepTurning(
        game: Game,
        path: Trajectory,
        peak: Double,
    ) {
        fun frame(t: Double): Frame = frame3d(path, t).copy(rotationDeg = -peak * t)
        repeat(8) { game.update3d(frame(0.0), 50.0, 0.05) }
        for (i in 1..60) {
            game.update3d(frame(i.toDouble() / 60.0), 90.0, 0.05)
        }
        for (i in 1..20) {
            game.update3d(frame(1.0 - i.toDouble() / 20.0), 60.0, 0.05)
        }
    }

    @Test
    fun forearmRotationAssessmentIsOptionalAndNeverChangesTheScore() {
        fun run(
            rule: RotationRule?,
            peak: Double,
        ): Game {
            val game = Game.new3d(GameLevel.PNF_D2, Side.RIGHT, 150.0, 2, rule)
            val path = game.round3d().trajectory
            game.update3d(null, 0.0, 3.1)
            repeat(2) { play3dRepTurning(game, path, peak) }
            return game
        }

        fun rate(g: Game): Double? = g.round3d().rotationRate()
        val supination = RotationRule.placeholder(RotationDirection.SUPINATION)
        val off = run(null, 40.0)
        val reached = run(supination, 40.0)
        val tooLittle = run(supination, 8.0)
        val wrongWay = run(RotationRule.placeholder(RotationDirection.PRONATION), 40.0)

        assertNull(rate(off), "rotation is not assessed unless asked for")
        assertEquals(1.0, rate(reached))
        assertEquals(0.0, rate(tooLittle))
        assertEquals(0.0, rate(wrongWay), "the wrong direction does not count")
        // The spatial result is the same whatever happens to the forearm.
        for (g in listOf(reached, tooLittle, wrongWay)) {
            assertEquals(off.finalScore(), g.finalScore())
            assertEquals(off.points(), g.points())
            assertEquals(off.stars(), g.stars())
            val a = g.toSession(patient(), Instant.now(), SOURCE_ANDROID)
            val b = off.toSession(patient(), Instant.now(), SOURCE_ANDROID)
            assertEquals(
                listOf<Any>(b.scorePercent, b.reps, b.cleanReps, b.accuracyPercent, b.completionPercent),
                listOf<Any>(a.scorePercent, a.reps, a.cleanReps, a.accuracyPercent, a.completionPercent),
            )
        }
        assertTrue(off.finalScore() > 90.0, "and a round without rotation plays normally")
        // The repetitions carry both results.
        val r = tooLittle.round3d()
        val report = r.results[0].report(r.config.rotation)
        assertTrue(report.spatialOk, "the path and fruit were fine")
        assertTrue(assertNotNull(report.rotation, "assessed").second.startsWith("Not reached"))
    }
}
