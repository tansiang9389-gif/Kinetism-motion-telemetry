package com.kinetism.app.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.mmtTitle
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.model.UNLOCK_SCORE_PERCENT
import com.kinetism.ui.charts.AngleFan
import com.kinetism.ui.charts.ChartPoint
import com.kinetism.ui.charts.LineChart
import com.kinetism.ui.charts.Series
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlin.math.roundToInt

/* Building blocks shared by the patient and physiotherapist progress views. */

/** Label and value that both wrap, so nothing is cut off at large font sizes. */
@Composable
internal fun InfoLine(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Kin.Text,
) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(0.45f), style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        Spacer(Modifier.width(8.dp))
        Text(value, Modifier.weight(0.55f), style = MaterialTheme.typography.bodyMedium, color = valueColor, textAlign = TextAlign.End)
    }
}

@Composable
internal fun LegendItem(
    color: Color,
    text: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = Kin.Muted)
    }
}

/** Wrapping legend (the chart's own legend is a single row). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChartLegend(items: List<Pair<Color, String>>) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((color, text) in items) LegendItem(color, text)
    }
}

/** At most this many measurements in the angle fan, so its lines stay apart. */
private const val FAN_LINES = 8

/** Body map colours: MMT grades 0-5, no data, and muscles trained only in games. */
@Composable
internal fun GradeLegend() {
    ChartLegend((0..5).map { Kin.gradeColor(it) to "$it ${mmtTitle(it)}" } + listOf(Kin.NoData to "No data", Kin.Accent.copy(alpha = 0.6f) to "Games only"))
}

@Composable
internal fun DraftPill() {
    Pill(DRAFT_LABEL, tone = Tone.WARN)
}

@Composable
@ReadOnlyComposable
internal fun changeColor(trend: Trend): Color = when (trend) {
    Trend.UP -> Kin.Good
    Trend.DOWN -> Kin.Warn
    Trend.SAME, Trend.FIRST -> Kin.Muted
}

@Composable
@ReadOnlyComposable
internal fun movementColor(movement: Movement): Color = when (movement) {
    Movement.SHOULDER_ABDUCTION -> Kin.Accent
    Movement.ELBOW_FLEXION -> Kin.Magnitude
}

/** One line colour per game level, from the palette's series (valid on black and on white). */
@Composable
@ReadOnlyComposable
internal fun levelColor(level: GameLevel?): Color = level?.let { Kin.palette.series[it.index % Kin.palette.series.size] } ?: Kin.Muted

/**
 * At large font sizes the chart's axis labels no longer fit its fixed label margins, so
 * they are left out and the captions under the chart carry the scale instead.
 */
@Composable
internal fun compactCharts(): Boolean = LocalDensity.current.fontScale > 1.3f

internal fun trendXLabels(compact: Boolean): List<Pair<Double, String>> = if (compact) emptyList() else listOf(-TREND_DAYS.toDouble() to "$TREND_DAYS d ago", -TREND_DAYS / 2.0 to "${TREND_DAYS / 2} d ago", 0.0 to "today")

internal fun tickLabel(
    value: Double,
    compact: Boolean,
    unit: String = "",
): String = if (compact && value >= 100.0) "" else "${value.toInt()}${if (compact) "" else unit}"

/** One muscle's confirmed level with its change since the previous measurement day. */
@Composable
internal fun MuscleLevelRow(mp: MuscleProgress) {
    val confirmed = mp.latestConfirmed
    val change = mp.change
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = levelDescription(mp) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradeBadge(confirmed?.value?.grade, label = confirmed?.value?.label, size = 48)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(mp.muscle.label, style = MaterialTheme.typography.titleSmall)
            if (confirmed == null) {
                Text("Not confirmed yet", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            } else {
                Text(confirmed.value.title, style = MaterialTheme.typography.bodyMedium)
                if (change != null) Text(change.text, style = MaterialTheme.typography.bodyMedium, color = changeColor(change.trend))
                Text("Confirmed grade from ${shortDate(confirmed.day)}", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
            }
        }
    }
}

