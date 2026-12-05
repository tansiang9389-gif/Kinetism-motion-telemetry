package com.kinetism.app.ui.patient

import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TodayFlowTest {
    private val zone: ZoneId = ZoneId.of("Asia/Kuala_Lumpur")
    private val today: LocalDate = LocalDate.of(2026, 12, 5)

    /** 10:00 in Kuala Lumpur, [daysAgo] days before today. */
    private fun at(daysAgo: Long): Instant = today.minusDays(daysAgo).atTime(10, 0).atZone(zone).toInstant()

    private fun exercises(vararg playedToday: String): List<ExerciseLine> {
        val items = listOf("pnf_d1", "pnf_d2", "supine_lift").mapIndexed { i, key -> PlanItemRow(id = "i$i", exerciseKey = key, exerciseLevel = 2, assistanceMode = "active", prescribedReps = 8) }
        val plan = assertNotNull(PlanRow(id = "plan", patientId = "p1", version = 1, status = "approved", createdAt = at(3).toString(), items = items).toPlan())
        val games =
            playedToday.map { key ->
                GameSessionRow(clientId = "g-$key", patientId = "p1", planItemId = "item", gameName = key, exerciseKey = key, assistanceMode = "active", gameScore = 80.0, recordedAt = at(0).toString())
            }
        return exerciseLines(plan, games, today, zone)
    }

    private fun assessment(
        movement: Movement,
        time: Instant,
        provisional: Int,
        confirmed: Int? = null,
        modifier: String? = null,
        side: Side = Side.RIGHT,
    ) = MmtAssessmentRow(
        clientId = "a-${movement.key}-$time-$provisional-$confirmed-$modifier-${side.key}",
        patientId = "p1",
        side = side.key,
        movement = movement.key,
        assessedAt = time.toString(),
        provisionalGrade = provisional,
        status = if (confirmed != null) MmtAssessmentRow.STATUS_CONFIRMED else MmtAssessmentRow.STATUS_PROVISIONAL,
        clinicalGrade = confirmed,
        clinicalModifier = modifier,
    )

    @Test
    fun theDayIsTheMmtTestThenEachExerciseFollowedByAMassage() {
        val flow = todayFlow(mmtTestDone = true, exercises("pnf_d1"), massagesDone = setOf(1))
        assertEquals(
            listOf(FlowStepKind.MMT_TEST, FlowStepKind.EXERCISE, FlowStepKind.MASSAGE, FlowStepKind.EXERCISE, FlowStepKind.MASSAGE, FlowStepKind.EXERCISE, FlowStepKind.MASSAGE),
            flow.steps.map { it.kind },
        )
        assertEquals((1..7).toList(), flow.steps.map { it.number })
        assertEquals("1st exercise of the day · 8 reps", flow.steps[1].detail)
        assertEquals("3rd exercise of the day · 8 reps", flow.steps[5].detail)
        assertEquals(listOf(1, 2, 3), flow.steps.mapNotNull { it.massage }, "a massage after each exercise")
        assertEquals(3 to 7, flow.done to flow.total, "the test, PNF D1 and the massage after it")
        val next = assertNotNull(flow.next)
        assertEquals("pnf_d2", next.exercise?.item?.exerciseKey)
        assertEquals(listOf(StepState.DONE, StepState.DONE, StepState.DONE, StepState.NEXT, StepState.TO_DO), flow.steps.take(5).map(flow::state))
        assertFalse(flow.complete)

        val all = todayFlow(mmtTestDone = true, exercises("pnf_d1", "pnf_d2", "supine_lift"), massagesDone = setOf(1, 2, 3))
        assertTrue(all.complete, "every step done: the trophy")
        assertNull(all.next)
    }

    @Test
    fun aStepDoneOutOfOrderCountsAndTheNextIsTheFirstLeft() {
        val flow = todayFlow(mmtTestDone = false, exercises("pnf_d2"), massagesDone = setOf(2))
        assertEquals(FlowStepKind.MMT_TEST, flow.next?.kind, "the day still starts with the MMT test")
        assertEquals(2, flow.done)
        assertEquals(StepState.DONE, flow.state(flow.steps[3]))
    }

    @Test
    fun withoutAPlayablePlanTheDayIsTheMmtTestAlone() {
        val flow = todayFlow(mmtTestDone = false, exercises = null, massagesDone = setOf(1))
        assertEquals(listOf(FlowStepKind.MMT_TEST), flow.steps.map { it.kind })
        assertEquals(0, flow.done)
        assertTrue(todayFlow(true, null, emptySet()).complete)
    }

    @Test
    fun ordinalsFollowEnglish() {
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "101st", "111th"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 101, 111).map(::ordinal),
        )
    }

    @Test
    fun aTestDayShowsTheConfirmedGradeElseTheBestEstimate() {
        val rows =
            listOf(
                assessment(Movement.SHOULDER_ABDUCTION, at(14), 2),
                assessment(Movement.SHOULDER_ABDUCTION, at(14).plusSeconds(600), 3),
                assessment(Movement.SHOULDER_ABDUCTION, at(7), 3),
                assessment(Movement.SHOULDER_ABDUCTION, at(7).plusSeconds(600), 2, confirmed = 2, modifier = "plus"),
                assessment(Movement.SHOULDER_ABDUCTION, at(7).plusSeconds(900), 2, confirmed = 2),
                // 01:00 on 5 December in Kuala Lumpur, still 4 December in UTC.
                assessment(Movement.SHOULDER_ABDUCTION, Instant.parse("2026-12-04T17:00:00Z"), 1),
                assessment(Movement.SHOULDER_ABDUCTION, at(3), 5, side = Side.LEFT),
                assessment(Movement.ELBOW_FLEXION, at(3), 4),
            )
        val tests = testResults(rows, Movement.SHOULDER_ABDUCTION, Side.RIGHT, zone)
        assertEquals(
            listOf(
                TestResult(today.minusDays(14), 3, "3", confirmed = false),
                TestResult(today.minusDays(7), 2, "2+", confirmed = true),
                TestResult(today, 1, "1", confirmed = false),
            ),
            tests,
            "one result per local day: the confirmed grade beats a higher estimate, else the best estimate",
        )
        assertEquals(4, testResults(rows, Movement.SHOULDER_ABDUCTION, null, zone).size, "any side when the affected side is unknown")
    }

    @Test
    fun theScoreIsTheNewestTestAndItsChangeSinceTheTestBefore() {
        assertNull(mmtScore(emptyList()))
        val first = TestResult(today.minusDays(7), 2, "2", confirmed = true)
        assertNull(mmtScore(listOf(first))?.change, "the first test has nothing to compare with")
        val score = assertNotNull(mmtScore(listOf(first, TestResult(today, 3, "3", confirmed = false))))
        assertEquals(today, score.latest.day)
        assertEquals(1, score.change)
        assertEquals("+1 vs last test", changeText(1))
        assertEquals("Same as last test", changeText(0))
        assertEquals("−2 vs last test", changeText(-2))
    }

    @Test
    fun theMmtTestIsDoneTodayWithATestOfEitherMovementOnTheArm() {
        assertTrue(mmtTestDoneToday(listOf(assessment(Movement.ELBOW_FLEXION, at(0), 3)), Side.RIGHT, today, zone))
        assertFalse(mmtTestDoneToday(listOf(assessment(Movement.SHOULDER_ABDUCTION, at(1), 3)), Side.RIGHT, today, zone), "yesterday's test")
        assertFalse(mmtTestDoneToday(listOf(assessment(Movement.SHOULDER_ABDUCTION, at(0), 3, side = Side.LEFT)), Side.RIGHT, today, zone), "the other arm")
        assertFalse(mmtTestDoneToday(emptyList(), null, today, zone))
    }
}
