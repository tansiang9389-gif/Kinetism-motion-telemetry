package com.kinetism.app.ui.progress

import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.Guideline
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.allowsModifier
import com.kinetism.domain.clinical.formatGrade
import com.kinetism.domain.clinical.guideline
import com.kinetism.domain.clinical.mmtTitle
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.model.UNLOCK_SCORE_PERCENT
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.SortedMap
import java.util.TreeMap

/*
 * Progress on muscle (desktop `ui/progress.rs`) as pure functions over the cached rows.
 *
 * Only clinician-confirmed grades drive the levels, the body map, the daily grid and the
 * guidance. Automatic estimates are provisional and always kept apart. Game sessions
 * count for the muscles their game trains (GameLevel.muscles); they are never a grade.
 */

/** Days in the physiotherapist's daily MMT grid (desktop `GRID_DAYS`). */
const val GRID_DAYS: Int = 14

/** Days covered by the trend charts (desktop `TREND_DAYS`). */
const val TREND_DAYS: Int = 30

private const val MINUTES_PER_DAY = 1440.0

/** The affected arm from the patient record; right when it is not set (the desktop default). */
fun affectedSide(patient: PatientRow): Side = patient.affectedSide?.let(Side::fromKey) ?: Side.DEFAULT

/** A grade with its optional + or -, ordered like the MMT scale: 2- < 2 < 2+ < 3-. */
data class GradeValue(
    val grade: Int,
    val modifier: GradeModifier? = null,
) : Comparable<GradeValue> {
    /** The modifier the protocol allows for this grade (2 to 4 only). */
    private val allowed: GradeModifier? get() = modifier?.takeIf { allowsModifier(grade) }

    /** "3+", "2-" or "4" (domain `formatGrade`). */
    val label: String get() = formatGrade(grade, modifier)

    val title: String get() = mmtTitle(grade)

    /** For screen readers: "3 minus" rather than "3-". */
    val spoken: String
        get() =
            when (allowed) {
                GradeModifier.PLUS -> "$grade plus"
                GradeModifier.MINUS -> "$grade minus"
                null -> "$grade"
            }

    /** Height on a grade chart: a modifier sits a third of a grade above or below. */
    val chartValue: Double
        get() =
            grade +
                when (allowed) {
                    GradeModifier.PLUS -> 1.0 / 3.0
                    GradeModifier.MINUS -> -1.0 / 3.0
                    null -> 0.0
                }

    private val rank: Int
        get() =
            grade * 3 +
                when (allowed) {
                    GradeModifier.PLUS -> 1
                    GradeModifier.MINUS -> -1
                    null -> 0
                }

    override fun compareTo(other: GradeValue): Int = rank.compareTo(other.rank)

    companion object {
        /** From the database columns; a modifier the grade cannot carry is dropped. */
        fun of(
            grade: Int,
            modifierKey: String?,
        ): GradeValue = GradeValue(grade, modifierKey?.let(GradeModifier::fromKey)?.takeIf { allowsModifier(grade) })
    }
}

data class DatedGrade(
    val value: GradeValue,
    val at: Instant,
    val day: LocalDate,
)

/** One assessment as shown: the confirmed grade and the automatic estimate never share a field. */
data class AssessedGrade(
    val movement: Movement,
    val side: Side?,
    val at: Instant,
    /** Local date of the test. */
    val day: LocalDate,
    /** The status is `confirmed`: a physiotherapist has reviewed this assessment. */
    val reviewed: Boolean,
    /** The physiotherapist's grade; null while the assessment is provisional. */
    val confirmed: GradeValue?,
    /** The automatic estimate (provisional, not a clinical grade). */
    val estimate: Int?,
)