/** Peak angle per measurement of the affected arm (one line per movement). */
@Composable
internal fun RomTrendCard(model: ProgressModel) {
    val compact = compactCharts()
    val recent = model.rom.filter { model.timeOffset(it.at) >= -TREND_DAYS }
    val byMovement = Movement.entries.associateWith { m -> recent.filter { it.movement == m } }.filterValues { it.isNotEmpty() }
    KCard {
        SectionHeader("Movement range", eyebrow = "Last $TREND_DAYS days")
        Spacer(Modifier.height(10.dp))
        if (byMovement.isEmpty()) {
            Text("No measurements in the last $TREND_DAYS days.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        } else {
            val series = byMovement.map { (m, pts) -> Series(pts.map { ChartPoint(model.timeOffset(it.at), it.degrees) }, movementColor(m), m.label) }
            byMovement[Movement.SHOULDER_ABDUCTION]?.let { pts ->
                val fan = pts.map { it.degrees.coerceIn(0.0, 180.0) }.takeLast(FAN_LINES)
                val newest = fan.last().roundToInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Shoulder lift", style = MaterialTheme.typography.titleMedium, color = Kin.Accent)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("$newest", style = KinType.metric, color = Kin.Accent)
                            Text("°", style = KinType.metricSmall, color = Kin.Accent, modifier = Modifier.padding(bottom = 4.dp))
                        }
                        Text("One line per measurement: the first dashed, the newest bold. Higher line, higher arm.", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
                    }
                    AngleFan(
                        "Shoulder lift: ${fan.size} measurements, the newest $newest degrees. 0 degrees is the arm down, 90 is level with the shoulder.",
                        radius = 70.dp,
                        history = fan,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            LineChart(
                series = series,
                yMin = 0.0,
                yMax = 180.0,
                description = romDescription(byMovement, model.side),
                xMin = -TREND_DAYS.toDouble(),
                xMax = 0.0,
                yTicks = listOf(0.0, 90.0, 180.0),
                yTickLabel = { tickLabel(it, compact, "°") },
                xLabels = trendXLabels(compact),
                showLegend = false,
            )
            Spacer(Modifier.height(8.dp))
            ChartLegend(series.map { it.color to it.label })
            Spacer(Modifier.height(6.dp))
            for ((m, pts) in byMovement) {
                Text("${m.label}: ${degrees(pts.first().degrees)} → ${degrees(pts.last().degrees)}", style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                "Highest angle in each measurement of the ${model.side.label.lowercase()} arm, 0–180°, from $TREND_DAYS days ago (left) to today (right).",
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Faint,
            )
            val simulated = recent.count { it.simulator }
            if (simulated > 0) Text("Includes $simulated simulator recording(s).", style = MaterialTheme.typography.bodySmall, color = Kin.Warn)
        }
    }
}

/** Game scores over the last 30 days with the 80% unlock line; one line per game for the physio. */
@Composable
internal fun GameScoreCard(
    model: ProgressModel,
    perLevel: Boolean,
) {
    val compact = compactCharts()
    val recent = model.games.filter { it.score != null && model.timeOffset(it.at) >= -TREND_DAYS }
    val scores = recent.mapNotNull { it.score }
    KCard {
        SectionHeader(if (perLevel) "Game score trend" else "My game scores", eyebrow = "Last $TREND_DAYS days")
        Spacer(Modifier.height(10.dp))
        if (recent.isEmpty()) {
            Text("No games in the last $TREND_DAYS days.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        } else {
            val series =
                if (perLevel) {
                    recent
                        .groupBy { it.level }
                        .entries
                        .sortedBy { it.key?.index ?: Int.MAX_VALUE }
                        .map { (level, games) -> Series(games.mapNotNull { g -> g.score?.let { ChartPoint(model.timeOffset(g.at), it) } }, levelColor(level), level?.short ?: "Other") }
                } else {
                    listOf(Series(recent.mapNotNull { g -> g.score?.let { ChartPoint(model.timeOffset(g.at), it) } }, Kin.Accent, "Game score"))
                }
            LineChart(
                series = series,
                yMin = 0.0,
                yMax = 100.0,
                description = scoreDescription(scores),
                xMin = -TREND_DAYS.toDouble(),
                xMax = 0.0,
                yTicks = listOf(0.0, 50.0, 100.0),
                yTickLabel = { tickLabel(it, compact) },
                xLabels = trendXLabels(compact),
                threshold = UNLOCK_SCORE_PERCENT,
                showLegend = false,
            )
            Spacer(Modifier.height(8.dp))
            ChartLegend((if (perLevel) series.map { it.color to it.label } else emptyList()) + (Kin.Warn to "Dashed: ${percent(UNLOCK_SCORE_PERCENT)} unlock"))
            Spacer(Modifier.height(6.dp))
            Text(scoreSummary(scores), style = MaterialTheme.typography.bodyMedium)
            Text(
                "Score 0–100% per session. The dashed line is the ${percent(UNLOCK_SCORE_PERCENT)} score that unlocks the next level.",
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Faint,
            )
            val simulated = recent.count { it.simulator }
            if (simulated > 0) Text("Includes $simulated simulator session(s).", style = MaterialTheme.typography.bodySmall, color = Kin.Warn)
        }
    }
}
