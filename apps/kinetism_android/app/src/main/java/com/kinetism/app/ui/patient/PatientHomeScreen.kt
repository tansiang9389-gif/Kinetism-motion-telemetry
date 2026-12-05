package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.PatientNav
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.SyncPill
import com.kinetism.app.ui.common.syncNeedsAttention
import com.kinetism.app.ui.games.WARMUP_APPLE_ID
import com.kinetism.app.ui.progress.printedGrade
import com.kinetism.app.ui.progress.shortDate
import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.charts.DayBars
import com.kinetism.ui.charts.GradeBar
import com.kinetism.ui.charts.PlanArc
import com.kinetism.ui.components.Avatar
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.Reading
import com.kinetism.ui.components.RoundIconButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.AtkinsonNext
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val NextTitle = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 26.sp)

/**
 * Today (DESIGN.md), the patient's first tab, used with the caregiver: the day's plan as an arc,
 * the next exercise and one teal action to start it, the warm-up, then the arm at a glance:
 * the best shoulder lift this week and the confirmed strength. Sensor, sync and settings live on
 * Me; the plan's exercises and the arm checks on Exercises.
 */
@Composable
fun PatientHomeScreen(
    deps: PatientDeps,
    nav: PatientNav,
) {
    val repository = deps.repository
    val patient = deps.patient
    val scope = rememberCoroutineScope()
    val planFlow = remember(repository, patient.id) { repository.plans(patient.id) }
    val sessionFlow = remember(repository, patient.id) { repository.gameSessions(patient.id) }
    val assessmentFlow = remember(repository, patient.id) { repository.assessments(patient.id) }
    val measurementFlow = remember(repository, patient.id) { repository.measurements(patient.id) }
    val notificationFlow = remember(repository) { repository.notifications() }
    val planRows by planFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by sessionFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val assessments by assessmentFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val measurements by measurementFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val notifications by notificationFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val sync by repository.syncState.collectAsStateWithLifecycle()
    val outbox by repository.outboxItems.collectAsStateWithLifecycle(initialValue = emptyList())

    val zone = remember { ZoneId.systemDefault() }
    val now = Instant.now()
    val today = LocalDate.now(zone)
    val plans = remember(planRows, today) { patientPlans(planRows, now) }
    val state = planState(plans, now)
    val affected = patient.affectedSide?.let(Side::fromKey)
    val unread = notifications.count { it.readAt == null }
    val locale = LocalLocale.current.platformLocale

    KScaffold(
        title = "Today",
        subtitle = DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(today),
        largeTitle = true,
        actions = {
            RoundIconButton(
                KinIcons.Bell,
                contentDescription = if (unread > 0) "Notifications, $unread unread" else "Notifications",
                onClick = nav.toNotifications,
                badge = unread,
            )
            Avatar(patient.fullName, onClick = nav.toSettings, contentDescription = "Me: ${firstName(patient.fullName)}")
        },
    ) {
        if (syncNeedsAttention(sync, outbox.size)) SyncPill(sync, outbox.size) { scope.launch { repository.refresh() } }
        TodayHero(state, plans, sessions, today, zone, nav)
        YourArm(measurements, assessments, affected ?: Side.DEFAULT, affected, today, zone, nav)
        Spacer(Modifier.height(12.dp))
    }
}