/** Dated assessments of known movements, oldest first. Undated rows are skipped (desktop). */
fun parseAssessments(
    rows: List<MmtAssessmentRow>,
    zone: ZoneId,
): List<AssessedGrade> = rows
    .mapNotNull { row ->
        val movement = Movement.fromKey(row.movement) ?: return@mapNotNull null
        val at = Timestamps.parse(row.assessedAt) ?: return@mapNotNull null
        AssessedGrade(
            movement = movement,
            side = Side.fromKey(row.side),
            at = at,
            day = at.atZone(zone).toLocalDate(),
            reviewed = row.isConfirmed,
            confirmed = if (row.isConfirmed) row.clinicalGrade?.let { GradeValue.of(it, row.clinicalModifier) } else null,
            estimate = row.provisionalGrade,
        )
    }.sortedBy { it.at }

/** A dated measurement attempt. */
data class MeasuredAngle(
    val movement: Movement,
    val side: Side?,
    val at: Instant,
    val day: LocalDate,
    /** Peak angle of the attempt, or its range when no peak was stored. */
    val degrees: Double?,
    /** Computed from the angle and the arm model: an estimate, never a measurement. */
    val torqueEstimateNm: Double?,
    val simulator: Boolean,
)

/** Dated measurements of known movements, oldest first. */
fun parseMeasurements(
    rows: List<MeasurementRow>,
    zone: ZoneId,
): List<MeasuredAngle> = rows
    .mapNotNull { row ->
        val movement = Movement.fromKey(row.movement) ?: return@mapNotNull null
        val at = Timestamps.parse(row.recordedAt) ?: return@mapNotNull null
        MeasuredAngle(
            movement = movement,
            side = Side.fromKey(row.side),
            at = at,
            day = at.atZone(zone).toLocalDate(),
            degrees = (row.peakAngleDeg ?: row.romDeg)?.takeIf { it.isFinite() },
            torqueEstimateNm = row.torqueEstimateNm?.takeIf { it.isFinite() },
            simulator = row.dataSource == MeasurementRow.DATA_SOURCE_SIMULATOR,
        )
    }.sortedBy { it.at }

/** A dated game round. */
data class PlayedGame(
    val at: Instant,
    val day: LocalDate,
    /** The game, from `exercise_key` (domain `GameLevel.fromKey`); null for an unknown key. */
    val level: GameLevel?,
    val name: String,
    val score: Double?,
    val stars: Int?,
    val maxAngleDeg: Double?,
    val simulator: Boolean,
)

/** Dated game rounds, oldest first. Undated rounds are skipped (desktop). */
fun parseGames(
    rows: List<GameSessionRow>,
    zone: ZoneId,
): List<PlayedGame> = rows
    .mapNotNull { row ->
        val at = Timestamps.parse(row.recordedAt) ?: return@mapNotNull null
        val level = GameLevel.fromKey(row.exerciseKey)
        val score = row.gameScore?.takeIf { it.isFinite() }
        PlayedGame(
            at = at,
            day = at.atZone(zone).toLocalDate(),
            level = level,
            name = row.gameName.ifBlank { level?.title ?: row.exerciseKey },
            score = score,
            stars = (row.results["stars"] as? JsonPrimitive)?.intOrNull ?: score?.let(::starsFor),
            maxAngleDeg = row.maxAngleDeg?.takeIf { it.isFinite() },
            simulator = row.dataSource == MeasurementRow.DATA_SOURCE_SIMULATOR,
        )
    }.sortedBy { it.at }

/** Stars for a score, as the games award them (desktop `stars_for`: 60, 80 and 90 %). */
fun starsFor(score: Double): Int = when {
    score >= 90.0 -> 3
    score >= UNLOCK_SCORE_PERCENT -> 2
    score >= 60.0 -> 1
    else -> 0
}

/** Best confirmed grade per local day (desktop `daily_grades`, confirmed grades only). */
fun dailyBestConfirmed(assessed: List<AssessedGrade>): SortedMap<LocalDate, GradeValue> = dailyBest(assessed.mapNotNull { a -> a.confirmed?.let { DatedGrade(it, a.at, a.day) } })

