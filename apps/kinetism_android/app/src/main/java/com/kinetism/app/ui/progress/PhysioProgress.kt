package com.kinetism.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.guideline
import com.kinetism.domain.clinical.mmtTitle
import com.kinetism.ui.body.BodyMap
import com.kinetism.ui.charts.ChartPoint
import com.kinetism.ui.charts.DailyGrid
import com.kinetism.ui.charts.GridRow
import com.kinetism.ui.charts.LineChart
import com.kinetism.ui.charts.Series
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.theme.Kin

/** The physiotherapist's view (desktop physio view): map, daily grid, trends, guideline, summary. */
@Composable
internal fun PhysioProgress(
    model: ProgressModel,
    onReport: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(Muscle.MIDDLE_DELTOID) }
    SectionHeader("${model.side.label} arm affected", eyebrow = "Muscle progress · physiotherapist view")
    if (model.isEmpty) {
        KCard {
            EmptyState(
                "Nothing measured yet",
                "The muscle map, daily MMT grid and trends fill in after the first measurement, clinic grade or game.",
            )
        }
        PrimaryButton("PDF report", onReport)
        return
    }
    val muscle = model.muscle(selected)
    BodyMapCard(model, selected) { selected = it }
    DailyGridCard(model)
    MmtTrendCard(model, muscle)
    RomTrendCard(model)
    GameScoreCard(model, perLevel = true)
    GuidelineCard(muscle)
    MuscleSummaryCard(model)
    PrimaryButton("PDF report", onReport)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun BodyMapCard(
    model: ProgressModel,
    selected: Muscle,
    onSelect: (Muscle) -> Unit,
) {
    KCard {
        SectionHeader("Muscle map", eyebrow = "Latest confirmed grade")
        Spacer(Modifier.height(12.dp))
        BodyMap(model.bodyMapGrades, model.side, selected = selected, onSelect = onSelect)
        Spacer(Modifier.height(12.dp))
        GradeLegend()
        Spacer(Modifier.height(12.dp))
        Text("Tap a muscle on the map, or choose it here:", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in Muscle.entries) {
                FilterChip(selected = m == selected, onClick = { onSelect(m) }, label = { Text(m.label) })
            }
        }
    }
}

