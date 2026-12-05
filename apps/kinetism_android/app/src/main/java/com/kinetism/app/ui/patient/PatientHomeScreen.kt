package com.kinetism.app.ui.patient

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.PatientNav
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.SyncPill
import com.kinetism.app.ui.common.syncNeedsAttention
import com.kinetism.app.ui.games.WARMUP_APPLE_ID
import com.kinetism.app.ui.progress.ChangeLine
import com.kinetism.app.ui.progress.printedGrade
import com.kinetism.app.ui.progress.shortDate
import com.kinetism.app.ui.session.MMT_TEST
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.charts.ChartPoint
import com.kinetism.ui.charts.LineChart
import com.kinetism.ui.charts.Series
import com.kinetism.ui.components.Avatar
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.Reading
import com.kinetism.ui.components.RoundIconButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SegmentBar
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Today (DESIGN.md), the patient's first tab, used with the caregiver: the desktop's patient day
 * on the phone. The MMT score with its change since the last test and the MMT of each test, then
 * Today's exercise flow in order: the MMT test, each exercise of the approved plan followed by a
 * massage of the arm, and the trophy once every step is done.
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
    val notificationFlow = remember(repository) { repository.notifications() }
    val planRows by planFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by sessionFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val assessments by assessmentFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val notifications by notificationFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val sync by repository.syncState.collectAsStateWithLifecycle()
    val outbox by repository.outboxItems.collectAsStateWithLifecycle(initialValue = emptyList())

    val zone = remember { ZoneId.systemDefault() }
    val now = Instant.now()
    val today = LocalDate.now(zone)
    val careLog = deps.session.careLog
    val massageFlow = remember(careLog, patient.id, today) { careLog.massagesDone(patient.id, today) }
    val massages by massageFlow.collectAsStateWithLifecycle(initialValue = emptySet())
    val plans = remember(planRows, today) { patientPlans(planRows, now) }
    val state = planState(plans, now)
    val affected = patient.affectedSide?.let(Side::fromKey)
    val lines = remember(state, sessions, today) { (state as? PlanState.Playable)?.let { exerciseLines(it.plan, sessions, today, zone) } }
    val flow = remember(assessments, lines, massages, today) { todayFlow(mmtTestDoneToday(assessments, affected, today, zone), lines, massages) }
    val shoulder = remember(assessments, affected) { testResults(assessments, Movement.SHOULDER_ABDUCTION, affected, zone) }
    val unread = notifications.count { it.readAt == null }
    val locale = LocalLocale.current.platformLocale

    fun open(step: FlowStep) {
        when (step.kind) {
            FlowStepKind.MMT_TEST -> nav.toAssess(MMT_TEST)
            FlowStepKind.EXERCISE -> step.exercise?.let { if (it.hasGame) nav.toPlay(it.item.id) else nav.toPlans() }
            FlowStepKind.MASSAGE -> step.massage?.let(nav.toMassage)
        }
    }

    KScaffold(
        title = "Welcome, ${firstName(patient.fullName)}",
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
        ScoreRow(mmtScore(shoulder), shoulder, nav.toProgress)
        FlowSection(flow, withTrophy = lines != null, onOpen = ::open)
        if (lines == null) PlanStateCard(state, zone, nav.toPlans)
        LinkButton(if (flow.complete) "Warm up: draw the apple" else "Warm up first: draw the apple", KinIcons.Apple) { nav.toPlay(WARMUP_APPLE_ID) }
        if (lines != null) {
            if (plans.pending.isNotEmpty()) Banner("A new plan is waiting for your physiotherapist's approval.", tone = Tone.INFO)
            plans.declined?.let { declined ->
                val note = declined.decisionNotes.ifBlank { null }?.let { ": $it" }.orEmpty()
                val verb = if (declined.status == PlanStatus.REJECTED) "did not approve" else "asked for changes to"
                Banner("Your physiotherapist $verb plan version ${declined.version}$note", tone = Tone.WARN)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** The MMT score and the MMT of each test side by side, stacked when large text would not fit. */
@Composable
private fun ScoreRow(
    score: MmtScore?,
    tests: List<TestResult>,
    onOpen: () -> Unit,
) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScoreCard(score, Modifier.fillMaxWidth(), onOpen)
            ImprovementCard(tests, Modifier.fillMaxWidth(), onOpen)
        }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ScoreCard(score, Modifier.weight(0.45f).fillMaxHeight(), onOpen)
            ImprovementCard(tests, Modifier.weight(0.55f).fillMaxHeight(), onOpen)
        }
    }
}

