package com.kinetism.app.ui.progress

import com.kinetism.app.ui.common.ago
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.model.UNLOCK_SCORE_PERCENT
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/* Text shared by the progress screens and the PDF report (English, like the rest of the app). */

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

fun shortDate(day: LocalDate): String = day.format(SHORT_DATE)

fun longDate(day: LocalDate): String = day.format(LONG_DATE)

fun dateTime(
    at: Instant,
    zone: ZoneId,
): String = at.atZone(zone).format(DATE_TIME)

fun percent(value: Double): String = String.format(Locale.ROOT, "%.0f%%", value)

fun degrees(value: Double): String = String.format(Locale.ROOT, "%.0f°", value)

/** A grade as printed on a tile: a true minus sign (3−), not a hyphen. */
fun printedGrade(label: String): String = label.replace('-', '\u2212')

/** The patient's name for a range movement (a tile title). */
fun rangeTitle(movement: Movement): String = when (movement) {
    Movement.SHOULDER_ABDUCTION -> "Shoulder lift"
    Movement.ELBOW_FLEXION -> "Elbow bend"
}

/** "shoulder" in "New shoulder estimate". */
fun movementNoun(movement: Movement): String = when (movement) {
    Movement.SHOULDER_ABDUCTION -> "shoulder"
    Movement.ELBOW_FLEXION -> "elbow"
}

/** The line beside a range tile's number: the period's best against where the patient started. */
fun sinceStartText(
    range: RangeSummary,
    period: RangePeriod,
): String {
    val since = range.sinceStart?.roundToInt() ?: return "No measurement ${period.phrase}"
    return when {
        range.measuredDays == 1 -> "Your first measurement"
        since > 0 -> "$since° since you started"
        since < 0 -> "${-since}° below where you started"
        else -> "Same as when you started"
    }
}

fun rangeDescription(
    range: RangeSummary,
    period: RangePeriod,
    side: Side,
): String {
    val what = "${rangeTitle(range.movement)} of the ${side.label.lowercase(Locale.ROOT)} arm"
    val best = range.best ?: return "$what: no measurement ${period.phrase}."
    val days = if (range.daily.size == 1) "1 day" else "${range.daily.size} days"
    return "$what, ${period.phrase}: best ${degrees(best)} over $days with a measurement, one point per day. You started at ${degrees(range.start)}."
}

/** A muscle row's change line; the row draws the arrow as an icon. */
fun changeWords(change: GradeChange): String = when (change.trend) {
    Trend.UP -> "up from ${printedGrade(change.from?.label.orEmpty())}"
    Trend.DOWN -> "down from ${printedGrade(change.from?.label.orEmpty())}"
    Trend.SAME -> "same as last time"
    Trend.FIRST -> "first confirmed grade"
}

/** Short row labels for the daily grid, whose label column is narrow. */
fun gridLabel(muscle: Muscle): String = when (muscle) {
    Muscle.MIDDLE_DELTOID -> "Mid delt"
    Muscle.SUPRASPINATUS -> "Supra"
    Muscle.ANTERIOR_DELTOID -> "Ant delt"
    Muscle.PECTORALIS_MAJOR -> "Pec maj"
    Muscle.INFRASPINATUS -> "Infra"
    Muscle.BICEPS_BRACHII -> "Biceps"
}

const val GRID_LABEL_KEY: String =
    "Mid/Ant delt: middle/anterior deltoid. Supra: supraspinatus. Infra: infraspinatus. Pec maj: pectoralis major (clavicular)."

/** Day numbers under every other grid column, counted back from today so today is labelled. */
fun gridDayLabels(days: List<LocalDate>): List<String> = days.mapIndexed { i, day -> if ((days.size - 1 - i) % 2 == 0) day.dayOfMonth.toString() else "" }

fun levelDescription(mp: MuscleProgress): String {
    val c = mp.latestConfirmed ?: return "${mp.muscle.label}: no confirmed grade yet."
    val change = mp.change?.let { ", ${it.spoken}" }.orEmpty()
    return "${mp.muscle.label}: grade ${c.value.spoken}, ${c.value.title}$change. Confirmed grade from ${shortDate(c.day)}."
}

fun gridDescription(model: ProgressModel): String {
    val days = model.gridDays.toSet()
    val rows =
        model.muscles.map { mp ->
            val grades = mp.dailyBest.filterKeys { it in days }.entries.joinToString(", ") { (day, v) -> "${v.spoken} on ${shortDate(day)}" }
            val played = mp.gameSessionsByDay.keys.count { it in days }
            val gradeText =
                when {
                    mp.gameOnly -> "no MMT test"
                    grades.isEmpty() -> "no confirmed grade"
                    else -> "grade $grades"
                }
            "${mp.muscle.label}: $gradeText; games on $played of $GRID_DAYS days"
        }
    return "Daily MMT level, best confirmed grade each day, last $GRID_DAYS days. ${rows.joinToString(". ")}."
}

fun romDescription(
    points: Map<Movement, List<RomPoint>>,
    side: Side,
): String {
    val rows =
        points.filterValues { it.isNotEmpty() }.map { (movement, pts) ->
            "${movement.label}: ${pts.size} measurements, from ${degrees(pts.first().degrees)} to ${degrees(pts.last().degrees)}, best ${degrees(pts.maxOf { it.degrees })}"
        }
    return "Movement range of the ${side.label.lowercase(Locale.ROOT)} arm, peak angle per measurement, last $TREND_DAYS days. ${rows.joinToString(". ")}."
}

fun scoreSummary(scores: List<Double>): String = if (scores.isEmpty()) {
    "No scored games."
} else {
    "${scores.size} sessions, average ${percent(scores.average())}, best ${percent(scores.max())}."
}

fun scoreDescription(scores: List<Double>): String = "Game scores, last $TREND_DAYS days: ${scoreSummary(scores)} A score of ${percent(UNLOCK_SCORE_PERCENT)} unlocks the next level."

fun mmtTrendDescription(
    mp: MuscleProgress,
    confirmed: Map<LocalDate, GradeValue>,
    estimates: Map<LocalDate, GradeValue>,
): String {
    val c = confirmed.entries.joinToString(", ") { (day, v) -> "${v.spoken} on ${shortDate(day)}" }.ifEmpty { "none" }
    val e = estimates.entries.joinToString(", ") { (day, v) -> "${v.spoken} on ${shortDate(day)}" }.ifEmpty { "none" }
    return "MMT trend of the ${mp.muscle.label.lowercase(Locale.ROOT)}, last $TREND_DAYS days. Confirmed grades: $c. Provisional estimates: $e."
}

fun lastGameCaption(
    game: PlayedGame,
    now: Instant,
): String {
    val parts =
        listOfNotNull(
            game.name,
            game.stars?.let { if (it == 1) "1 star" else "$it stars" },
            game.maxAngleDeg?.let { "up to ${degrees(it)}" },
            ago(game.at, now),
            if (game.simulator) "simulator" else null,
        )
    return parts.joinToString(" · ")
}