/** Best grade per day of [grades]. */
fun dailyBest(grades: List<DatedGrade>): SortedMap<LocalDate, GradeValue> {
    val out = TreeMap<LocalDate, GradeValue>()
    for (g in grades) out.merge(g.day, g.value) { a, b -> maxOf(a, b) }
    return out
}

/** Game sessions per local day that train [muscle] (desktop `game_days`); unknown games count for none. */
fun gameDays(
    games: List<PlayedGame>,
    muscle: Muscle,
): SortedMap<LocalDate, Int> {
    val out = TreeMap<LocalDate, Int>()
    for (g in games) {
        if (g.level?.muscles?.contains(muscle) != true) continue
        out.merge(g.day, 1) { a, b -> a + b }
    }
    return out
}

/**
 * Consecutive local days with at least one game, ending today or, before today's first
 * game, yesterday (desktop `streak_days`).
 */
fun streakDays(
    days: Set<LocalDate>,
    today: LocalDate,
): Int {
    var day =
        when {
            today in days -> today
            today == LocalDate.MIN -> return 0
            else -> today.minusDays(1)
        }
    var streak = 0
    while (day in days) {
        streak++
        if (day == LocalDate.MIN) break
        day = day.minusDays(1)
    }
    return streak
}

enum class Trend { UP, DOWN, SAME, FIRST }

/** The latest confirmed grade against the best one of the previous measurement day. */
data class GradeChange(
    val trend: Trend,
    val from: GradeValue?,
) {
    val text: String
        get() =
            when (trend) {
                Trend.UP -> "▲ up from ${from?.label.orEmpty()}"
                Trend.DOWN -> "▼ down from ${from?.label.orEmpty()}"
                Trend.SAME -> "= same as last time"
                Trend.FIRST -> "first confirmed grade"
            }

    val spoken: String
        get() =
            when (trend) {
                Trend.UP -> "up from ${from?.spoken.orEmpty()}"
                Trend.DOWN -> "down from ${from?.spoken.orEmpty()}"
                Trend.SAME -> "same as last time"
                Trend.FIRST -> "first confirmed grade"
            }
}

/** Desktop: the latest grade against the best grade of the last earlier day with a grade. */
fun gradeChange(
    latest: DatedGrade,
    daily: SortedMap<LocalDate, GradeValue>,
): GradeChange {
    val earlier = daily.headMap(latest.day)
    val previous = if (earlier.isEmpty()) null else earlier[earlier.lastKey()]
    return when {
        previous == null -> GradeChange(Trend.FIRST, null)
        latest.value > previous -> GradeChange(Trend.UP, previous)
        latest.value < previous -> GradeChange(Trend.DOWN, previous)
        else -> GradeChange(Trend.SAME, previous)
    }
}

data class MuscleProgress(
    val muscle: Muscle,
    /** The measured movement that grades this muscle; null when only games train it. */
    val movement: Movement?,
    val latestConfirmed: DatedGrade?,
    /** Change of [latestConfirmed] since the previous measurement day; null without a grade. */
    val change: GradeChange?,
    /** The newest automatic estimate not yet reviewed, when newer than [latestConfirmed]. */
    val pendingEstimate: DatedGrade?,
    /** Day of the latest test of the movement, confirmed or not. */
    val lastMeasured: LocalDate?,
    val dailyBest: SortedMap<LocalDate, GradeValue>,
    /** Best unreviewed automatic estimate per day (a separate, provisional series). */
    val dailyEstimates: SortedMap<LocalDate, GradeValue>,
    val gameSessionsByDay: SortedMap<LocalDate, Int>,
) {
    val gameOnly: Boolean get() = movement == null

    fun gameSessionsSince(day: LocalDate): Int = gameSessionsByDay.tailMap(day).values.sum()
}

data class RomPoint(
    val movement: Movement,
    val at: Instant,
    val day: LocalDate,
    val degrees: Double,
    val simulator: Boolean,
)

