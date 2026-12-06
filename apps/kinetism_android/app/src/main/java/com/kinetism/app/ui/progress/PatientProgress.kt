package com.kinetism.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.ui.body.BodyMap
import com.kinetism.ui.charts.GradeBar
import com.kinetism.ui.charts.RangeChart
import com.kinetism.ui.charts.RangeReference
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.Reading
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.SegmentedTabs
import com.kinetism.ui.components.StatTile
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlin.math.roundToInt

/** Level with the shoulder: the milestone line on the shoulder's range chart. */
private const val LEVEL_WITH_SHOULDER = 90.0

/**
 * The patient's progress (DESIGN.md): the range of each measured movement over Week · Month · All
 * as a teal line from where they started, the strength of each graded muscle in ink (estimates in
 * pencil), then the streak, the muscle map, the next goal, game scores and the PDF report.
 */
@Composable
internal fun PatientProgress(
    model: ProgressModel,
    onReport: () -> Unit,
) {
    if (model.isEmpty) {
        KCard {
            EmptyState(
                "Nothing measured yet",
                "After your first measurement or game, your range, strength and next goal appear here.",
            )
        }
        return
    }
    // Range checks are weekly or so: a month is the shortest span that shows a line.
    var period by rememberSaveable { mutableStateOf(RangePeriod.MONTH) }
    val ranges = remember(model, period) { Movement.entries.mapNotNull { rangeSummary(model, it, period) } }
    if (ranges.isNotEmpty()) {
        SegmentedTabs(RangePeriod.entries, period, { it.label }, { period = it })
        for (range in ranges) RangeTile(range, period, model.side)
    }
    StrengthTile(model)
    StreakAndLastGame(model)
    KCard {
        SectionHeader("Muscle map", eyebrow = "Coloured by confirmed grade")
        Spacer(Modifier.height(12.dp))
        BodyMap(model.bodyMapGrades, model.side)
        Spacer(Modifier.height(12.dp))
        GradeLegend()
    }
    NextGoalCard(model)
    GameScoreCard(model, perLevel = false)
    PrimaryButton("PDF report", onReport)
}

/** One movement: the period's best, the change since the start, and each day's best as a line. */
@Composable
private fun RangeTile(
    range: RangeSummary,
    period: RangePeriod,
    side: Side,
) {
    val best = range.best?.roundToInt()
    val milestone = range.movement == Movement.SHOULDER_ABDUCTION && range.start < LEVEL_WITH_SHOULDER
    val references =
        listOfNotNull(
            RangeReference(range.start, "Start ${range.start.roundToInt()}°"),
            if (milestone) RangeReference(LEVEL_WITH_SHOULDER, "90°") else null,
        )
    KCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TileHeader(rangeTitle(range.movement), KinIcons.Angle, Kin.Accent)
            Row {
                Reading(best?.toString() ?: "–", if (best != null) "°" else null, KinType.tile, if (best != null) Kin.Accent else Kin.Muted, Modifier.alignByBaseline())
                Spacer(Modifier.width(10.dp))
                ChangeLine(sinceStartIcon(range), sinceStartText(range, period), Modifier.alignByBaseline().weight(1f, fill = false))
            }
            if (range.daily.isNotEmpty()) {
                RangeChart(range.daily, rangeDescription(range, period, side), references = references)
                Text(
                    if (milestone) {
                        "Dashed lines: where you started, and 90°, level with your shoulder. Each dot is a day's best."
                    } else {
                        "Dashed line: where you started. Each dot is a day's best."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Faint,
                )
            }
            if (range.simulated > 0) Text("Includes ${range.simulated} simulator recording(s).", style = MaterialTheme.typography.bodySmall, color = Kin.Warn)
        }
    }
}

private fun sinceStartIcon(range: RangeSummary): ImageVector? {
    val since = range.sinceStart?.roundToInt() ?: return null
    return when {
        range.measuredDays == 1 -> null
        since > 0 -> KinIcons.Up
        since < 0 -> KinIcons.Down
        else -> KinIcons.Same
    }
}

/** A muted change line with its arrow drawn as an icon ("↑ 34° since you started", "↑ +1 vs last test"). */
@Composable
internal fun ChangeLine(
    icon: ImageVector?,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 15.sp), color = Kin.Muted)
    }
}

