package com.kinetism.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kinetism.ui.body.BodyMap
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.StatTile
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin

/** The patient's friendly summary (desktop patient view). */
@Composable
internal fun PatientProgress(
    model: ProgressModel,
    onReport: () -> Unit,
) {
    SectionHeader("My ${model.side.label.lowercase()} arm", eyebrow = "Progress on muscle")
    if (model.isEmpty) {
        KCard {
            EmptyState(
                "Nothing measured yet",
                "After your first measurement or game, your level, streak and next goal appear here.",
            )
        }
        return
    }
    LevelsCard(model)
    StreakAndLastGame(model)
    KCard {
        SectionHeader("Muscle map", eyebrow = "Coloured by confirmed grade")
        Spacer(Modifier.height(12.dp))
        BodyMap(model.bodyMapGrades, model.side)
        Spacer(Modifier.height(12.dp))
        GradeLegend()
    }
    NextGoalCard(model)
    RomTrendCard(model)
    GameScoreCard(model, perLevel = false)
    PrimaryButton("PDF report", onReport)
}

@Composable
private fun LevelsCard(model: ProgressModel) {
    KCard {
        SectionHeader("My level", eyebrow = "Confirmed by your physiotherapist")
        Spacer(Modifier.height(8.dp))
        for (mp in model.muscles.filter { !it.gameOnly }) MuscleLevelRow(mp)
        for ((movement, estimate) in model.pendingEstimates) {
            Spacer(Modifier.height(8.dp))
            Banner(
                "New ${movement.label.lowercase()} estimate: ${estimate.value.label} (provisional, ${shortDate(estimate.day)}). " +
                    "Your physiotherapist will check it before it counts as your level.",
                tone = Tone.INFO,
            )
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
            accent = Kin.Warn,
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
