package com.kinetism.app.ui.physio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PhysioDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.KeyValue
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

// ----------------------------------------------------------------------- review

@Composable
fun PlanReviewScreen(
    deps: PhysioDeps,
    planId: String,
    onBack: () -> Unit,
) {
    val repo = deps.repository
    val found by remember(repo, planId) { repo.allPlans().map { list -> Found(list.firstOrNull { it.id == planId }) } }.collectAsStateWithLifecycle(initialValue = null)
    val plan = found?.value
    if (plan == null) {
        KScaffold(title = "Review plan", onBack = onBack) {
            if (found == null) {
                LoadingRow("Loading plan…")
            } else {
                EmptyState("Plan not found", "It is not on this phone yet. Refresh the patient list and try again.")
            }
        }
        return
    }
    PlanReview(deps, plan, onBack)
}

@Composable
private fun PlanReview(
    deps: PhysioDeps,
    plan: PlanRow,
    onBack: () -> Unit,
) {
    val repo = deps.repository
    val patient by remember(repo, plan.patientId) { repo.patient(plan.patientId) }.collectAsStateWithLifecycle(initialValue = null)
    val siblings by remember(repo, plan.patientId) { repo.plans(plan.patientId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val zone = remember { ZoneId.systemDefault() }
    val now = remember(plan) { Instant.now() }
    val status = plan.effectiveStatus(now)
    var notes by rememberSaveable(plan.id) { mutableStateOf("") }
    var days by rememberSaveable(plan.id) { mutableIntStateOf(DEFAULT_APPROVAL_DAYS) }
    var notesError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<PlanDecision?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    val action = rememberActionRunner()

    KScaffold(title = "Plan version ${plan.version}", subtitle = patient?.fullName, onBack = onBack) {
        KCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanStatusPill(status, plan.status)
                Spacer(Modifier.width(8.dp))
                Text("Version ${plan.version}", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(8.dp))
            KeyValue("Proposed by", proposerLabel(plan, patient, deps.userId))
            Timestamps.parse(plan.createdAt)?.let { KeyValue("Proposed on", formatDate(it, zone)) }
            Text("Rationale", style = MaterialTheme.typography.labelLarge, color = Kin.Muted, modifier = Modifier.padding(top = 8.dp))
            Text(plan.rationale?.takeIf { it.isNotBlank() } ?: "None given.", style = MaterialTheme.typography.bodyMedium)
        }

        SectionHeader("Exercises (${plan.items.size})")
        if (plan.items.isEmpty()) Text("This plan has no exercises.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        for (item in plan.items) PlanItemCard(item)

        done?.let { Banner(it, tone = Tone.GOOD) }
        if (status == PlanStatus.PENDING) {
            val current = currentPlan(siblings, now)?.takeIf { it.id != plan.id }
            KCard(Modifier.fillMaxWidth(), highlight = true) {
                SectionHeader("Your decision")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = {
                        notes = it.take(NOTES_MAX)
                        notesError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Note to the patient") },
                    minLines = 3,
                    isError = notesError != null,
                    supportingText = { Text(notesError ?: "Required to reject or request changes.") },
                )
                Spacer(Modifier.height(8.dp))
                FieldLabel("Approval lasts")
                Spacer(Modifier.height(6.dp))
                ChoiceRow(APPROVAL_DAYS, days, { "$it days" }, { days = it })
                Spacer(Modifier.height(6.dp))
                Caption("If approved now: valid until ${formatDate(approvalValidUntil(now, days), zone)}.")
                if (current != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Approving replaces version ${current.version}, which then expires.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kin.Warn,
                    )
                }
                Spacer(Modifier.height(12.dp))
                action.error?.let {
                    Banner(it, tone = Tone.ERROR)
                    Spacer(Modifier.height(8.dp))
                }
                val choose = { decision: PlanDecision ->
                    notesError = decisionProblem(decision, notes)
                    if (notesError == null) confirm = decision
                }
                PrimaryButton("Approve for $days days", { choose(PlanDecision.APPROVE) }, enabled = plan.items.isNotEmpty(), loading = action.busy)
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Request changes", { choose(PlanDecision.REQUEST_CHANGES) }, Modifier.fillMaxWidth(), enabled = !action.busy)
                QuietButton("Reject", { if (!action.busy) choose(PlanDecision.REJECT) }, Modifier.fillMaxWidth(), color = Kin.Error)
            }
        } else {
            DecisionCard(plan, status, zone)
        }
        Spacer(Modifier.height(24.dp))
    }

    confirm?.let { decision ->
        val until = approvalValidUntil(Instant.now(), days)
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${decision.label} version ${plan.version}?") },
            text = {
                Text(
                    when (decision) {
                        PlanDecision.APPROVE -> "The patient can play these exercises until ${formatDate(until, zone)}. A decided plan cannot be changed."
                        PlanDecision.REQUEST_CHANGES -> "The plan goes back with your note. A decided plan cannot be changed; a new version is proposed instead."
                        PlanDecision.REJECT -> "The plan is rejected with your note. This cannot be undone."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    action.run {
                        val decided =
                            repo.decidePlan(
                                plan.id,
                                decision.statusKey,
                                notes.trim().ifEmpty { null },
                                if (decision == PlanDecision.APPROVE) approvalValidUntil(Instant.now(), days) else null,
                            )
                        done =
                            when (decision) {
                                PlanDecision.APPROVE -> {
                                    "Approved." + (Timestamps.parse(decided.validUntil)?.let { " Valid until ${formatDate(it, zone)}." } ?: "")
                                }

                                PlanDecision.REQUEST_CHANGES -> {
                                    "Changes requested."
                                }

                                PlanDecision.REJECT -> {
                                    "Rejected."
                                }
                            }
                    }
                }) { Text(decision.label) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DecisionCard(
    plan: PlanRow,
    status: PlanStatus?,
    zone: ZoneId,
) {
    KCard(Modifier.fillMaxWidth()) {
        SectionHeader("Decision")
        Spacer(Modifier.height(8.dp))
        KeyValue("Status", planStatusLabel(status, plan.status))
        Timestamps.parse(plan.decidedAt)?.let { KeyValue("Decided on", formatDate(it, zone)) }
        Timestamps.parse(plan.validFrom)?.let { KeyValue("Valid from", formatDate(it, zone)) }
        Timestamps.parse(plan.validUntil)?.let { KeyValue(if (status == PlanStatus.EXPIRED) "Expired on" else "Valid until", formatDate(it, zone)) }
        plan.decisionNotes?.takeIf { it.isNotBlank() }?.let {
            Text("Note", style = MaterialTheme.typography.labelLarge, color = Kin.Muted, modifier = Modifier.padding(top = 8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
        Caption("A decided plan cannot be changed. To change the exercises, propose a new plan.")
    }
}

// ------------------------------------------------------------------------- new plan

@Composable
fun NewPlanScreen(
    deps: PhysioDeps,
    patientId: String,
    onBack: () -> Unit,
) {
    val repo = deps.repository
    val found by remember(repo, patientId) { repo.patient(patientId).map { Found(it) } }.collectAsStateWithLifecycle(initialValue = null)
    val assessments by remember(repo, patientId) { repo.assessments(patientId).map { Found(it) } }.collectAsStateWithLifecycle(initialValue = null)
    val patient = found?.value
    val loaded = assessments?.value
    if (patient == null || loaded == null) {
        KScaffold(title = "New plan", onBack = onBack) {
            if (found == null || loaded == null) {
                LoadingRow("Loading patient…")
            } else {
                EmptyState("Patient not found", "Refresh the patient list and try again.")
            }
        }
        return
    }
    NewPlan(deps, patient, loaded, onBack)
}

private val DraftsSaver: Saver<List<PlanItemDraft>, Any> =
    listSaver(
        save = { drafts ->
            drafts.flatMap { listOf(it.exerciseKey, it.exerciseLevel, it.assistanceMode, it.included, it.reps, it.caregiverRequired, it.caregiverInstructions) }
        },
        restore = { flat ->
            flat.chunked(7).map {
                PlanItemDraft(
                    exerciseKey = it[0] as String,
                    exerciseLevel = it[1] as Int,
                    assistanceMode = it[2] as String,
                    included = it[3] as Boolean,
                    reps = it[4] as Int,
                    caregiverRequired = it[5] as Boolean,
                    caregiverInstructions = it[6] as String,
                )
            }
        },
    )

@Composable
private fun NewPlan(
    deps: PhysioDeps,
    patient: PatientRow,
    assessments: List<MmtAssessmentRow>,
    onBack: () -> Unit,
) {
    val repo = deps.repository
    val plans by remember(repo, patient.id) { repo.plans(patient.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val suggestion =
        remember(assessments, patient.affectedSide) {
            suggestedLevel(
                listOf(
                    PatientFlags.movementGrades(Movement.SHOULDER_ABDUCTION, assessments, patient.affectedSide),
                    PatientFlags.movementGrades(Movement.ELBOW_FLEXION, assessments, patient.affectedSide),
                ),
            )
        }
    var level by rememberSaveable(patient.id) { mutableIntStateOf(suggestion?.level ?: EXERCISE_LEVELS.first) }
    var drafts by rememberSaveable(patient.id, level, stateSaver = DraftsSaver) { mutableStateOf(planDrafts(level)) }
    var rationale by rememberSaveable(patient.id) { mutableStateOf(defaultRationale(level, suggestion)) }
    var proposed by rememberSaveable(patient.id) { mutableStateOf<String?>(null) }
    val action = rememberActionRunner()
    val pendingVersion = plans.filter { it.status == PlanStatus.PENDING.key }.maxOfOrNull { it.version }
    val problem = planDraftProblem(drafts) ?: if (rationale.trim().length > NOTES_MAX) "The rationale can have at most $NOTES_MAX characters." else null

    KScaffold(title = "New plan", subtitle = patient.fullName, onBack = onBack) {
        val done = proposed
        if (done != null) {
            Banner(done, tone = Tone.GOOD)
            Text(
                "It waits as a pending plan until it is approved. Open it from Needs attention on the patient's page to review and approve it now.",
                style = MaterialTheme.typography.bodyMedium,
            )
            PrimaryButton("Back to the patient", onBack)
            return@KScaffold
        }

        KCard(Modifier.fillMaxWidth()) {
            SectionHeader("Exercise level")
            Spacer(Modifier.height(8.dp))
            ChoiceRow(
                EXERCISE_LEVELS.toList(),
                level,
                { it.toString() },
                { chosen ->
                    if (chosen != level) {
                        val wasDefault = rationale == defaultRationale(level, suggestion)
                        level = chosen
                        if (wasDefault) rationale = defaultRationale(chosen, suggestion)
                    }
                },
                description = { "Exercise level $it" },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (suggestion != null) {
                    "Suggested: level ${suggestion.level}, from the latest confirmed ${suggestion.movement.label.lowercase()} grade ${suggestion.grade} (the lower of the two movements)."
                } else {
                    "No confirmed grade yet: choose the level yourself, or confirm a grade first."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(8.dp))
            for (l in EXERCISE_LEVELS) {
                Text(
                    "Level $l · ${levelMeaning(l)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (l == level) Kin.Text else Kin.Faint,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }

        SectionHeader("Exercises", eyebrow = "Suggested for level $level")
        Caption("Untick anything you do not want. Repetitions 1–50 per session.")
        drafts.forEachIndexed { index, draft ->
            key(level, draft.exerciseKey, index) {
                DraftCard(draft) { changed -> drafts = drafts.toMutableList().also { it[index] = changed } }
            }
        }
        Banner("The app never adds weight or resistance. Any resistance is yours to apply and describe in clinic.", tone = Tone.INFO)

        KCard(Modifier.fillMaxWidth()) {
            LongTextField(rationale, { rationale = it }, "Rationale", NOTES_MAX, minLines = 3)
        }
        if (pendingVersion != null) {
            Banner("Version $pendingVersion is still waiting for review. A new proposal does not replace it.", tone = Tone.WARN)
        }
        problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Kin.Warn) }
        action.error?.let { Banner(it, tone = Tone.ERROR) }
        PrimaryButton(
            "Propose plan",
            onClick = {
                val items = planItemRows(drafts)
                action.run {
                    val plan = repo.proposePlan(patient.id, rationale.trim().ifEmpty { null }, items)
                    proposed = "Plan version ${plan.version} proposed."
                }
            },
            enabled = problem == null,
            loading = action.busy,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DraftCard(
    draft: PlanItemDraft,
    onChange: (PlanItemDraft) -> Unit,
) {
    val title = exerciseTitle(draft.exerciseKey)
    KCard(Modifier.fillMaxWidth(), highlight = draft.included) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = draft.included, role = Role.Checkbox) { onChange(draft.copy(included = it)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = draft.included, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text("Level ${draft.exerciseLevel} · ${assistanceLabel(draft.assistanceMode)}", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
            }
        }
        if (draft.included) {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                assistanceHelp(draft.assistanceMode)?.let { Caption(it) }
                RepsField(draft.reps, { onChange(draft.copy(reps = it)) }, title)
                SwitchRow(
                    "Caregiver required",
                    checked = draft.needsCaregiver,
                    onCheckedChange = { onChange(draft.copy(caregiverRequired = it)) },
                    enabled = !draft.isPassive,
                    caption = if (draft.isPassive) "Always on for passive exercises." else null,
                )
                if (draft.needsCaregiver) {
                    LongTextField(draft.caregiverInstructions, { onChange(draft.copy(caregiverInstructions = it)) }, "Caregiver instructions", INSTRUCTIONS_MAX, minLines = 2)
                }
            }
        }
    }
}
