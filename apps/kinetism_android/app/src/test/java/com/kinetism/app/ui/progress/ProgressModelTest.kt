package com.kinetism.app.ui.progress

import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoSeed
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.guideline
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val UTC: ZoneId = ZoneOffset.UTC
private val TODAY: LocalDate = LocalDate.of(2026, 12, 5)
private val NOW: Instant = TODAY.atTime(20, 0).atZone(UTC).toInstant()
private val PATIENT = PatientRow(id = "p1", patientCode = "PT-1", fullName = "Pat Test", affectedSide = "right")

private var counter = 0

private fun at(
    daysAgo: Long,
    hour: Int = 12,
): String = TODAY
    .minusDays(daysAgo)
    .atTime(hour, 0)
    .atZone(UTC)
    .toInstant()
    .toString()

private fun assessment(
    movement: Movement,
    time: String,
    estimate: Int?,
    confirmed: Int? = null,
    modifier: String? = null,
    side: String = "right",
): MmtAssessmentRow = MmtAssessmentRow(
    clientId = "a${counter++}",
    patientId = "p1",
    side = side,
    movement = movement.key,
    assessedAt = time,
    provisionalGrade = estimate,
    status = if (confirmed != null) MmtAssessmentRow.STATUS_CONFIRMED else MmtAssessmentRow.STATUS_PROVISIONAL,
    clinicalGrade = confirmed,
    clinicalModifier = modifier,
    confirmedAt = confirmed?.let { time },
)

private fun game(
    key: String,
    time: String,
    score: Double? = 70.0,
): GameSessionRow = GameSessionRow(
    clientId = "g${counter++}",
    patientId = "p1",
    planItemId = "item",
    gameName = key,
    exerciseKey = key,
    assistanceMode = "active",
    gameScore = score,
    recordedAt = time,
)

private fun measurement(
    movement: Movement,
    daysAgo: Long,
    peak: Double,
    side: String = "right",
): MeasurementRow = MeasurementRow(
    clientId = "m${counter++}",
    patientId = "p1",
    movement = movement.key,
    side = side,
    peakAngleDeg = peak,
    recordedAt = at(daysAgo),
)

private fun progress(
    assessments: List<MmtAssessmentRow> = emptyList(),
    measurements: List<MeasurementRow> = emptyList(),
    games: List<GameSessionRow> = emptyList(),
    patient: PatientRow = PATIENT,
    zone: ZoneId = UTC,
): ProgressModel = buildProgress(patient, assessments, measurements, games, NOW, zone)

class ProgressModelTest {
    @Test
    fun `daily grades keep the best confirmed grade and game days count sessions`() {
        val yesterday = TODAY.minusDays(1)
        val rows =
            listOf(
                assessment(Movement.SHOULDER_ABDUCTION, at(0, 10), 2, confirmed = 2),
                assessment(Movement.SHOULDER_ABDUCTION, at(0, 19), 3, confirmed = 3),
                assessment(Movement.SHOULDER_ABDUCTION, at(0, 12), 1, confirmed = 1),
                assessment(Movement.SHOULDER_ABDUCTION, at(1, 12), 2, confirmed = 2),
                assessment(Movement.SHOULDER_ABDUCTION, at(0, 15), 5),
                assessment(Movement.ELBOW_FLEXION, at(0, 12), 5, confirmed = 5),
                assessment(Movement.SHOULDER_ABDUCTION, "", 4, confirmed = 4),
            )
        val assessed = parseAssessments(rows, UTC)
        assertEquals(
            listOf(yesterday to GradeValue(2), TODAY to GradeValue(3)),
            dailyBestConfirmed(assessed.filter { it.movement == Movement.SHOULDER_ABDUCTION }).toList(),
            "best confirmed shoulder grade per day; the undated row and the provisional 5 are skipped",
        )
        assertEquals(GradeValue(5), dailyBestConfirmed(assessed.filter { it.movement == Movement.ELBOW_FLEXION })[TODAY])
        assertTrue(progress(assessments = rows).muscle(Muscle.PECTORALIS_MAJOR).dailyBest.isEmpty(), "no MMT test grades the pectoralis")

        val games =
            parseGames(
                listOf(
                    game("pnf_d1", at(0, 10)),
                    game("pnf_d1", at(0, 12)),
                    game("pnf_d2", at(1, 12)),
                    game("apple_trace", ""),
                    game("unknown_game", at(0, 9)),
                ),
                UTC,
            )
        assertEquals(listOf(TODAY to 2), gameDays(games, Muscle.PECTORALIS_MAJOR).toList(), "two D1 sessions today train the pectoralis")
        assertEquals(listOf(yesterday to 1), gameDays(games, Muscle.SUPRASPINATUS).toList(), "D2 trains supraspinatus; undated games are skipped")
        assertTrue(gameDays(games, Muscle.BICEPS_BRACHII).isEmpty())
    }

