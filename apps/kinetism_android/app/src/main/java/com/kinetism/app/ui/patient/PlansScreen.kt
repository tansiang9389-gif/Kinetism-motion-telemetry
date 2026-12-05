package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.domain.clinical.Side
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.SectionHeader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The patient's plans (desktop approval screen): the approved plan with Play for its items,
 * plans waiting for approval, the physiotherapist's latest decision, earlier plans, and the
 * rule-based suggestion while no plan is pending or approved.
 */
@Composable
fun PlansScreen(
    deps: PatientDeps,
    onBack: () -> Unit,
    onPlay: (planItemId: String) -> Unit,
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

    KScaffold(title = "My exercise plan", onBack = onBack) {
        if (plans.all.isEmpty()) {
            EmptyState("No plan yet", "No plan has been sent to your physiotherapist yet.")
        }
        plans.current?.let { plan ->
            PlanCard(
                plan,
                plan.effectiveStatus(now),
                exerciseLines(plan, sessions, today, zone),
                zone = zone,
                onPlay = onPlay,
            )
        }
        plans.declined?.let { plan ->
            PlanCard(plan, plan.effectiveStatus(now), exerciseLines(plan, sessions, today, zone), zone = zone, canSendNew = canPropose)
        }
        for (plan in plans.pending) {
            PlanCard(plan, plan.effectiveStatus(now), exerciseLines(plan, sessions, today, zone), zone = zone)
        }
        if (canPropose) {
            ProposePlanCard(repository, patient.id, suggestionLevel(assessments, affected))
        }
        if (plans.history.isNotEmpty()) {
            SectionHeader("Earlier plans", eyebrow = "History")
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
