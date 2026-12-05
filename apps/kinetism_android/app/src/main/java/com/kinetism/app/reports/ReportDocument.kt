package com.kinetism.app.reports

import androidx.compose.ui.graphics.toArgb
import com.kinetism.app.ui.progress.dateTime
import com.kinetism.app.ui.progress.degrees
import com.kinetism.app.ui.progress.longDate
import com.kinetism.app.ui.progress.percent
import com.kinetism.app.ui.progress.shortDate
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.model.UNLOCK_SCORE_PERCENT
import com.kinetism.ui.theme.Palettes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/* The report as print blocks: every word that reaches the PDF is decided here. */

sealed interface DocBlock {
    data class Title(
        val text: String,
        val subtitle: String?,
    ) : DocBlock

    data class Heading(
        val text: String,
    ) : DocBlock

    data class Paragraph(
        val text: String,
        val small: Boolean = false,
    ) : DocBlock

    /** Boxed text that must not be missed (disclaimer, demo). */
    data class Notice(
        val text: String,
    ) : DocBlock

    data class Facts(
        val rows: List<Pair<String, String>>,
    ) : DocBlock

    data class Table(
        val columns: List<TableColumn>,
        val rows: List<List<TableCell>>,
    ) : DocBlock

    data class LineChart(
        val series: List<ChartLine>,
        val xFrom: Double,
        val xTo: Double,
        val xLabels: List<Pair<Double, String>>,
        val yMax: Double,
        val yTicks: List<Double>,
        val yUnit: String,
    ) : DocBlock

    data class BarChart(
        val bars: List<Bar>,
    ) : DocBlock
}

data class TableColumn(
    val title: String,
    val weight: Float,
    val alignEnd: Boolean = false,
)

/** A table cell; [swatch] draws a small colour square before the text (MMT grade colour). */
data class TableCell(
    val text: String,
    val swatch: Int? = null,
)

data class ChartLine(
    val label: String,
    val color: Int,
    /** x = epoch day (fractional), y = value. */
    val points: List<Pair<Double, Double>>,
)

data class Bar(
    val label: String,
    val value: Int,
)

/** Print colours (ARGB) on white paper; grade colours are the White palette's ink ramp. */
object PrintColors {
    val INK: Int = 0xFF1B2328.toInt()
    val MUTED: Int = 0xFF4F5D65.toInt()
    val RULE: Int = 0xFFD3DADE.toInt()
    val PANEL: Int = 0xFFF2F5F6.toInt()
    val ACCENT: Int = 0xFF0B7D6C.toInt()
    val WARN_BG: Int = 0xFFFFF3D6.toInt()
    val WARN_INK: Int = 0xFF6E4300.toInt()
    val SHOULDER: Int = 0xFF0B7D6C.toInt()
    val ELBOW: Int = 0xFFC8640A.toInt()

    fun grade(grade: Int): Int = Palettes.Light.gradeColor(grade).toArgb()

    fun movement(movement: Movement): Int = when (movement) {
        Movement.SHOULDER_ABDUCTION -> SHOULDER
        Movement.ELBOW_FLEXION -> ELBOW
    }
}

private fun sideLabel(side: Side?): String = side?.label ?: "–"

private fun number(
    value: Double,
    decimals: Int,
): String = String.format(Locale.ROOT, "%.${decimals}f", value)