    @Test
    fun `streak counts consecutive local days and yesterday keeps it alive`() {
        val days = listOf(0L, 1L, 2L, 4L).map { TODAY.minusDays(it) }
        assertEquals(3, streakDays(days.toSet(), TODAY))
        assertEquals(2, streakDays(days.drop(1).toSet(), TODAY), "yesterday keeps the streak alive")
        assertEquals(0, streakDays(days.drop(3).toSet(), TODAY))
        assertEquals(0, streakDays(emptySet(), LocalDate.MIN), "no day before the first date")
        assertEquals(1, streakDays(setOf(LocalDate.MIN), LocalDate.MIN))
    }

    @Test
    fun `streak ignores undated games and counts a busy day once`() {
        val rows =
            listOf(
                game("apple_trace", at(0, 8)),
                game("pnf_d1", at(0, 12)),
                game("pnf_d2", at(0, 19)),
                game("apple_trace", at(1, 9)),
                game("pnf_d1", at(1, 18)),
                game("apple_trace", ""),
                game("pnf_d1", "not a date"),
                game("apple_trace", at(3, 10)),
            )
        assertEquals(2, progress(games = rows).streakDays, "five games over today and yesterday make a 2-day streak")
        assertEquals(0, progress(games = rows.subList(5, 7)).streakDays, "undated games only")
        assertEquals(1, progress(games = listOf(rows[3], rows[5], rows[6])).streakDays, "undated games do not count as playing today")
    }

    @Test
    fun `local days follow the injected zone`() {
        val rows = listOf(assessment(Movement.ELBOW_FLEXION, "2026-12-04T23:30:00Z", 3, confirmed = 3))
        val utc = progress(assessments = rows).muscle(Muscle.BICEPS_BRACHII)
        val kualaLumpur = progress(assessments = rows, zone = ZoneId.of("Asia/Kuala_Lumpur")).muscle(Muscle.BICEPS_BRACHII)
        assertEquals(LocalDate.of(2026, 12, 4), utc.latestConfirmed?.day)
        assertEquals(LocalDate.of(2026, 12, 5), kualaLumpur.latestConfirmed?.day, "07:30 the next morning in UTC+8")
    }

    @Test
    fun `grades order with modifiers and modifiers only exist for grades 2 to 4`() {
        val scale = listOf(GradeValue.of(2, "minus"), GradeValue.of(2, null), GradeValue.of(2, "plus"), GradeValue.of(3, "minus"), GradeValue.of(3, null))
        assertEquals(scale, scale.shuffled(Random(7)).sorted())
        assertEquals(listOf("2-", "2", "2+", "3-", "3"), scale.map { it.label })
        assertEquals(GradeValue(5), GradeValue.of(5, "plus"), "grade 5 cannot carry a +")
        assertEquals(GradeValue(1), GradeValue.of(1, "minus"), "neither can grade 1")
        assertTrue(GradeValue(0) < GradeValue(1), "grades 0 and 1 stay distinct")
        assertEquals("3 minus", GradeValue(3, GradeModifier.MINUS).spoken)
        assertEquals(3.0 - 1.0 / 3.0, GradeValue(3, GradeModifier.MINUS).chartValue, 1e-9)
    }

