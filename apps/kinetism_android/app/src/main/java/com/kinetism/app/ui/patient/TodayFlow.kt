package com.kinetism.app.ui.patient

import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import java.time.LocalDate
import java.time.ZoneId

/*
 * Today's exercise flow (DESIGN.md): the patient's day as the desktop's "START YOUR DAY" runs
 * it, the MMT test first, then each exercise of the approved plan followed by a massage of the
 * arm, and the day's trophy once every step is done.
 */

enum class FlowStepKind { MMT_TEST, EXERCISE, MASSAGE }

/** Where a step stands: done, the one to do next, or still to do. */
enum class StepState { DONE, NEXT, TO_DO }

/** One step of the day, in order. */
data class FlowStep(
    /** Position in the day, from 1. */
    val number: Int,
    val kind: FlowStepKind,
    val title: String,
    val detail: String,
    val done: Boolean,
    /** The plan's exercise ([FlowStepKind.EXERCISE]). */
    val exercise: ExerciseLine? = null,
    /** Which massage of the day, from 1 ([FlowStepKind.MASSAGE]). */
    val massage: Int? = null,
)

data class TodayFlow(
    val steps: List<FlowStep>,
) {
    val done: Int get() = steps.count { it.done }
    val total: Int get() = steps.size

    /** The first step not done yet. The flow is in order, but any step can be opened. */
    val next: FlowStep? get() = steps.firstOrNull { !it.done }

    /** Every step is done: the day's trophy. */
    val complete: Boolean get() = steps.isNotEmpty() && next == null

    fun state(step: FlowStep): StepState = when {
        step.done -> StepState.DONE
        step == next -> StepState.NEXT
        else -> StepState.TO_DO
    }
}

/**
 * The day: the MMT test, then each exercise of the approved plan ([exercises]; null without a
 * playable plan), each followed by a massage. [massagesDone] holds the massages ticked today.
 */
fun todayFlow(
    mmtTestDone: Boolean,
    exercises: List<ExerciseLine>?,
    massagesDone: Set<Int>,
): TodayFlow {
    val steps = mutableListOf(FlowStep(1, FlowStepKind.MMT_TEST, "MMT test", "Shoulder and elbow strength check", mmtTestDone))
    exercises.orEmpty().forEachIndexed { i, line ->
        val n = i + 1
        val reps = line.item.reps?.let { " · $it reps" }.orEmpty()
        steps += FlowStep(steps.size + 1, FlowStepKind.EXERCISE, line.title, "${ordinal(n)} exercise of the day$reps", line.doneToday, exercise = line)
        steps += FlowStep(steps.size + 1, FlowStepKind.MASSAGE, "Massage the arm", "With your caregiver", n in massagesDone, massage = n)
    }
    return TodayFlow(steps)
}

/** 1st, 2nd, 3rd, 4th … 11th, 12th, 13th … 21st. */
fun ordinal(n: Int): String {
    val suffix =
        if (n % 100 in 11..13) {
            "th"
        } else {
            when (n % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
    return "$n$suffix"
}

// ---- MMT tests and the score

/** One day's MMT test of a movement: the physiotherapist's grade once confirmed, else the app's best estimate that day. */
data class TestResult(
    val day: LocalDate,
    val grade: Int,
    /** "3", or a confirmed grade with its modifier ("3-"). */
    val label: String,
    val confirmed: Boolean,
)

/** The MMT tests of [movement] on [side] (any side when null), one per day, oldest first. */
fun testResults(
    assessments: List<MmtAssessmentRow>,
    movement: Movement,
    side: Side?,
    zone: ZoneId,
): List<TestResult> = assessments
    .filter { it.movement == movement.key && (side == null || it.side == side.key) }
    .mapNotNull { row -> Timestamps.parse(row.assessedAt)?.atZone(zone)?.toLocalDate()?.let { it to row } }
    .groupBy({ it.first }, { it.second })
    .mapNotNull { (day, rows) -> dayResult(day, rows) }
    .sortedBy { it.day }

private fun dayResult(
    day: LocalDate,
    rows: List<MmtAssessmentRow>,
): TestResult? {
    val confirmed =
        rows
            .filter { it.isConfirmed }
            .mapNotNull { row -> row.clinicalGrade?.let { row to rank(it, row.clinicalModifier?.let(GradeModifier::fromKey)) } }
            .maxByOrNull { it.second }
            ?.first
    val grade = confirmed?.clinicalGrade
    if (confirmed != null && grade != null) return TestResult(day, grade, confirmedGradeLabel(confirmed), confirmed = true)
    val estimate = rows.filter { !it.isConfirmed }.mapNotNull { it.provisionalGrade }.maxOrNull() ?: return null
    return TestResult(day, estimate, estimate.toString(), confirmed = false)
}

/** Today's MMT score: the newest test and how many grades it moved since the test before. */
data class MmtScore(
    val latest: TestResult,
    /** Whole grades since the previous test; null for the first test. */
    val change: Int?,
)

fun mmtScore(results: List<TestResult>): MmtScore? {
    val latest = results.lastOrNull() ?: return null
    return MmtScore(latest, results.getOrNull(results.size - 2)?.let { latest.grade - it.grade })
}

/** The score's chip: "+1 vs last test", "Same as last test" or "−1 vs last test". */
fun changeText(change: Int): String = when {
    change > 0 -> "+$change vs last test"
    change < 0 -> "−${-change} vs last test"
    else -> "Same as last test"
}

/** An MMT test of either movement was recorded today: the flow's first step is done. */
fun mmtTestDoneToday(
    assessments: List<MmtAssessmentRow>,
    side: Side?,
    today: LocalDate,
    zone: ZoneId,
): Boolean = Movement.entries.any { testResults(assessments, it, side, zone).lastOrNull()?.day == today }