data class ProgressModel(
    val side: Side,
    val now: Instant,
    val today: LocalDate,
    /** Every muscle of the body map, in the desktop order. */
    val muscles: List<MuscleProgress>,
    /** Peak angles of the affected arm, oldest first. */
    val rom: List<RomPoint>,
    /** Game rounds, oldest first. */
    val games: List<PlayedGame>,
    val streakDays: Int,
) {
    val lastGame: PlayedGame? get() = games.lastOrNull()

    val isEmpty: Boolean get() = muscles.all { it.lastMeasured == null } && rom.isEmpty() && games.isEmpty()

    /** The grid columns: the last [GRID_DAYS] local days, today last. */
    val gridDays: List<LocalDate> get() = (GRID_DAYS - 1 downTo 0).map { today.minusDays(it.toLong()) }

    /** First day of the trend charts and the "last 30 days" counts. */
    val trendStart: LocalDate get() = today.minusDays(TREND_DAYS.toLong())

    fun muscle(muscle: Muscle): MuscleProgress = muscles.first { it.muscle == muscle }

    /** Latest confirmed grade per muscle for the body map; never an automatic estimate. */
    val bodyMapGrades: Map<Muscle, Int?> get() = muscles.associate { it.muscle to it.latestConfirmed?.value?.grade }

    /** The graded muscle with the lowest confirmed grade: its next goal is the patient's (desktop). */
    val focus: MuscleProgress?
        get() =
            muscles
                .filter { !it.gameOnly }
                .mapNotNull { m -> m.latestConfirmed?.let { m to it.value } }
                .minByOrNull { it.second }
                ?.first

    /** Unreviewed estimates newer than the confirmed grade, one per movement. */
    val pendingEstimates: Map<Movement, DatedGrade>
        get() = muscles.mapNotNull { m -> m.movement?.let { movement -> m.pendingEstimate?.let { movement to it } } }.toMap()

    /** Whole days from today (negative in the past). */
    fun dayOffset(day: LocalDate): Double = ChronoUnit.DAYS.between(today, day).toDouble()

    /** Fractional days from now (negative in the past). */
    fun timeOffset(at: Instant): Double = Duration.between(now, at).toMinutes() / MINUTES_PER_DAY

    fun gridGrades(m: MuscleProgress): List<Int?> = gridDays.map { m.dailyBest[it]?.grade }

    fun gridGames(m: MuscleProgress): List<Int> = gridDays.map { m.gameSessionsByDay[it] ?: 0 }

    /** The patient's next goal: draft guidance for the [focus] muscle's confirmed grade. */
    val nextGoal: NextGoal?
        get() = focus?.let { m -> m.latestConfirmed?.let { NextGoal(m.muscle, it.value, guideline(it.value.grade)) } }
}

/** Label every recovery guideline carries: the guidance is a draft for physiotherapist review. */
const val DRAFT_LABEL: String = "DRAFT · physiotherapist to review"

/** Draft guidance (domain `guideline`) for a muscle's confirmed grade. */
data class NextGoal(
    val muscle: Muscle,
    val grade: GradeValue,
    val guideline: Guideline,
)

/**
 * Grade whose guideline the physiotherapist sees: the one picked, else the muscle's
 * confirmed grade, else 0 (desktop shows grade-0 guidance for an unmeasured muscle).
 */
fun guidelineGrade(
    mp: MuscleProgress,
    picked: Int?,
): Int = picked ?: mp.latestConfirmed?.value?.grade ?: 0

/**
 * Builds the progress view of [patient]'s affected arm. Assessments and measurements of
 * the other arm are left out (desktop); rows without a date are skipped.
 */
