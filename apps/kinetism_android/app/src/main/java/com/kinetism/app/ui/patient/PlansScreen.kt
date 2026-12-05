package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.games.WARMUP_APPLE_ID
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Exercises tab (desktop approval screen): the approved plan with Play for its items, the
 * warm-up, checks of the arm, plans waiting for approval, the physiotherapist's latest decision,
 * earlier plans, and the rule-based suggestion while no plan is pending or approved.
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

    KScaffold(title = "Exercises", subtitle = "My exercise plan", onBack = onBack, largeTitle = onBack == null) {
        if (plans.all.isEmpty()) {
            EmptyState("No plan yet", "No plan has been sent to your physiotherapist yet. Check your arm first: a plan is suggested from the result.")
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
        KCard {
            SectionHeader("Draw the apple", eyebrow = "Warm-up")
            Spacer(Modifier.height(6.dp))
            Text(
                "Trace an apple in the air to loosen up before the exercises. Practice only: warm-ups are never saved.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Start the warm-up", { onPlay(WARMUP_APPLE_ID) }, Modifier.fillMaxWidth(), icon = KinIcons.Apple)
        }
        KCard {
            SectionHeader("Check my arm", eyebrow = "Measure")
            Spacer(Modifier.height(6.dp))
            Text(
                "Calibrate the sensors, then lift or bend the arm. You get a provisional grade; your physiotherapist confirms it.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Shoulder: lift to the side", { onAssess(Movement.SHOULDER_ABDUCTION.key) }, Modifier.fillMaxWidth(), icon = KinIcons.Angle)
                SecondaryButton("Elbow: bend the arm", { onAssess(Movement.ELBOW_FLEXION.key) }, Modifier.fillMaxWidth(), icon = KinIcons.Angle)
            }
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
