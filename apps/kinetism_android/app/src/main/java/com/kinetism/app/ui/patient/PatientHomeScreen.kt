package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.PatientNav
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.SyncPill
import com.kinetism.app.ui.games.WARMUP_APPLE_ID
import com.kinetism.app.ui.session.SensorStatusCard
import com.kinetism.app.ui.session.StatusLevel
import com.kinetism.app.ui.session.sensorStatus
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.mmtTitle
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.domain.sensor.Source
import com.kinetism.ui.charts.AngleFan
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.SegmentBar
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * The patient's day (used with the caregiver): sync and sensor status, today's exercises from
 * the approved plan, checks of the arm, the latest grades (confirmed apart from provisional)
 * and the game streak.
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
    val sensor by deps.container.sensorHub.snapshot.collectAsStateWithLifecycle()

    val zone = remember { ZoneId.systemDefault() }
    val now = Instant.now()
    val today = LocalDate.now(zone)
    val plans = remember(planRows, today) { patientPlans(planRows, now) }
    val state = planState(plans, now)
    val affected = patient.affectedSide?.let(Side::fromKey)
    val unread = notifications.count { it.readAt == null }
    val streak = remember(sessions, today) { streakDays(sessionTimes(sessions), today, zone) }
    val fan = remember(measurements, affected, zone) { shoulderFan(measurements, affected ?: Side.DEFAULT, zone) }
    val locale = LocalLocale.current.platformLocale

    KScaffold(
        title = "Hello, ${firstName(patient.fullName)}",
        subtitle = DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(today),
        actions = {
            IconButton(onClick = nav.toNotifications) {
                BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 9) "9+" else unread.toString()) } }) {
                    Icon(Icons.Filled.Notifications, contentDescription = if (unread > 0) "Notifications, $unread unread" else "Notifications")
                }
            }
            IconButton(onClick = nav.toSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
        },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            SyncPill(sync, outbox.size) { scope.launch { repository.refresh() } }
            QuietButton("Refresh", { scope.launch { repository.refresh() } })
        }

        val status = sensorStatus(sensor.source, sensor.state, sensor.stats)
        SensorStatusCard(
            status,
            showHints = false,
            onClick = nav.toConnectSensor,
            footer = {
                if (sensor.source == Source.NONE || status.level == StatusLevel.ERROR) {
                    PrimaryButton("Connect sensor", nav.toConnectSensor)
                } else {
                    SecondaryButton("Sensor settings", nav.toConnectSensor, Modifier.fillMaxWidth())
                }
            },
        )

        TodayCard(state, plans, sessions, today, zone, nav)

        KCard {
            SectionHeader("Draw the apple", eyebrow = "Warm-up")
            Spacer(Modifier.height(6.dp))
            Text(
                "Trace an apple in the air to loosen up before the exercises. Practice only: warm-ups are never saved.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Start the warm-up", { nav.toPlay(WARMUP_APPLE_ID) }, Modifier.fillMaxWidth())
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
                PrimaryButton("Shoulder: lift to the side", { nav.toAssess(Movement.SHOULDER_ABDUCTION.key) })
                SecondaryButton("Elbow: bend the arm", { nav.toAssess(Movement.ELBOW_FLEXION.key) }, Modifier.fillMaxWidth())
            }
        }

        ShoulderTile(fan)

        GradesCard(assessments, affected)

        KCard {
            SectionHeader("Keep going", eyebrow = "Progress")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (streak == 1) "1-day game streak" else "$streak-day game streak",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (streak > 0) Kin.Warn else Kin.Muted,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                if (streak > 0) "Days in a row with at least one exercise round." else "Play one exercise round today to start a streak.",
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Faint,
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("My progress", nav.toProgress, Modifier.fillMaxWidth())
                SecondaryButton("My exercise plan", nav.toPlans, Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TodayCard(
    state: PlanState,
    plans: PatientPlans,
    sessions: List<GameSessionRow>,
    today: LocalDate,
    zone: ZoneId,
    nav: PatientNav,
) {
    KCard(highlight = state is PlanState.Playable) {
        if (state is PlanState.Playable) {
            val plan = state.plan
            val lines = remember(plan, sessions, today) { exerciseLines(plan, sessions, today, zone) }
            val done = lines.count { it.doneToday }
            SectionHeader("Today's exercises", eyebrow = "Plan version ${plan.version}")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$done", style = KinType.metric, color = Kin.Good)
                Spacer(Modifier.width(8.dp))
                Text("of ${lines.size} exercises done today", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
            SegmentBar(lines.size, done, description = "$done of ${lines.size} exercises done today")
            plan.validUntil?.let {
                Spacer(Modifier.height(6.dp))
                Text("Plan valid until ${formatDate(it, zone)}", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
            }
            for (line in lines) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Kin.Hairline)
                Spacer(Modifier.height(10.dp))
                ExerciseItem(line, onPlay = { nav.toPlay(line.item.id) })
            }
            if (plans.pending.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Banner("A new plan is waiting for your physiotherapist's approval.", tone = Tone.INFO)
            }
            plans.declined?.let { declined ->
                Spacer(Modifier.height(10.dp))
                val note = declined.decisionNotes.ifBlank { null }?.let { ": $it" }.orEmpty()
                val verb =
                    if (declined.status == PlanStatus.REJECTED) "did not approve" else "asked for changes to"
                Banner("Your physiotherapist $verb plan version ${declined.version}$note", tone = Tone.WARN)
            }
        } else {
            val (title, body) = planStateText(state, zone)
            SectionHeader(title, eyebrow = "Today's exercises")
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            if (state !is PlanState.NoPlan) {
                Spacer(Modifier.height(10.dp))
                SecondaryButton("My exercise plan", nav.toPlans, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Confirmed grades and provisional estimates side by side, never merged (desktop welcome/results). */
@Composable
private fun GradesCard(
    assessments: List<MmtAssessmentRow>,
    affected: Side?,
) {
    KCard {
        SectionHeader("My latest grades", eyebrow = affected?.let { "${it.label} arm" } ?: "MMT")
        for (movement in Movement.entries) {
            val grades = movementGrades(assessments, movement, affected)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val confirmed = grades.confirmed
                GradeBadge(confirmed?.clinicalGrade, label = grades.confirmedLabel, size = 52)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(movement.label, style = MaterialTheme.typography.titleSmall)
                    val grade = confirmed?.clinicalGrade
                    if (confirmed != null && grade != null) {
                        Text(
                            "Confirmed by your physiotherapist: ${grades.confirmedLabel} / 5 (${mmtTitle(grade)})",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Text("Not confirmed yet", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
                    }
                    grades.provisional?.provisionalGrade?.let {
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            Pill("Estimate $it", tone = Tone.PENCIL)
                            Text("your physio checks it", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "A grade counts once your physiotherapist confirms it. The automatic estimate is provisional.",
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Faint,
        )
    }
}

/**
 * Range of motion at a glance: the best shoulder lift on the last measuring day, the change over
 * the days shown, and the angle fan (one line per day, newest bold). Hidden until a measurement.
 */
@Composable
private fun ShoulderTile(fan: List<Double>) {
    if (fan.isEmpty()) return
    val best = fan.last().roundToInt()
    val change = (fan.last() - fan.first()).roundToInt()
    val trend =
        when {
            fan.size < 2 -> "Your latest best lift"
            change > 0 -> "Up $change° over your last ${fan.size} measuring days"
            change < 0 -> "Down ${-change}° over your last ${fan.size} measuring days"
            else -> "Same as ${fan.size} measuring days ago"
        }
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Shoulder lift", style = MaterialTheme.typography.titleMedium, color = Kin.Accent)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$best", style = KinType.metric, color = Kin.Accent)
                    Text("°", style = KinType.metricSmall, color = Kin.Accent, modifier = Modifier.padding(bottom = 4.dp))
                }
                Text(trend, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            }
            AngleFan(
                "Shoulder lift: best $best degrees. $trend. 0 degrees is the arm down, 90 is level with the shoulder.",
                radius = 58.dp,
                history = fan,
            )
        }
    }
}