    @Test
    fun `latest confirmed grade and its change since the previous measurement day`() {
        val rising =
            progress(
                assessments =
                listOf(
                    assessment(Movement.SHOULDER_ABDUCTION, at(21), 2, confirmed = 2),
                    assessment(Movement.SHOULDER_ABDUCTION, at(14), 2, confirmed = 2, modifier = "plus"),
                    assessment(Movement.SHOULDER_ABDUCTION, at(7), 3, confirmed = 3, modifier = "minus"),
                ),
            ).muscle(Muscle.MIDDLE_DELTOID)
        assertEquals("3-", rising.latestConfirmed?.value?.label)
        assertEquals(GradeChange(Trend.UP, GradeValue(2, GradeModifier.PLUS)), rising.change)
        assertEquals("▲ up from 2+", rising.change?.text)

        val falling =
            progress(
                assessments =
                listOf(
                    assessment(Movement.SHOULDER_ABDUCTION, at(7, 9), 3, confirmed = 2),
                    assessment(Movement.SHOULDER_ABDUCTION, at(7, 15), 3, confirmed = 3),
                    assessment(Movement.SHOULDER_ABDUCTION, at(2, 9), 3, confirmed = 3),
                    assessment(Movement.SHOULDER_ABDUCTION, at(2, 11), 2, confirmed = 2),
                ),
            ).muscle(Muscle.SUPRASPINATUS)
        assertEquals(GradeValue(2), falling.latestConfirmed?.value, "the latest test, not the best of its day")
        assertEquals(GradeChange(Trend.DOWN, GradeValue(3)), falling.change, "against the best grade of the previous measurement day")
        assertEquals("▼ down from 3", falling.change?.text)

        val same = progress(assessments = listOf(assessment(Movement.ELBOW_FLEXION, at(9), 3, confirmed = 3), assessment(Movement.ELBOW_FLEXION, at(1), 4, confirmed = 3)))
        assertEquals(Trend.SAME, same.muscle(Muscle.BICEPS_BRACHII).change?.trend)

        val first = progress(assessments = listOf(assessment(Movement.ELBOW_FLEXION, at(1), 3, confirmed = 4)))
        assertEquals(GradeChange(Trend.FIRST, null), first.muscle(Muscle.BICEPS_BRACHII).change)
    }

    @Test
    fun `provisional estimates stay apart from confirmed grades`() {
        val onlyEstimates = progress(assessments = listOf(assessment(Movement.SHOULDER_ABDUCTION, at(3), 2), assessment(Movement.SHOULDER_ABDUCTION, at(1), 3)))
        val deltoid = onlyEstimates.muscle(Muscle.MIDDLE_DELTOID)
        assertNull(deltoid.latestConfirmed, "an automatic estimate is never a confirmed grade")
        assertNull(deltoid.change)
        assertNull(onlyEstimates.bodyMapGrades.getValue(Muscle.MIDDLE_DELTOID), "the body map shows confirmed grades only")
        assertTrue(onlyEstimates.gridGrades(deltoid).all { it == null }, "the daily grid shows confirmed grades only")
        assertEquals(DatedGrade(GradeValue(3), Instant.parse(at(1)), TODAY.minusDays(1)), deltoid.pendingEstimate)
        assertEquals(listOf(TODAY.minusDays(3), TODAY.minusDays(1)), deltoid.dailyEstimates.keys.toList())
        assertNull(onlyEstimates.focus, "no next goal before a confirmed grade")
        assertEquals(TODAY.minusDays(1), deltoid.lastMeasured)

        val reviewedLater =
            progress(
                assessments =
                listOf(
                    assessment(Movement.SHOULDER_ABDUCTION, at(5), 2),
                    assessment(Movement.SHOULDER_ABDUCTION, at(3), 3, confirmed = 2, modifier = "plus"),
                ),
            ).muscle(Muscle.MIDDLE_DELTOID)
        assertEquals("2+", reviewedLater.latestConfirmed?.value?.label, "the physiotherapist's grade, not the estimate of 3")
        assertNull(reviewedLater.pendingEstimate, "an estimate older than the confirmed grade is not pending")
        assertEquals(listOf(TODAY.minusDays(5)), reviewedLater.dailyEstimates.keys.toList(), "a reviewed attempt is not plotted as provisional")
    }

