package com.kinetism.app.ui.patient

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.app.ui.progress.printedGrade
import com.kinetism.app.ui.progress.shortDate
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.body.ExercisePictogram
import com.kinetism.ui.charts.PlanArc
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.Reading
import com.kinetism.ui.components.Tone
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import java.time.ZoneId
import java.util.Locale

/*
 * The Exercises tab as a dense list (DESIGN.md "Exercise row"): the next exercise with today's
 * plan arc and Continue, a row per exercise with its picture, reps, best score and state, the
 * warm-up and the arm checks as small tiles with their last grade, and a card that says why
 * when nothing can be played. No approval chip, end date or caregiver marker: the helper's
 * steps are behind the info button of each exercise.
 */

/** The plan's status in a word, in sentence case for its chip. */
fun PlanStatus.word(): String = when (this) {
    PlanStatus.APPROVED -> "Approved"
    PlanStatus.PENDING -> "Waiting for approval"
    PlanStatus.CHANGES_REQUESTED -> "Changes asked for"
    PlanStatus.REJECTED -> "Not approved"
    PlanStatus.EXPIRED -> "Ended"
}

/** The exercise Continue plays and the list outlines: the first one not done today that the app can play. */
fun nextToPlay(lines: List<ExerciseLine>): ExerciseLine? = lines.firstOrNull { !it.doneToday && it.hasGame }

/** What an exercise's row shows at its end. */
enum class RowState {
    /** Played today: the Done chip. */
    DONE,

    /** The one Continue plays: the Next chip and the teal outline. */
    NEXT,

    /** Still to play today: a chevron. */
    TO_DO,

    /** No game in the app: the Steps chip, which opens the physiotherapist's steps. */
    NO_GAME,

    /** In a plan waiting for approval: locked. */
    WAITING,
}

fun rowState(
    line: ExerciseLine,
    next: ExerciseLine?,
    locked: Boolean = false,
): RowState = when {
    locked -> RowState.WAITING
    line.doneToday -> RowState.DONE
    !line.hasGame -> RowState.NO_GAME
    line == next -> RowState.NEXT
    else -> RowState.TO_DO
}

/** What a screen reader says for an exercise's row, in place of the picture, the counts and the chip. */
fun exerciseRowDescription(
    line: ExerciseLine,
    state: RowState,
): String = buildList {
    add(line.title)
    line.item.reps?.let { add("$it reps") }
    if (line.hasGame) add(line.bestScore?.let { "best score ${String.format(Locale.ROOT, "%.0f", it)}%" } ?: "not played yet")
    add(
        when (state) {
            RowState.DONE -> "done today"
            RowState.NEXT -> "next"
            RowState.TO_DO -> "to do"
            RowState.NO_GAME -> "no game in the app: open your physiotherapist's steps"
            RowState.WAITING -> "locked until your physiotherapist approves the plan"
        },
    )
}.joinToString(", ")

/**
 * The Exercises tab's card when no plan can be played, as a title and one line: waiting (with
 * the day it was sent), the physiotherapist's decision with their note, an ended plan or none.
 * Null for a playable plan. [canAsk]: a plan can be asked for from the latest arm check;
 * [waiting]: another plan already waits for approval, so there is nothing to ask for yet.
 */
fun planStatusLines(
    state: PlanState,
    canAsk: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    waiting: Boolean = false,
): Pair<String, String>? = when (state) {
    is PlanState.Playable -> {
        null
    }

    is PlanState.Pending -> {
        "Waiting for approval" to (state.plan.createdAt?.let { "Sent ${shortDate(it.atZone(zone).toLocalDate())}" } ?: "Sent to your physiotherapist")
    }

    is PlanState.Declined -> {
        state.status.word() to (state.plan.decisionNotes.trim().ifEmpty { null }?.let { "“$it”" } ?: "No note was added")
    }

    is PlanState.Ended -> {
        "Plan ended" to
            when {
                waiting -> "A new plan is waiting for approval"
                canAsk -> "Ask your physiotherapist for a new one"
                else -> "Check your arm first"
            }
    }

    PlanState.NoPlan -> {
        "No plan yet" to
            when {
                waiting -> "A new plan is waiting for approval"
                canAsk -> "Ask your physiotherapist for one"
                else -> "Check your arm first"
            }
    }
}

/**
 * Up next's title and line once nothing is left to play: every game done today (and whether
 * exercises without a game remain), or a plan with no game at all, whose steps are in its rows.
 */
fun nothingToPlayLines(lines: List<ExerciseLine>): Pair<String, String> = when {
    lines.none { it.hasGame } -> "Follow your physio's steps" to "Open an exercise below for its steps"
    lines.all { it.doneToday } -> "All done today" to "Play any again from the list"
    else -> "All done today" to "Follow your physio's steps for the rest"
}

private val ArcCount = TextStyle(fontFamily = KinType.metricSmall.fontFamily, fontWeight = KinType.metricSmall.fontWeight, fontSize = 28.sp, lineHeight = 30.sp, fontFeatureSettings = "tnum")
private val ArcUnit = KinType.unit.copy(fontSize = 16.sp, lineHeight = 18.sp)

