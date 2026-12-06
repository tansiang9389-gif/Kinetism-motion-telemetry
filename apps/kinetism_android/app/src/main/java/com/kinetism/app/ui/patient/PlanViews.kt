package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kinetism.data.backend.BackendException
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.domain.plans.Plan
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.Locale

/** Status colours as on the desktop plan card. */
fun PlanStatus.tone(): Tone = when (this) {
    PlanStatus.APPROVED -> Tone.GOOD
    PlanStatus.PENDING, PlanStatus.CHANGES_REQUESTED -> Tone.WARN
    PlanStatus.REJECTED, PlanStatus.EXPIRED -> Tone.ERROR
}

/**
 * One exercise of a plan: title, assistance, prescribed reps, today's tick and best score, the
 * caregiver badge with expandable instructions, and Play only when [onPlay] is given (items of
 * the approved, unexpired plan).
 */
@Composable
fun ExerciseItem(
    line: ExerciseLine,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
) {
    val item = line.item
    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            if (line.doneToday) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Done today", tint = Kin.Good, modifier = Modifier.padding(top = 2.dp).size(22.dp))
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(line.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(line.modeLabel, item.reps?.let { "$it reps" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kin.Muted,
                )
                Text(
                    line.bestScore?.let { "Best score ${String.format(Locale.ROOT, "%.0f", it)}%" } ?: "Not played yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Faint,
                )
            }
        }
        if (line.doneToday || item.caregiverRequired) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (line.doneToday) Pill("Done today", tone = Tone.GOOD)
                if (item.caregiverRequired) Pill("Caregiver needed", tone = Tone.WARN)
            }
        }
        if (item.resistanceNote.isNotBlank()) {
            Text(
                "Resistance (your physiotherapist applies it): ${item.resistanceNote}",
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Warn,
            )
        }
        QuietButton(if (expanded) "Hide caregiver instructions" else "Caregiver instructions", { expanded = !expanded })
        if (expanded) CaregiverInstructions(item.assistanceMode, item.caregiverInstructions)
        if (onPlay != null) {
            if (line.hasGame) {
                PrimaryButton("Play", onPlay, icon = Icons.Filled.PlayArrow)
            } else {
                Text(
                    "This exercise has no game in the app yet: follow your physiotherapist's instructions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Muted,
                )
            }
        }
    }
}

/** The physiotherapist's own words first, then the general safety steps for the mode (desktop caregiver screen). */
@Composable
fun CaregiverInstructions(
    mode: String,
    fromPhysio: String,
    modifier: Modifier = Modifier,
) {
    val guidance = caregiverGuidance(mode)
    Column(modifier.fillMaxWidth().padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (fromPhysio.isNotBlank()) {
            Text("From your physiotherapist: $fromPhysio", style = MaterialTheme.typography.bodyMedium)
        }
        Pill(guidance.heading, tone = Tone.INFO)
        for (step in guidance.steps) {
            Text("• $step", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
    }
}

/** A plan with its status, the physiotherapist's decision and its exercises. */
@Composable
fun PlanCard(
    plan: Plan,
    status: PlanStatus,
    lines: List<ExerciseLine>,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    onPlay: ((planItemId: String) -> Unit)? = null,
    canSendNew: Boolean = false,
    collapsed: Boolean = false,
) {
    var showItems by rememberSaveable(plan.id) { mutableStateOf(!collapsed) }
    KCard(modifier.fillMaxWidth(), highlight = status == PlanStatus.APPROVED) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Pill(status.word(), tone = status.tone())
            Text("Plan version ${plan.version}", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
        Spacer(Modifier.height(8.dp))
        when (status) {
            PlanStatus.PENDING -> {
                Text("Waiting for Physiotherapist Approval", style = MaterialTheme.typography.titleMedium)
                Text(
                    "You cannot start these exercises until your physiotherapist approves them.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kin.Muted,
                )
            }

            PlanStatus.APPROVED -> {
                Text(
                    "Your physiotherapist approved this plan. A caregiver should be ready for passive and assisted exercises.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kin.Muted,
                )
                plan.validUntil?.let { Text("Valid until ${formatDate(it, zone)}", style = MaterialTheme.typography.bodyMedium) }
            }

            PlanStatus.CHANGES_REQUESTED, PlanStatus.REJECTED, PlanStatus.EXPIRED -> {
                if (plan.decisionNotes.isNotBlank()) {
                    Text("Physiotherapist note: ${plan.decisionNotes}", style = MaterialTheme.typography.bodyMedium)
                }
                if (status == PlanStatus.EXPIRED) {
                    plan.validUntil?.let { Text("Ended ${formatDate(it, zone)}", style = MaterialTheme.typography.bodySmall, color = Kin.Faint) }
                }
                if (canSendNew) Text("You can send a new plan below.", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
            }
        }
        val dates =
            listOfNotNull(
                plan.createdAt?.let { "Sent ${formatDate(it, zone)}" },
                plan.decidedAt?.let { "decided ${formatDate(it, zone)}" },
            ).joinToString(" · ")
        if (dates.isNotEmpty()) Text(dates, style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        if (plan.rationale.isNotBlank()) Text(plan.rationale, style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        if (collapsed) {
            QuietButton(
                if (showItems) "Hide exercises" else "Show ${lines.size} exercise${if (lines.size == 1) "" else "s"}",
                { showItems = !showItems },
            )
        }
        if (showItems) {
            for (line in lines) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Kin.Hairline)
                Spacer(Modifier.height(10.dp))
                ExerciseItem(line, onPlay = onPlay?.let { play -> { play(line.item.id) } })
            }
        }
    }
}

/**
 * Ask the physiotherapist for a plan: the rule-based suggestion for [level] (desktop
 * suggestion card), sent as a pending plan. Needs a connection.
 */
@Composable
fun ProposePlanCard(
    repository: KinetismRepository,
    patientId: String,
    level: Int?,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    KCard(modifier.fillMaxWidth()) {
        if (level == null) {
            SectionHeader("Ask for a plan")
            Spacer(Modifier.height(6.dp))
            Text(
                "Complete a shoulder or elbow check first. Your plan is suggested from it.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
        } else {
            val items = remember(level) { suggestedPlanItems(level) }
            SectionHeader("Suggested plan", eyebrow = "Needs approval")
            Spacer(Modifier.height(6.dp))
            Text(
                "Exercise level $level, suggested by automatic rules from your latest checks. Not a diagnosis.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(6.dp))
            for (item in items) {
                Text(
                    "• ${exerciseTitle(item.exerciseKey)} · ${modeLabel(item.assistanceMode)} · ${item.prescribedReps ?: 0} reps",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                Banner(it, tone = Tone.ERROR)
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                "Ask your physiotherapist for a plan",
                {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            repository.proposePlan(patientId, planRationale(level), items)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: BackendException) {
                            error = proposeErrorMessage(e)
                        } finally {
                            busy = false
                        }
                    }
                },
                loading = busy,
            )
        }
    }
}

/** Physiotherapist-facing actions need the server; offline gets a plain "needs a connection". */
fun proposeErrorMessage(e: BackendException): String = if (e is BackendException.Offline) {
    "Sending a plan needs a connection. Try again when you are online."
} else {
    e.message ?: "The plan could not be sent."
}