/** One row of the Strength tile: a graded muscle, or an estimate waiting for the physiotherapist. */
private data class StrengthLine(
    val name: String,
    val detail: String,
    val icon: ImageVector?,
    val grade: Int?,
    val label: String?,
    val provisional: Boolean,
    val description: String,
)

private fun strengthLines(model: ProgressModel): List<StrengthLine> {
    val estimates =
        model.pendingEstimates.map { (movement, estimate) ->
            val noun = movementNoun(movement)
            StrengthLine(
                name = "New $noun estimate",
                detail = "Provisional · your physio checks it",
                icon = null,
                grade = estimate.value.grade,
                label = printedGrade(estimate.value.label),
                provisional = true,
                description = "New $noun estimate: grade ${estimate.value.spoken}, provisional, from ${shortDate(estimate.day)}. Your physiotherapist checks it before it counts.",
            )
        }
    val muscles =
        model.muscles.filter { !it.gameOnly }.map { mp ->
            val confirmed = mp.latestConfirmed
            val change = mp.change
            StrengthLine(
                name = mp.muscle.label,
                detail = if (confirmed == null) "Not confirmed yet" else change?.let(::changeWords).orEmpty(),
                icon =
                if (confirmed == null) {
                    null
                } else {
                    when (change?.trend) {
                        Trend.UP -> KinIcons.Up
                        Trend.DOWN -> KinIcons.Down
                        Trend.SAME -> KinIcons.Same
                        Trend.FIRST, null -> null
                    }
                },
                grade = confirmed?.value?.grade,
                label = confirmed?.value?.label?.let(::printedGrade),
                provisional = false,
                description = levelDescription(mp),
            )
        }
    return estimates + muscles
}

/** Confirmed grades in ink with their change; the app's estimates first, in pencil, until checked. */
@Composable
private fun StrengthTile(model: ProgressModel) {
    val lines = remember(model) { strengthLines(model) }
    KCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        TileHeader("Strength", KinIcons.Strength, Kin.Ink)
        Spacer(Modifier.height(6.dp))
        lines.forEachIndexed { i, line ->
            if (i > 0) HorizontalDivider(color = Kin.Hairline)
            StrengthRow(line)
        }
    }
}

@Composable
private fun StrengthRow(line: StrengthLine) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .clearAndSetSemantics { contentDescription = line.description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(line.name, style = MaterialTheme.typography.titleSmall)
            if (line.detail.isNotEmpty()) ChangeLine(line.icon, line.detail)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                line.label ?: "–",
                style = KinType.metricSmall,
                color =
                when {
                    line.label == null -> Kin.Muted
                    line.provisional -> Kin.Pencil
                    else -> Kin.Ink
                },
            )
            GradeBar(line.grade, provisional = line.provisional, width = 92.dp, height = 9.dp)
        }
    }
}

@Composable
private fun StreakAndLastGame(model: ProgressModel) {
    val last = model.lastGame
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile(
            label = "Game streak",
            value = model.streakDays.toString(),
            modifier = Modifier.weight(1f).fillMaxHeight(),
            unit = if (model.streakDays == 1) "day" else "days",
            caption = if (model.streakDays > 0) "In a row. Keep it up!" else "Play today to start a streak.",
            accent = Kin.Good,
        )
        StatTile(
            label = "Last game",
            value = last?.score?.let(::percent) ?: "–",
            modifier = Modifier.weight(1f).fillMaxHeight(),
            caption = last?.let { lastGameCaption(it, model.now) } ?: "No games yet.",
            accent = Kin.Accent,
        )
    }
}

@Composable
private fun NextGoalCard(model: ProgressModel) {
    val goal = model.nextGoal
    KCard(highlight = true) {
        Text(
            (if (goal != null) "My next goal · ${goal.muscle.label}" else "My next goal").uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = Kin.Muted,
        )
        Spacer(Modifier.height(6.dp))
        if (goal == null) {
            Text(
                "Your next goal appears once your physiotherapist has confirmed a grade.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
        } else {
            Text(goal.guideline.nextGoal, style = MaterialTheme.typography.titleMedium, color = Kin.Accent)
            Spacer(Modifier.height(4.dp))
            Text(goal.guideline.patientMessage, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(10.dp))
        DraftPill()
    }
}