/** The reps after the again mark and, for a game, the best score after a star ("–" before the first round). */
@Composable
private fun Counts(
    reps: Int?,
    best: Double?,
    showBest: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (reps != null) {
            Icon(KinIcons.Again, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("$reps", style = KinType.count, color = Kin.Text)
            Spacer(Modifier.width(14.dp))
        }
        if (showBest) {
            Icon(KinIcons.Star, contentDescription = null, tint = Kin.Star, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                best?.let { String.format(Locale.ROOT, "%.0f%%", it) } ?: "–",
                style = KinType.count,
                color = if (best == null) Kin.Muted else Kin.Text,
            )
        }
    }
}

/** An exercise's picture as a thumbnail; locked, the movement turns faint under a lock. */
@Composable
private fun Thumb(
    key: String,
    size: Dp,
    locked: Boolean = false,
) {
    Box(Modifier.size(size)) {
        ExercisePictogram(key, Modifier.fillMaxSize(), motion = if (locked) Kin.Faint else Kin.Accent)
        if (locked) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 5.dp, y = (-5).dp)
                    .size(22.dp)
                    .background(Kin.SurfaceHi, CircleShape)
                    .border(2.dp, Kin.Surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KinIcons.Lock, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(12.dp))
            }
        }
    }
}

/**
 * The exercise to play next, with today's plan arc and Continue, the tab's one teal action.
 * Once nothing is left to play: "All done today" with the full arc and no button.
 */
@Composable
fun UpNextCard(
    lines: List<ExerciseLine>,
    next: ExerciseLine?,
    onPlay: (ExerciseLine) -> Unit,
) {
    val done = lines.count { it.doneToday }
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (next != null) {
                Thumb(next.item.exerciseKey, 64.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(next.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Up next", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
                    Spacer(Modifier.height(2.dp))
                    Counts(next.item.reps, next.bestScore)
                }
            } else {
                val (title, line) = nothingToPlayLines(lines)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    Text(line, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
                }
            }
            // A plan without any game has nothing to count: no arc.
            if (lines.any { it.hasGame }) {
                Spacer(Modifier.width(8.dp))
                PlanArc(lines.size, done, diameter = 84.dp, stroke = 10.dp) {
                    Reading("$done", "/${lines.size}", ArcCount, Kin.Good, unitStyle = ArcUnit, unitColor = Kin.Muted)
                }
            }
        }
        if (next != null) {
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Continue", { onPlay(next) }, icon = KinIcons.Play)
        }
    }
}

/**
 * The plan's exercises as one grouped list: a row each, hairlines between them, the next one
 * outlined in teal. [locked]: a plan waiting for approval, nothing to tap. A row without a game
 * opens its steps under it ([openSteps] is that item's id).
 */
@Composable
fun ExerciseList(
    lines: List<ExerciseLine>,
    next: ExerciseLine?,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    openSteps: String? = null,
    onRow: ((ExerciseLine) -> Unit)? = null,
) {
    KCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(6.dp)) {
        lines.forEachIndexed { i, line ->
            val state = rowState(line, next, locked)
            if (i > 0) {
                // No hairline against the outlined row: the outline already separates it.
                val outlined = state == RowState.NEXT || rowState(lines[i - 1], next, locked) == RowState.NEXT
                HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = if (outlined) Color.Transparent else Kin.Hairline)
            }
            ExerciseRow(line, state, onClick = if (locked || onRow == null) null else ({ onRow(line) }))
            if (state == RowState.NO_GAME && openSteps == line.item.id) Steps(line)
        }
    }
}

@Composable
private fun ExerciseRow(
    line: ExerciseLine,
    state: RowState,
    onClick: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(14.dp)
    val description = exerciseRowDescription(line, state)
    // At large text the chip moves under the counts, so the name keeps its room.
    val stacked = LocalDensity.current.fontScale > 1.3f
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (state == RowState.NEXT) Modifier.border(2.dp, Kin.Accent, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Row(Modifier.clearAndSetSemantics {}.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(line.item.exerciseKey, 52.dp, locked = state == RowState.WAITING)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(line.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Counts(line.item.reps, line.bestScore, showBest = line.hasGame)
                if (stacked && state != RowState.TO_DO) {
                    Spacer(Modifier.height(6.dp))
                    RowEnd(state)
                }
            }
            if (!stacked || state == RowState.TO_DO) {
                Spacer(Modifier.width(8.dp))
                RowEnd(state)
            }
        }
    }
}

/** A row's state at its end: a chip with an icon and a word, or the chevron of an exercise to do. */
@Composable
private fun RowEnd(state: RowState) {
    when (state) {
        RowState.DONE -> Pill("Done", tone = Tone.GOOD)
        RowState.NEXT -> Pill("Next", tone = Tone.INFO, icon = KinIcons.Play)
        RowState.TO_DO -> Icon(KinIcons.Chevron, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(22.dp))
        RowState.NO_GAME -> Pill("Steps", icon = KinIcons.Info)
        RowState.WAITING -> Pill("Waiting", tone = Tone.WARN, icon = KinIcons.Clock)
    }
}