fun buildProgress(
    patient: PatientRow,
    assessments: List<MmtAssessmentRow>,
    measurements: List<MeasurementRow>,
    games: List<GameSessionRow>,
    now: Instant,
    zone: ZoneId,
): ProgressModel {
    val side = affectedSide(patient)
    val today = now.atZone(zone).toLocalDate()
    val assessed = parseAssessments(assessments.filter { it.patientId == patient.id }, zone).filter { it.side == null || it.side == side }
    val played = parseGames(games.filter { it.patientId == patient.id }, zone)
    val rom =
        parseMeasurements(measurements.filter { it.patientId == patient.id }, zone)
            .filter { it.side == null || it.side == side }
            .mapNotNull { m -> m.degrees?.let { RomPoint(m.movement, m.at, m.day, it, m.simulator) } }
    val byMovement = assessed.groupBy { it.movement }
    val muscles =
        Muscle.entries.map { muscle ->
            val movement = muscle.gradedBy()
            muscleProgress(muscle, movement, movement?.let { byMovement[it] }.orEmpty(), played)
        }
    return ProgressModel(side, now, today, muscles, rom, played, streakDays(played.map { it.day }.toSet(), today))
}

internal fun muscleProgress(
    muscle: Muscle,
    movement: Movement?,
    assessed: List<AssessedGrade>,
    games: List<PlayedGame>,
): MuscleProgress {
    val confirmed = assessed.mapNotNull { a -> a.confirmed?.let { DatedGrade(it, a.at, a.day) } }
    val latest = confirmed.lastOrNull()
    val daily = dailyBest(confirmed)
    val unreviewed = assessed.filter { !it.reviewed }.mapNotNull { a -> a.estimate?.let { DatedGrade(GradeValue(it), a.at, a.day) } }
    return MuscleProgress(
        muscle = muscle,
        movement = movement,
        latestConfirmed = latest,
        change = latest?.let { gradeChange(it, daily) },
        pendingEstimate = unreviewed.lastOrNull()?.takeIf { latest == null || it.at.isAfter(latest.at) },
        lastMeasured = assessed.lastOrNull()?.day,
        dailyBest = daily,
        dailyEstimates = dailyBest(unreviewed),
        gameSessionsByDay = gameDays(games, muscle),
    )
}

/** How far back the patient's range tiles look (Week · Month · All). */
enum class RangePeriod(
    val label: String,
    /** Days back, today included; null for everything. */
    val days: Long?,
    /** Completes "No measurement …" and the chart's description. */
    val phrase: String,
) {
    WEEK("Week", 7, "this week"),
    MONTH("Month", 30, "this month"),
    ALL("All", null, "so far"),
}

/** One movement's range for the patient: each day's best in a period, against the first day ever. */
data class RangeSummary(
    val movement: Movement,
    /** The best angle of each day with a measurement in the period, oldest first, 0–180°. */
    val daily: List<Double>,
    /** The best angle of the first day ever measured: where the patient started. */
    val start: Double,
    /** Days with a measurement of the movement, ever. */
    val measuredDays: Int,
    /** Simulator recordings among the period's measurements. */
    val simulated: Int,
) {
    val best: Double? get() = daily.maxOrNull()

    /** The period's best against where the patient started; null without a measurement in the period. */
    val sinceStart: Double? get() = best?.let { it - start }
}

/** The range tile of [movement] over [period]; null when the movement was never measured. */
fun rangeSummary(
    model: ProgressModel,
    movement: Movement,
    period: RangePeriod,
): RangeSummary? {
    val byDay = model.rom.filter { it.movement == movement }.groupBy { it.day }.toSortedMap()
    if (byDay.isEmpty()) return null
    val inPeriod = period.days?.let { byDay.tailMap(model.today.minusDays(it - 1)) } ?: byDay
    return RangeSummary(
        movement = movement,
        daily = inPeriod.values.map(::dayBest),
        start = dayBest(byDay.getValue(byDay.firstKey())),
        measuredDays = byDay.size,
        simulated = inPeriod.values.sumOf { day -> day.count { it.simulator } },
    )
}

private fun dayBest(points: List<RomPoint>): Double = points.maxOf { it.degrees }.coerceIn(0.0, 180.0)