@Composable
private fun DailyGridCard(model: ProgressModel) {
    KCard {
        SectionHeader("Daily MMT level", eyebrow = "Best confirmed grade · last $GRID_DAYS days")
        Spacer(Modifier.height(12.dp))
        DailyGrid(
            rows = model.muscles.map { GridRow(gridLabel(it.muscle), model.gridGrades(it), model.gridGames(it)) },
            dayLabels = gridDayLabels(model.gridDays),
            description = gridDescription(model),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Colour: best confirmed grade that day (grey: none). Dot: a game session training the muscle (no MMT test). " +
                "The right-most column is today, ${shortDate(model.today)}.",
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Faint,
        )
        Spacer(Modifier.height(4.dp))
        Text(GRID_LABEL_KEY, style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
    }
}

@Composable
private fun MmtTrendCard(
    model: ProgressModel,
    mp: MuscleProgress,
) {
    val compact = compactCharts()
    KCard {
        SectionHeader("MMT trend · ${mp.muscle.label}", eyebrow = "Daily best · last $TREND_DAYS days")
        Spacer(Modifier.height(10.dp))
        if (mp.gameOnly) {
            Text(
                "Trained in games only: no MMT test is defined for this muscle. " +
                    "${mp.gameSessionsSince(model.trendStart)} game sessions in the last $TREND_DAYS days.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
        } else {
            val confirmed = mp.dailyBest.filterKeys { !it.isBefore(model.trendStart) }
            val estimates = mp.dailyEstimates.filterKeys { !it.isBefore(model.trendStart) }
            if (confirmed.isEmpty() && estimates.isEmpty()) {
                Text("No grades in the last $TREND_DAYS days.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            } else {
                val series =
                    listOfNotNull(
                        confirmed.takeIf { it.isNotEmpty() }?.let { c ->
                            Series(c.map { (day, v) -> ChartPoint(model.dayOffset(day), v.chartValue) }, Kin.Accent, "Confirmed by physio")
                        },
                        estimates.takeIf { it.isNotEmpty() }?.let { e ->
                            Series(e.map { (day, v) -> ChartPoint(model.dayOffset(day), v.chartValue) }, Kin.Faint, "Provisional estimate", strokeWidthDp = 1.2f)
                        },
                    )
                val goal = mp.latestConfirmed?.let { (it.value.grade + 1).coerceAtMost(5).toDouble() }
                LineChart(
                    series = series,
                    yMin = 0.0,
                    yMax = 5.0,
                    description = mmtTrendDescription(mp, confirmed, estimates),
                    xMin = -TREND_DAYS.toDouble(),
                    xMax = 0.0,
                    yTicks = (0..5).map { it.toDouble() },
                    xLabels = trendXLabels(compact),
                    threshold = goal,
                    showLegend = false,
                )
                Spacer(Modifier.height(8.dp))
                ChartLegend(series.map { it.color to it.label } + listOfNotNull(goal?.let { Kin.Warn to "Dashed: next goal, grade ${it.toInt()}" }))
                Text(
                    "Grade 0–5; a + or - sits a third of a grade above or below. From $TREND_DAYS days ago (left) to today (right).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Faint,
                )
            }
            Spacer(Modifier.height(8.dp))
            InfoLine("Latest confirmed", confirmedText(mp))
            InfoLine("Provisional estimate", estimateText(mp), valueColor = if (mp.pendingEstimate != null) Kin.Warn else Kin.Text)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun GuidelineCard(mp: MuscleProgress) {
    var chosen by rememberSaveable(mp.muscle) { mutableStateOf<Int?>(null) }
    val current = mp.latestConfirmed?.value
    val grade = guidelineGrade(mp, chosen)
    val g = guideline(grade)
    KCard(highlight = true) {
        SectionHeader("Recovery guideline", eyebrow = mp.muscle.label)
        Spacer(Modifier.height(8.dp))
        DraftPill()
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                current != null -> "Current confirmed grade: ${current.label} (${current.title})."
                mp.gameOnly -> "No MMT test is defined for this muscle."
                else -> "No confirmed grade yet."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Kin.Muted,
        )
        Text("Guidance for grade:", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in 0..5) {
                FilterChip(selected = option == grade, onClick = { chosen = option }, label = { Text("$option ${mmtTitle(option)}") })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Grade $grade · ${mmtTitle(grade)}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text("Focus: ${g.focus}", style = MaterialTheme.typography.bodyMedium)
        for (activity in g.activities) {
            Row(Modifier.padding(top = 4.dp)) {
                Text("•", style = MaterialTheme.typography.bodyMedium, color = Kin.Accent)
                Spacer(Modifier.width(8.dp))
                Text(activity, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Next goal: ${g.nextGoal}", style = MaterialTheme.typography.bodyMedium, color = Kin.Accent)
    }
}

@Composable
private fun MuscleSummaryCard(model: ProgressModel) {
    KCard {
        SectionHeader("Muscle summary")
        model.muscles.forEachIndexed { i, mp ->
            if (i > 0) HorizontalDivider(color = Kin.Hairline)
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mp.muscle.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    // Decorative: the confirmed grade is read out in the line below.
                    mp.latestConfirmed?.let { GradeBadge(it.value.grade, Modifier.clearAndSetSemantics {}, label = it.value.label, size = 40) }
                }
                InfoLine("Graded by", mp.movement?.label ?: "Games only (no MMT test)")
                InfoLine("Confirmed grade", confirmedText(mp))
                InfoLine("Provisional estimate", estimateText(mp), valueColor = if (mp.pendingEstimate != null) Kin.Warn else Kin.Text)
                InfoLine("Last measured", mp.lastMeasured?.let(::shortDate) ?: "–")
                InfoLine("Change", mp.change?.text ?: "–", valueColor = mp.change?.let { changeColor(it.trend) } ?: Kin.Text)
                InfoLine("Game sessions ($TREND_DAYS d)", mp.gameSessionsSince(model.trendStart).toString())
            }
        }
    }
}

private fun confirmedText(mp: MuscleProgress): String = mp.latestConfirmed?.let { "${it.value.label} ${it.value.title} · ${shortDate(it.day)}" }
    ?: if (mp.gameOnly) "No MMT test" else "None yet"

private fun estimateText(mp: MuscleProgress): String = mp.pendingEstimate?.let { "${it.value.label} · ${shortDate(it.day)} · awaiting confirmation" }
    ?: if (mp.gameOnly) "–" else "None pending"
