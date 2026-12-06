package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.games.WARMUP_APPLE_ID
import com.kinetism.app.ui.session.MMT_TEST
import com.kinetism.data.model.GameSessionRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.plans.Plan
import com.kinetism.ui.components.SectionHeader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Exercises tab (desktop approval screen) as a dense list: the next exercise with today's
 * plan arc and Continue, a row per exercise of the approved plan (tap to open it), the warm-up
 * and the arm checks with their last grade, then earlier plans behind one row. Without a
 * playable plan, a card says why (waiting, the physiotherapist's decision, ended or none), with
 * the plan waiting for approval as locked rows and the rule-based suggestion to ask for.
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
    val state = planState(plans, now)
    val affected = patient.affectedSide?.let(Side::fromKey)
    val level = remember(assessments, affected) { suggestionLevel(assessments, affected) }
    val canAsk = canProposePlan(plans) && level != null
    val shoulder = remember(assessments, affected) { testResults(assessments, Movement.SHOULDER_ABDUCTION, affected, zone).lastOrNull() }
    val elbow = remember(assessments, affected) { testResults(assessments, Movement.ELBOW_FLEXION, affected, zone).lastOrNull() }
    var openSteps by rememberSaveable { mutableStateOf<String?>(null) }
    var earlierOpen by rememberSaveable { mutableStateOf(false) }

    KScaffold(
        title = "Exercises",
        subtitle = affected?.let { "${it.label} arm" },
        onBack = onBack,
        largeTitle = onBack == null,
    ) {
        val current = plans.current
        if (current != null) {
            val lines = remember(current, sessions, today) { exerciseLines(current, sessions, today, zone) }
            val next = nextToPlay(lines)
            UpNextCard(lines, next) { onPlay(it.item.id) }
            SectionHeader("Today's plan")
            ExerciseList(lines, next, openSteps = openSteps) { line ->
                if (line.hasGame) {
                    onPlay(line.item.id)
                } else {
                    openSteps = line.item.id.takeIf { it != openSteps }
                }
            }
        } else {
            if (state !is PlanState.Pending) {
                // A new plan needs an arm check first when there is nothing to suggest it from.
                val checkFirst = !canAsk && canProposePlan(plans)
                PlanStatusCard(state, canAsk, zone, waiting = plans.pending.isNotEmpty(), onCheckArm = if (checkFirst) ({ onAssess(MMT_TEST) }) else null)
            }
            for (plan in plans.pending) WaitingPlan(plan, sessions, today, zone)
            if (canAsk) ProposePlanCard(repository, patient.id, level)
        }
        SectionHeader("Warm up & check")
        WarmUpAndChecks(shoulder, elbow, onWarmUp = { onPlay(WARMUP_APPLE_ID) }, onCheck = { onAssess(it.key) })
        if (current != null) {
            // A newer plan next to the one being played: the physiotherapist's decision, or waiting.
            plans.declined?.let { PlanStatusCard(PlanState.Declined(it, it.effectiveStatus(now)), canAsk = false, zone = zone) }
            for (plan in plans.pending) WaitingPlan(plan, sessions, today, zone)
        }
        val earlier = listOfNotNull(plans.declined) + plans.history
        if (earlier.isNotEmpty()) {
            EarlierPlansRow(earlier.size, earlierOpen) { earlierOpen = !earlierOpen }
            if (earlierOpen) {
                for (plan in earlier) {
                    PlanCard(plan, plan.effectiveStatus(now), exerciseLines(plan, sessions, today, zone), zone = zone, collapsed = true)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** A plan sent to the physiotherapist: "Waiting for approval" with the day it was sent, over its exercises, locked. */
@Composable
private fun WaitingPlan(
    plan: Plan,
    sessions: List<GameSessionRow>,
    today: LocalDate,
    zone: ZoneId,
) {
    val lines = remember(plan, sessions, today) { exerciseLines(plan, sessions, today, zone) }
    PlanStatusCard(PlanState.Pending(plan), canAsk = false, zone = zone)
    ExerciseList(lines, next = null, locked = true)
}