/** Everything printed, in order. */
fun reportBlocks(report: ProgressReport): List<DocBlock> {
    val blocks = mutableListOf<DocBlock>()
    val zone = report.zone
    blocks += DocBlock.Title("Progress report", if (report.demo) "DEMO · synthetic patient and data" else null)
    blocks +=
        DocBlock.Facts(
            listOf(
                "Patient" to report.patientName,
                "Patient ID" to report.patientCode,
                "Affected side" to report.affectedSide.label,
                "Period" to report.period.label,
                "Generated" to "${dateTime(report.generatedAt, zone)} (${zone.id})",
            ),
        )
    blocks += DocBlock.Notice(report.disclaimer)

    blocks += DocBlock.Heading("Confirmed MMT grades")
    blocks += DocBlock.Paragraph("Grades confirmed by the physiotherapist (latest per movement and side). Automatic estimates are listed separately.", small = true)
    if (report.confirmedGrades.isEmpty()) {
        blocks += DocBlock.Paragraph("No grade has been confirmed by a physiotherapist yet.")
    } else {
        blocks +=
            DocBlock.Table(
                listOf(
                    TableColumn("Movement", 1.25f),
                    TableColumn("Side", 0.55f),
                    TableColumn("Muscles", 1.5f),
                    TableColumn("Grade", 0.95f),
                    TableColumn("Date", 0.85f),
                    TableColumn("In this period", 1.35f),
                ),
                report.confirmedGrades.map { g ->
                    listOf(
                        TableCell(g.movement.label),
                        TableCell(sideLabel(g.side)),
                        TableCell(g.muscles.joinToString(", ") { it.label }),
                        TableCell("${g.latest.value.label} ${g.latest.value.title}", swatch = PrintColors.grade(g.latest.value.grade)),
                        TableCell(longDate(g.latest.day)),
                        TableCell(g.changeText),
                    )
                },
            )
    }
    if (report.gameTrainedMuscles.isNotEmpty()) {
        blocks +=
            DocBlock.Paragraph(
                "Trained in games only, no MMT test: " +
                    report.gameTrainedMuscles.joinToString("; ") { (m, n) -> "${m.label} ($n game sessions in this period)" } + ".",
                small = true,
            )
    }

    blocks += DocBlock.Heading("Provisional estimates (not confirmed)")
    blocks +=
        DocBlock.Paragraph(
            "Automatic estimates from the sensors, newer than the latest confirmed grade. They are not clinical grades and await physiotherapist review.",
            small = true,
        )
    if (report.pendingEstimates.isEmpty()) {
        blocks += DocBlock.Paragraph("No estimates awaiting confirmation in this period.")
    } else {
        blocks +=
            DocBlock.Table(
                listOf(
                    TableColumn("Movement", 1.4f),
                    TableColumn("Side", 0.6f),
                    TableColumn("Latest estimate", 1.3f),
                    TableColumn("Date", 1f),
                    TableColumn("Attempts awaiting review", 1.3f, alignEnd = true),
                ),
                report.pendingEstimates.map { e ->
                    listOf(
                        TableCell(e.movement.label),
                        TableCell(sideLabel(e.side)),
                        TableCell("${e.latest.value.label} ${e.latest.value.title} (provisional)", swatch = PrintColors.grade(e.latest.value.grade)),
                        TableCell(longDate(e.latest.day)),
                        TableCell(e.attempts.toString()),
                    )
                },
            )
    }

    blocks += DocBlock.Heading("Range of motion")
    val from = report.period.from
    if (report.romTrend.isEmpty() || from == null) {
        blocks += DocBlock.Paragraph("No measurements of the ${report.affectedSide.label.lowercase()} arm in this period.")
    } else {
        val x0 = from.toEpochDay().toDouble()
        val x1 = report.period.to.toEpochDay() + 1.0
        blocks +=
            DocBlock.LineChart(
                series =
                report.romTrend.map { (m, pts) ->
                    ChartLine(m.label, PrintColors.movement(m), pts.mapNotNull { p -> p.degrees?.let { epochDay(p.at, zone) to it } })
                },
                xFrom = x0,
                xTo = x1,
                xLabels = dateLabels(from, report.period.to),
                yMax = 180.0,
                yTicks = listOf(0.0, 45.0, 90.0, 135.0, 180.0),
                yUnit = "°",
            )
        blocks +=
            DocBlock.Paragraph(
                "Peak angle per measurement, ${report.affectedSide.label.lowercase()} arm. " +
                    report.romTrend.entries.joinToString("; ") { (m, pts) ->
                        val values = pts.mapNotNull { it.degrees }
                        "${m.label}: ${degrees(values.first())} → ${degrees(values.last())} (best ${degrees(values.max())}, ${values.size} measurements)"
                    } + ".",
                small = true,
            )
    }

    val a = report.adherence
    blocks += DocBlock.Heading("Game adherence")
    blocks +=
        DocBlock.Facts(
            listOf(
                "Sessions" to a.sessions.toString(),
                "Sessions per week" to number(a.sessionsPerWeek, 1),
                "Active days" to "${a.activeDays} of ${a.periodDays}",
                "Average score" to (a.averageScore?.let(::percent) ?: "–"),
                "Best score" to (a.bestScore?.let(::percent) ?: "–"),
                "Current streak" to if (a.currentStreak == 1) "1 day" else "${a.currentStreak} days",
            ),
        )
    if (a.bars.isNotEmpty() && a.sessions > 0) {
        blocks += DocBlock.BarChart(a.bars.map { Bar(it.label, it.sessions) })
        blocks +=
            DocBlock.Paragraph(
                (if (a.weekly) "Game sessions per 7-day block (labelled with its first day)." else "Game sessions per day.") +
                    " A score of ${percent(UNLOCK_SCORE_PERCENT)} unlocks the next game level." +
                    if (a.simulatorSessions > 0) " ${a.simulatorSessions} session(s) used the sensor simulator." else "",
                small = true,
            )
    }
    if (a.games.isNotEmpty()) {
        blocks +=
            DocBlock.Table(
                listOf(TableColumn("Game", 2f), TableColumn("Sessions", 0.8f, true), TableColumn("Average", 0.8f, true), TableColumn("Best", 0.8f, true)),
                a.games.map { g ->
                    listOf(TableCell(g.name), TableCell(g.sessions.toString()), TableCell(g.averageScore?.let(::percent) ?: "–"), TableCell(g.bestScore?.let(::percent) ?: "–"))
                },
            )
    } else {
        blocks += DocBlock.Paragraph("No games played in this period.")
    }

    blocks += DocBlock.Heading("Measurements")
    if (report.measurements.isEmpty()) {
        blocks += DocBlock.Paragraph("No measurements in this period.")
    } else {
        blocks +=
            DocBlock.Table(
                listOf(
                    TableColumn("Date", 1.35f),
                    TableColumn("Movement", 1.35f),
                    TableColumn("Side", 0.6f),
                    TableColumn("Peak angle", 0.8f, true),
                    TableColumn("Torque (est.)", 1f, true),
                    TableColumn("Source", 0.75f),
                ),
                report.measurements.map { m ->
                    listOf(
                        TableCell(dateTime(m.at, zone)),
                        TableCell(m.movement.label),
                        TableCell(sideLabel(m.side)),
                        TableCell(m.degrees?.let(::degrees) ?: "–"),
                        TableCell(m.torqueEstimateNm?.let { "${number(it, 1)} N·m est." } ?: "–"),
                        TableCell(if (m.simulator) "Simulator" else "Sensor"),
                    )
                },
            )
        blocks += DocBlock.Paragraph("Torque is estimated from the angle and the arm measurements; it is not measured.", small = true)
    }

    blocks += DocBlock.Heading("Current exercise plan")
    val plan = report.plan
    if (plan == null) {
        blocks += DocBlock.Paragraph("No approved, unexpired plan at the time of this report.")
    } else {
        blocks +=
            DocBlock.Facts(
                listOf(
                    "Version" to plan.version.toString(),
                    "Approved" to (plan.approvedAt?.let { longDate(it.atZone(zone).toLocalDate()) } ?: "–"),
                    "Valid until" to (plan.validUntil?.let { longDate(it.atZone(zone).toLocalDate()) } ?: "No end date"),
                ),
            )
        if (plan.items.isEmpty()) {
            blocks += DocBlock.Paragraph("The plan has no exercises.")
        } else {
            blocks +=
                DocBlock.Table(
                    listOf(TableColumn("Exercise", 1.9f), TableColumn("Dose", 0.9f), TableColumn("Assistance", 1.5f), TableColumn("Caregiver", 0.8f)),
                    plan.items.map { i -> listOf(TableCell(i.title), TableCell(i.dose), TableCell(i.assistance), TableCell(if (i.caregiverRequired) "Required" else "Not required")) },
                )
        }
    }

    blocks += DocBlock.Heading("About this report")
    blocks += DocBlock.Paragraph(report.disclaimer)
    blocks +=
        DocBlock.Paragraph(
            "Confirmed grades are the physiotherapist's; provisional estimates come from the rule-based grader and are not clinically validated. " +
                "The app never prescribes load or resistance.",
            small = true,
        )
    return blocks
}

/** Local time as a fractional epoch day (the chart's x axis). */
internal fun epochDay(
    at: Instant,
    zone: ZoneId,
): Double {
    val local = at.atZone(zone)
    return local.toLocalDate().toEpochDay() + local.toLocalTime().toSecondOfDay() / 86_400.0
}

/** Start, middle and end of the period as axis labels (x = epoch day). */
internal fun dateLabels(
    from: LocalDate,
    to: LocalDate,
): List<Pair<Double, String>> {
    val start = from.toEpochDay().toDouble()
    val end = to.toEpochDay().toDouble()
    val mid = from.plusDays((end - start).toLong() / 2)
    return listOf(start to shortDate(from), mid.toEpochDay().toDouble() to shortDate(mid), end to shortDate(to)).distinctBy { it.first }
}