/** An exercise without a game: the physiotherapist's own words and the helper's safety steps. */
@Composable
private fun Steps(line: ExerciseLine) {
    val item = line.item
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("No game in the app: follow these steps.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        if (item.resistanceNote.isNotBlank()) {
            Text("Resistance (your physiotherapist applies it): ${item.resistanceNote}", style = MaterialTheme.typography.bodyMedium, color = Kin.Warn)
        }
        CaregiverInstructions(item.assistanceMode, item.caregiverInstructions)
    }
}

/**
 * "Warm up & check": the apple warm-up and the shoulder and elbow checks as three small picture
 * tiles, each check with its last grade (ink once confirmed, pencil while estimated). At large
 * text they stack as rows.
 */
@Composable
fun WarmUpAndChecks(
    shoulder: TestResult?,
    elbow: TestResult?,
    onWarmUp: () -> Unit,
    onCheck: (Movement) -> Unit,
) {
    val stacked = LocalDensity.current.fontScale > 1.3f
    val tiles: List<@Composable (Modifier) -> Unit> =
        listOf(
            { m -> SmallTile("apple_trace", "Warm-up", "Warm-up: draw the apple. Practice, never saved.", m, stacked, onWarmUp) },
            { m -> ArmCheckTile(Movement.SHOULDER_ABDUCTION, "Shoulder", shoulder, m, stacked) { onCheck(Movement.SHOULDER_ABDUCTION) } },
            { m -> ArmCheckTile(Movement.ELBOW_FLEXION, "Elbow", elbow, m, stacked) { onCheck(Movement.ELBOW_FLEXION) } },
        )
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { tiles.forEach { it(Modifier.fillMaxWidth()) } }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            tiles.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** One arm check: its picture, its name and the last test's grade badge (a dash before any test). */
@Composable
private fun ArmCheckTile(
    movement: Movement,
    title: String,
    last: TestResult?,
    modifier: Modifier,
    stacked: Boolean,
    onClick: () -> Unit,
) {
    val grade =
        when {
            last == null -> "not measured yet"
            last.confirmed -> "last grade ${printedGrade(last.label)}, confirmed by your physio, ${shortDate(last.day)}"
            else -> "last grade ${last.label}, an estimate, ${shortDate(last.day)}"
        }
    SmallTile(movement.key, title, "Check the ${title.lowercase(Locale.ROOT)}: $grade", modifier, stacked, onClick) {
        GradeBadge(last?.grade, label = last?.label?.let(::printedGrade), provisional = last?.confirmed == false, size = 34)
    }
}

/** A small picture tile: the picture over the name (beside it at large text), an optional [badge] in the corner. */
@Composable
private fun SmallTile(
    key: String,
    title: String,
    description: String,
    modifier: Modifier,
    stacked: Boolean,
    onClick: () -> Unit,
    badge: (@Composable () -> Unit)? = null,
) {
    KCard(modifier.semantics { contentDescription = description }, onClick = onClick, contentPadding = PaddingValues(8.dp)) {
        if (stacked) {
            Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                ExercisePictogram(key, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                badge?.invoke()
            }
        } else {
            Column(Modifier.clearAndSetSemantics {}) {
                Box {
                    ExercisePictogram(key, Modifier.fillMaxWidth().height(64.dp))
                    if (badge != null) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { badge() }
                }
                Spacer(Modifier.height(6.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
            }
        }
    }
}

/** "Earlier plans" with their number: one row that shows or hides them. */
@Composable
fun EarlierPlansRow(
    count: Int,
    open: Boolean,
    onToggle: () -> Unit,
) {
    KCard(
        Modifier.fillMaxWidth().semantics { stateDescription = if (open) "Shown" else "Hidden" },
        onClick = onToggle,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(KinIcons.History, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text("Earlier plans", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("$count", style = KinType.count, color = Kin.Muted)
            Spacer(Modifier.width(8.dp))
            Icon(KinIcons.Chevron, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(22.dp).rotate(if (open) 90f else 0f))
        }
    }
}

/**
 * Why nothing can be played (see [planStatusLines]): a waiting plan with a lock, the
 * physiotherapist's decision and note, an ended plan or none. [onCheckArm] adds "Check my arm",
 * the screen's one teal action, when a new plan needs an arm check first.
 */
@Composable
fun PlanStatusCard(
    state: PlanState,
    canAsk: Boolean,
    zone: ZoneId,
    waiting: Boolean = false,
    onCheckArm: (() -> Unit)? = null,
) {
    val (title, line) = planStatusLines(state, canAsk, zone, waiting) ?: return
    KCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(line, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            }
            if (state is PlanState.Pending) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(52.dp).background(Kin.palette.tinted(Kin.Warn), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(KinIcons.Lock, contentDescription = null, tint = Kin.Warn, modifier = Modifier.size(26.dp))
                }
            }
        }
        if (onCheckArm != null) {
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Check my arm", onCheckArm, icon = KinIcons.Test)
        }
    }
}
