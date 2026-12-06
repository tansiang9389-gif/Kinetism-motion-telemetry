package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.games.WARMUP_APPLE_ID
import com.kinetism.app.ui.progress.shortDate
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.plans.Plan
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.theme.Kin
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Exercises tab (desktop approval screen), in pictures: the approved plan's chip and end
 * date with the caregiver guide behind the info button, today's count, a picture tile per
 * exercise (tap to play), the warm-up and the arm checks with their last grade. Plans waiting
 * for approval show as locked tiles; the physiotherapist's decision, the rule-based suggestion
 * and earlier plans follow.
 */
@Composable
fun PlansScreen(
    deps: PatientDeps,
    onBack: (() -> Unit)?,
    onPlay: (planItemId: String) -> Unit,
    onAssess: (movement: String) -> Unit,
) {
    val repository = deps.repository
    val patient = deps.patient
    val planFlow = remember(repository, patient.id) { repository.plans(patient.id) }
    val sessionFlow = remember(repository, patient.id) { repository.gameSessions(patient.id) }
    val assessmentFlow = remember(repository, patient.id) { repository.assessments(patient.id) }
    val planRows by planFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by sessionFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val assessments by assessmentFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val zone = remember { ZoneId.systemDefault() }
    val now = Instant.now()
    val today = LocalDate.now(zone)
    val plans = remember(planRows, today) { patientPlans(planRows, now) }
    val canPropose = canProposePlan(plans)
    val affected = patient.affectedSide?.let(Side::fromKey)
    val shoulder = remember(assessments, affected) { testResults(assessments, Movement.SHOULDER_ABDUCTION, affected, zone).lastOrNull() }
    val elbow = remember(assessments, affected) { testResults(assessments, Movement.ELBOW_FLEXION, affected, zone).lastOrNull() }
    var guideOpen by rememberSaveable { mutableStateOf(false) }

    KScaffold(
        title = "Exercises",
        subtitle = affected?.let { "${it.label} arm" },
        onBack = onBack,
        largeTitle = onBack == null,
    ) {
        // The physiotherapist's latest decision and the plans waiting for one: first while no
        // plan can be played, after the arm checks while an approved plan is still current.
        val decisions: @Composable () -> Unit = {
            plans.declined?.let { plan ->
                PlanCard(plan, plan.effectiveStatus(now), exerciseLines(plan, sessions, today, zone), zone = zone, canSendNew = canPropose)
            }
            for (plan in plans.pending) WaitingPlan(plan, exerciseLines(plan, sessions, today, zone), zone)
        }
        val current = plans.current
        if (current != null) {
            val lines = remember(current, sessions, today) { exerciseLines(current, sessions, today, zone) }
            val next = nextToPlay(lines)
            PlanHeader(current.effectiveStatus(now), current.validUntil?.atZone(zone)?.toLocalDate(), guideOpen) { guideOpen = !guideOpen }
            if (guideOpen) CaregiverGuide(lines)
            TodayBar(done = lines.count { it.doneToday }, total = lines.size)
            TileGrid(lines) { line, modifier ->
                ExerciseTile(
                    line,
                    modifier,
                    next = line == next,
                    onClick = {
                        if (line.hasGame) {
                            onPlay(line.item.id)
                        } else {
                            guideOpen = true
                        }
                    },
                )
            }
        } else {
            if (plans.all.isEmpty()) EmptyState("No plan yet", "Check your arm first: a plan is suggested from the result.")
            decisions()
        }
        WarmUpTile { onPlay(WARMUP_APPLE_ID) }
        SectionHeader("Check my arm")
        TileGrid(listOf(Movement.SHOULDER_ABDUCTION to shoulder, Movement.ELBOW_FLEXION to elbow)) { (movement, last), modifier ->
            ArmCheckTile(
                movement,
                if (movement == Movement.SHOULDER_ABDUCTION) "Shoulder" else "Elbow",
                last,
                modifier,
            ) { onAssess(movement.key) }
        }
        if (current != null) decisions()
        if (canPropose) {
            ProposePlanCard(repository, patient.id, suggestionLevel(assessments, affected))
        }
        if (plans.history.isNotEmpty()) {
            SectionHeader("Earlier plans")
            for (plan in plans.history) {
                PlanCard(
                    plan,
                    plan.effectiveStatus(now),
                    exerciseLines(plan, sessions, today, zone),
                    zone = zone,
                    canSendNew = canPropose && plan == plans.latest,
                    collapsed = true,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** A plan sent to the physiotherapist: its chip and date over its exercises, locked until approved. */
@Composable
private fun WaitingPlan(
    plan: Plan,
    lines: List<ExerciseLine>,
    zone: ZoneId,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Pill(PlanStatus.PENDING.word(), tone = PlanStatus.PENDING.tone())
        plan.createdAt?.let {
            Spacer(Modifier.width(10.dp))
            Text("sent ${shortDate(it.atZone(zone).toLocalDate())}", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
    }
    TileGrid(lines) { line, modifier -> ExerciseTile(line, modifier, locked = true) }
}