/**
 * The newest MMT test of the shoulder: ink once the physiotherapist confirmed it, pencil while it
 * is the app's estimate, and how many grades it moved since the test before.
 */
@Composable
private fun ScoreCard(
    score: MmtScore?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val latest = score?.latest
    val color =
        when {
            latest == null -> Kin.Muted
            latest.confirmed -> Kin.Ink
            else -> Kin.Pencil
        }
    KCard(modifier, onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        TileHeader("MMT score", KinIcons.Strength, color)
        Spacer(Modifier.height(6.dp))
        if (latest == null) {
            Text("–", style = KinType.tile, color = Kin.Muted)
            Text("Do the MMT test for your first score", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
        } else {
            Reading(printedGrade(latest.label), "/5", KinType.tile, color, unitColor = Kin.Muted)
            Text(
                if (latest.confirmed) "Confirmed by your physio" else "Estimate · your physio checks it",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = if (latest.confirmed) Kin.Muted else Kin.Pencil,
            )
            score.change?.let { change ->
                Spacer(Modifier.height(8.dp))
                ChangeLine(
                    when {
                        change > 0 -> KinIcons.Up
                        change < 0 -> KinIcons.Down
                        else -> KinIcons.Same
                    },
                    changeText(change),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text("Shoulder · ${shortDate(latest.day)}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = Kin.Faint)
        }
    }
}

/** The shoulder's MMT at each test: a line in ink, the app's estimates as hollow pencil dots. */
@Composable
private fun ImprovementCard(
    tests: List<TestResult>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shown = tests.takeLast(6)
    KCard(modifier, onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        TileHeader("Improvement", KinIcons.Progress, Kin.Text)
        Spacer(Modifier.height(6.dp))
        if (shown.size < 2) {
            Text(
                if (shown.isEmpty()) "Your MMT tests will show here." else "Your next MMT test starts the line.",
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Muted,
            )
        } else {
            val first = shown.first().day
            val points = shown.map { ChartPoint(ChronoUnit.DAYS.between(first, it.day).toDouble(), it.grade.toDouble(), estimate = !it.confirmed) }
            LineChart(
                series = listOf(Series(points, Kin.Ink, "Shoulder MMT")),
                yMin = 0.0,
                yMax = 5.0,
                description =
                "Shoulder MMT at each test: " +
                    shown.joinToString { "${shortDate(it.day)} grade ${it.label}${if (it.confirmed) "" else ", estimate"}" },
                yTicks = (0..5).map { it.toDouble() },
                xLabels = listOf(0.0 to shortDate(first), points.last().x to shortDate(shown.last().day)),
                showLegend = false,
                height = 124.dp,
            )
            Spacer(Modifier.height(6.dp))
            Text("Shoulder MMT per test · open dots are estimates", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = Kin.Faint)
        }
    }
}

/** "Today's exercise flow": the count, a segment per step, then the steps on a rail to the trophy. */
@Composable
private fun FlowSection(
    flow: TodayFlow,
    withTrophy: Boolean,
    onOpen: (FlowStep) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today's exercise flow", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            Spacer(Modifier.width(8.dp))
            Text("${flow.done} of ${flow.total} done", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
        SegmentBar(flow.total, flow.done, height = 10.dp, description = "${flow.done} of ${flow.total} steps done today")
    }
    // The rail runs through every step and, on a day with a plan, on to the trophy.
    val done = flow.steps.map { it.done } + if (withTrophy) listOf(flow.complete) else emptyList()
    Column {
        flow.steps.forEachIndexed { i, step -> StepRow(step, flow.state(step), rail(done, i)) { onOpen(step) } }
        if (withTrophy) TrophyRow(flow.complete, flow.total, rail(done, done.lastIndex))
    }
}

/** The rail above and below an item: plan green between two done items, the track otherwise, none at the ends. */
private data class Rail(
    val above: Boolean?,
    val below: Boolean?,
)

private fun rail(
    done: List<Boolean>,
    i: Int,
): Rail = Rail(
    above = if (i > 0) done[i - 1] && done[i] else null,
    below = if (i < done.lastIndex) done[i] && done[i + 1] else null,
)

@Composable
private fun StepRow(
    step: FlowStep,
    state: StepState,
    rail: Rail,
    onClick: () -> Unit,
) {
    val color =
        when (state) {
            StepState.DONE -> Kin.Good
            StepState.NEXT -> Kin.Accent
            StepState.TO_DO -> Kin.Muted
        }
    val icon =
        when (step.kind) {
            FlowStepKind.MMT_TEST -> KinIcons.Test
            FlowStepKind.EXERCISE -> KinIcons.Play
            FlowStepKind.MASSAGE -> KinIcons.Hand
        }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        RailMark(state, rail, Modifier.width(28.dp).fillMaxHeight())
        Spacer(Modifier.width(10.dp))
        KCard(
            Modifier.weight(1f).padding(vertical = 5.dp),
            onClick = onClick,
            highlight = state == StepState.NEXT,
            contentPadding = PaddingValues(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon, color)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${step.number}. ${step.title}", style = MaterialTheme.typography.titleSmall)
                    Text(step.detail, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
                }
                Spacer(Modifier.width(8.dp))
                when (state) {
                    StepState.DONE -> Pill("Done", tone = Tone.GOOD)
                    StepState.NEXT -> Pill("Next", tone = Tone.INFO, icon = KinIcons.Play)
                    StepState.TO_DO -> Pill("To do")
                }
                Icon(KinIcons.Chevron, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** The day's trophy: locked until every step is done, then the one celebration of the day. */
@Composable
private fun TrophyRow(
    complete: Boolean,
    total: Int,
    rail: Rail,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        RailMark(if (complete) StepState.DONE else StepState.TO_DO, rail, Modifier.width(28.dp).fillMaxHeight())
        Spacer(Modifier.width(10.dp))
        KCard(Modifier.weight(1f).padding(vertical = 5.dp), contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(KinIcons.Trophy, contentDescription = null, tint = if (complete) Kin.Good else Kin.Muted, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (complete) "Good job! You completed today's exercises." else "Your daily goal", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (complete) "Rest well. You can play any exercise again." else "Finish all $total steps to complete your day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Kin.Muted,
                    )
                }
                if (!complete) Icon(KinIcons.Lock, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A step's mark on the rail: plan green with a tick when done, a teal ring when next, a faint ring to do. */
@Composable
private fun RailMark(
    state: StepState,
    rail: Rail,
    modifier: Modifier,
) {
    val good = Kin.Good
    val accent = Kin.Accent
    val track = Kin.Track
    val faint = Kin.Faint
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width / 2f
            val y = size.height / 2f
            val r = 11.dp.toPx()
            val line = 3.dp.toPx()
            rail.above?.let { drawLine(if (it) good else track, Offset(x, 0f), Offset(x, y - r), strokeWidth = line) }
            rail.below?.let { drawLine(if (it) good else track, Offset(x, y + r), Offset(x, size.height), strokeWidth = line) }
            when (state) {
                StepState.DONE -> {
                    drawCircle(good, r, Offset(x, y))
                }

                StepState.NEXT -> {
                    drawCircle(accent, r - line / 2f, Offset(x, y), style = Stroke(line))
                    drawCircle(accent, r * 0.4f, Offset(x, y))
                }

                StepState.TO_DO -> {
                    drawCircle(faint, r - line / 2f, Offset(x, y), style = Stroke(line))
                }
            }
        }
        if (state == StepState.DONE) Icon(KinIcons.Check, contentDescription = null, tint = Kin.Bg, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun IconTile(
    icon: ImageVector,
    color: Color,
) {
    Box(Modifier.size(40.dp).background(Kin.palette.tinted(color), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
    }
}

/** No plan to play yet: why, in words, and the way to the plan (Exercises). */
@Composable
private fun PlanStateCard(
    state: PlanState,
    zone: ZoneId,
    onPlans: () -> Unit,
) {
    val (title, body) = planStateText(state, zone)
    KCard {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        Spacer(Modifier.height(10.dp))
        SecondaryButton("My exercises", onPlans, Modifier.fillMaxWidth())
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