/** The plan arc with the count, the next exercise, and the one action that starts it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayHero(
    state: PlanState,
    plans: PatientPlans,
    sessions: List<GameSessionRow>,
    today: LocalDate,
    zone: ZoneId,
    nav: PatientNav,
) {
    val lines = remember(state, sessions, today) { (state as? PlanState.Playable)?.let { exerciseLines(it.plan, sessions, today, zone) } }
    val next = lines?.let(::nextExercise)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (lines != null) {
            val done = lines.count { it.doneToday }
            PlanArc(lines.size, done) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Reading("$done", "/${lines.size}", KinType.hero, Kin.Good, unitColor = Kin.Muted)
                    Text("exercises done", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
                }
            }
            if (next != null) {
                Text("Next: ${next.title}", style = NextTitle, textAlign = TextAlign.Center)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        listOfNotNull(next.item.reps?.let { "$it reps" }, next.modeLabel).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Kin.Muted,
                    )
                    if (next.item.caregiverRequired) Pill("Caregiver needed", tone = Tone.WARN)
                }
            } else {
                Text("All done for today", style = NextTitle, textAlign = TextAlign.Center)
                Text("Rest well. You can play any exercise again.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted, textAlign = TextAlign.Center)
            }
        } else {
            val (title, body) = planStateText(state, zone)
            Text(title, style = NextTitle, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted, textAlign = TextAlign.Center)
        }
    }
    when {
        next != null && next.hasGame -> PrimaryButton("Start ${next.title}", { nav.toPlay(next.item.id) }, icon = KinIcons.Play)
        lines != null -> SecondaryButton(if (next != null) "My exercises" else "Play an exercise again", nav.toPlans, Modifier.fillMaxWidth())
        state is PlanState.NoPlan -> PrimaryButton("Check my arm", { nav.toAssess(Movement.SHOULDER_ABDUCTION.key) }, icon = KinIcons.Angle)
        else -> SecondaryButton("My exercises", nav.toPlans, Modifier.fillMaxWidth())
    }
    LinkButton(if (next != null) "Warm up first: draw the apple" else "Warm up: draw the apple", KinIcons.Apple) { nav.toPlay(WARMUP_APPLE_ID) }
    if (lines != null) {
        if (plans.pending.isNotEmpty()) Banner("A new plan is waiting for your physiotherapist's approval.", tone = Tone.INFO)
        plans.declined?.let { declined ->
            val note = declined.decisionNotes.ifBlank { null }?.let { ": $it" }.orEmpty()
            val verb = if (declined.status == PlanStatus.REJECTED) "did not approve" else "asked for changes to"
            Banner("Your physiotherapist $verb plan version ${declined.version}$note", tone = Tone.WARN)
        }
    }
}

/** A tertiary action: icon and words in the text colour, no fill (DESIGN.md). */
@Composable
private fun LinkButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(icon, contentDescription = null, tint = Kin.Text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = Kin.Text)
    }
}

/** "Your arm": the best shoulder lift this week and the confirmed strength, side by side. */
@Composable
private fun YourArm(
    measurements: List<MeasurementRow>,
    assessments: List<MmtAssessmentRow>,
    side: Side,
    affected: Side?,
    today: LocalDate,
    zone: ZoneId,
    nav: PatientNav,
) {
    val week = remember(measurements, side, today) { weekBest(measurements, side, today, zone) }
    val grades = remember(assessments, affected) { movementGrades(assessments, Movement.SHOULDER_ABDUCTION, affected) }
    Text("Your arm", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ShoulderTile(week, Modifier.weight(1f).fillMaxHeight(), nav.toProgress)
        StrengthTile(grades, zone, Modifier.weight(1f).fillMaxHeight(), nav.toProgress)
    }
}

@Composable
private fun ArmTile(
    title: String,
    icon: ImageVector,
    color: Color,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    KCard(modifier, onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Column(Modifier.clearAndSetSemantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TileHeader(title, icon, color)
            content()
        }
    }
}

@Composable
private fun ShoulderTile(
    week: List<Double?>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val best = week.filterNotNull().maxOrNull()?.roundToInt()
    val description = if (best != null) "Shoulder: best lift this week $best degrees. Opens your progress." else "Shoulder: no lift measured this week. Opens your progress."
    ArmTile("Shoulder", KinIcons.Angle, Kin.Accent, description, onClick, modifier) {
        Reading(best?.toString() ?: "–", if (best != null) "°" else null, KinType.tile, if (best != null) Kin.Accent else Kin.Muted)
        Text(if (best != null) "Best lift this week" else "No lift measured this week", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
        DayBars(week)
    }
}

@Composable
private fun StrengthTile(
    grades: MovementGrades,
    zone: ZoneId,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val confirmed = grades.confirmed
    val grade = confirmed?.clinicalGrade
    val estimate = grades.provisional?.provisionalGrade
    val day = confirmed?.let { Timestamps.parse(it.assessedAt)?.atZone(zone)?.toLocalDate() }
    val label = grades.confirmedLabel?.let(::printedGrade)
    val description =
        when {
            grade != null -> "Strength: confirmed grade ${grades.confirmedLabel}, ${gradeMeaning(grade)}. Opens your progress."
            estimate != null -> "Strength: not confirmed yet. The app's estimate is $estimate; your physiotherapist checks it. Opens your progress."
            else -> "Strength: not graded yet. Opens your progress."
        }
    ArmTile("Strength", KinIcons.Strength, Kin.Ink, description, onClick, modifier) {
        Text(if (grade != null && label != null) label else "–", style = KinType.tile, color = if (grade != null) Kin.Ink else Kin.Muted)
        Text(
            when {
                grade != null -> gradeMeaning(grade)
                estimate != null -> "Not confirmed yet"
                else -> "Not graded yet"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Muted,
        )
        GradeBar(grade ?: estimate, provisional = grade == null && estimate != null)
        Text(
            when {
                grade != null && day != null -> "Confirmed ${shortDate(day)}"
                estimate != null -> "Estimate $estimate · your physio checks it"
                else -> "Check your arm for an estimate"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = Kin.Faint,
        )
    }
}