    @Test
    fun `muscles map to their movement and game-only muscles have no grade`() {
        val model =
            progress(
                assessments = listOf(assessment(Movement.ELBOW_FLEXION, at(2), 3, confirmed = 3), assessment(Movement.SHOULDER_ABDUCTION, at(2), 2, confirmed = 2)),
                games = listOf(game("pnf_d1", at(0)), game("pnf_d2", at(0)), game("functional_reach", at(1))),
            )
        val grades = model.bodyMapGrades
        assertEquals(3, grades[Muscle.BICEPS_BRACHII], "elbow flexion grades the biceps")
        assertEquals(2, grades[Muscle.MIDDLE_DELTOID], "shoulder abduction grades the middle deltoid")
        assertEquals(2, grades[Muscle.SUPRASPINATUS], "and the supraspinatus")
        for (m in listOf(Muscle.ANTERIOR_DELTOID, Muscle.PECTORALIS_MAJOR, Muscle.INFRASPINATUS)) {
            assertTrue(model.muscle(m).gameOnly, "$m")
            assertNull(grades[m], "$m has no MMT test")
            assertTrue(model.muscle(m).gameSessionsByDay.isNotEmpty(), "$m is trained in games")
        }
        assertEquals(1, model.muscle(Muscle.BICEPS_BRACHII).gameSessionsSince(model.trendStart), "functional reach trains the biceps")
        assertEquals(Muscle.MIDDLE_DELTOID, model.focus?.muscle, "the lowest confirmed grade sets the next goal")
    }

    @Test
    fun `only the affected arm is shown and the default side is right`() {
        val rows =
            listOf(
                assessment(Movement.SHOULDER_ABDUCTION, at(2), 3, confirmed = 3, side = "right"),
                assessment(Movement.SHOULDER_ABDUCTION, at(1), 5, confirmed = 5, side = "left"),
            )
        val left = progress(assessments = rows, measurements = listOf(measurement(Movement.SHOULDER_ABDUCTION, 1, 170.0, side = "right")), patient = PATIENT.copy(affectedSide = "left"))
        assertEquals(Side.LEFT, left.side)
        assertEquals(5, left.bodyMapGrades[Muscle.MIDDLE_DELTOID])
        assertTrue(left.rom.isEmpty(), "the other arm's angles are left out")

        val unset = progress(assessments = rows, patient = PATIENT.copy(affectedSide = null))
        assertEquals(Side.RIGHT, unset.side)
        assertEquals(3, unset.bodyMapGrades[Muscle.MIDDLE_DELTOID])
    }

    @Test
    fun `the next goal is the draft guideline of the lowest confirmed grade`() {
        val model =
            progress(
                assessments =
                listOf(
                    assessment(Movement.ELBOW_FLEXION, at(4), 4, confirmed = 4),
                    assessment(Movement.SHOULDER_ABDUCTION, at(3), 3, confirmed = 2, modifier = "plus"),
                    assessment(Movement.SHOULDER_ABDUCTION, at(1), 4),
                ),
            )
        val goal = model.nextGoal
        assertEquals(Muscle.MIDDLE_DELTOID, goal?.muscle)
        assertEquals("2+", goal?.grade?.label, "the confirmed grade, not the newer estimate of 4")
        assertEquals(guideline(2), goal?.guideline)
        assertEquals("Grade 3: lift the arm out to the side to shoulder height (90 deg)", goal?.guideline?.nextGoal)
        assertTrue(DRAFT_LABEL.startsWith("DRAFT"))
        assertNull(progress(assessments = listOf(assessment(Movement.SHOULDER_ABDUCTION, at(1), 3))).nextGoal, "an estimate alone sets no goal")

        val biceps = model.muscle(Muscle.BICEPS_BRACHII)
        assertEquals(4, guidelineGrade(biceps, null), "the confirmed grade by default")
        assertEquals(1, guidelineGrade(biceps, 1), "the grade the physiotherapist picks")
        assertEquals(0, guidelineGrade(model.muscle(Muscle.INFRASPINATUS), null), "grade 0 guidance without a grade, as on the desktop")
    }

    @Test
    fun `empty data gives an empty model`() {
        val model = progress()
        assertTrue(model.isEmpty)
        assertNull(model.lastGame)
        assertNull(model.focus)
        assertEquals(0, model.streakDays)
        assertEquals(GRID_DAYS, model.gridDays.size)
        assertEquals(TODAY, model.gridDays.last())
        assertTrue(model.muscles.all { m -> model.gridGrades(m).all { it == null } && model.gridGames(m).all { it == 0 } })
        assertFalse(progress(games = listOf(game("pnf_d1", at(3)))).isEmpty)
    }

    @Test
    fun `demo patient SYN-001 rises from grade 2 to 3 and plays daily`() {
        val world = DemoSeed.build(NOW)
        val patient = world.patients.first { it.id == DemoIds.PATIENT_A }
        val model = buildProgress(patient, world.assessments, world.measurements, world.games, NOW, UTC)

        val deltoid = model.muscle(Muscle.MIDDLE_DELTOID)
        assertEquals("3-", deltoid.latestConfirmed?.value?.label)
        assertEquals(TODAY.minusDays(7), deltoid.latestConfirmed?.day)
        assertEquals(GradeChange(Trend.UP, GradeValue(2, GradeModifier.PLUS)), deltoid.change)
        assertEquals(GradeValue(3), deltoid.pendingEstimate?.value, "yesterday's unconfirmed estimate")
        assertEquals(TODAY.minusDays(1), deltoid.lastMeasured)
        assertEquals(GradeValue(3), model.muscle(Muscle.BICEPS_BRACHII).latestConfirmed?.value)
        assertEquals(Trend.SAME, model.muscle(Muscle.BICEPS_BRACHII).change?.trend)
        assertEquals(Muscle.MIDDLE_DELTOID, model.focus?.muscle, "3- is below the biceps' 3")
        assertEquals(mapOf(Movement.SHOULDER_ABDUCTION to TODAY.minusDays(1)), model.pendingEstimates.mapValues { it.value.day })

        assertEquals(23, model.games.size, "18 days of games, two sessions every fourth day")
        assertEquals(3, model.streakDays, "today, yesterday and the day before; none 3 days ago")
        assertEquals(TODAY, model.lastGame?.day)
        assertEquals(listOf(41.0, 63.0, 84.0, 92.0), model.rom.filter { it.movement == Movement.SHOULDER_ABDUCTION }.map { it.degrees })

        val grid = model.gridGrades(deltoid)
        assertEquals(3, grid[GRID_DAYS - 1 - 7], "3- shows as grade 3 a week ago")
        assertEquals(1, grid.count { it != null }, "yesterday's estimate is not in the grid")
        assertTrue(model.gridGames(model.muscle(Muscle.PECTORALIS_MAJOR)).sum() > 0, "D1 and supine games train the pectoralis")

        val lim = world.patients.first { it.id == DemoIds.PATIENT_B }
        val needsReview = buildProgress(lim, world.assessments, world.measurements, world.games, NOW, UTC).muscle(Muscle.MIDDLE_DELTOID)
        assertEquals(GradeValue(1), needsReview.latestConfirmed?.value)
        assertEquals(GradeValue(2), needsReview.pendingEstimate?.value)

        val rajesh = world.patients.first { it.id == DemoIds.PATIENT_C }
        val dropped = buildProgress(rajesh, world.assessments, world.measurements, world.games, NOW, UTC).muscle(Muscle.SUPRASPINATUS)
        assertEquals(GradeChange(Trend.DOWN, GradeValue(3)), dropped.change)
    }

    @Test
    fun `grid day labels mark today and every other day`() {
        val labels = gridDayLabels(progress().gridDays)
        assertEquals(GRID_DAYS, labels.size)
        assertEquals("5", labels.last())
        assertEquals("", labels[GRID_DAYS - 2])
        assertEquals("3", labels[GRID_DAYS - 3])
    }

    @Test
    fun `descriptions speak grades and changes`() {
        val model =
            progress(
                assessments =
                listOf(
                    assessment(Movement.SHOULDER_ABDUCTION, at(9), 2, confirmed = 2, modifier = "plus"),
                    assessment(Movement.SHOULDER_ABDUCTION, at(2), 3, confirmed = 3, modifier = "minus"),
                ),
            )
        assertEquals(
            "Middle deltoid: grade 3 minus, Fair, up from 2 plus. Confirmed grade from 3 Dec.",
            levelDescription(model.muscle(Muscle.MIDDLE_DELTOID)),
        )
        val grid = gridDescription(model)
        assertTrue(grid.contains("Middle deltoid: grade 2 plus on 26 Nov, 3 minus on 3 Dec"), grid)
        assertTrue(grid.contains("Anterior deltoid: no MMT test"), grid)
    }
}
