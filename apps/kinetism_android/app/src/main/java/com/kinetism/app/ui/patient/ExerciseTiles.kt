package com.kinetism.app.ui.patient

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kinetism.app.ui.progress.printedGrade
import com.kinetism.app.ui.progress.shortDate
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.plans.PlanStatus
import com.kinetism.ui.body.ExercisePictogram
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.RoundIconButton
import com.kinetism.ui.components.SegmentBar
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import java.time.LocalDate
import java.util.Locale

/*
 * The Exercises tab in pictures (DESIGN.md "Exercise tile"): a tile per exercise of the plan
 * with its picture, reps, best score and the helper icon, the arm checks as tiles with their
 * last grade, and the caregiver's guide behind the info button.
 */

/** The plan's status in a word, in sentence case for its chip. */
fun PlanStatus.word(): String = when (this) {
    PlanStatus.APPROVED -> "Approved"
    PlanStatus.PENDING -> "Waiting for approval"
    PlanStatus.CHANGES_REQUESTED -> "Changes asked for"
    PlanStatus.REJECTED -> "Not approved"
    PlanStatus.EXPIRED -> "Ended"
}

/** The exercise the grid outlines in teal: the first one not done today that the app can play. */
fun nextToPlay(lines: List<ExerciseLine>): ExerciseLine? = lines.firstOrNull { !it.doneToday && it.hasGame }

/** What a screen reader says for an exercise tile, in place of the picture and the counts. */
fun exerciseTileDescription(
    line: ExerciseLine,
    next: Boolean,
    locked: Boolean,
): String = buildList {
    add(line.title)
    line.item.reps?.let { add("$it reps") }
    add(line.bestScore?.let { "best score ${String.format(Locale.ROOT, "%.0f", it)}%" } ?: "not played yet")
    if (line.item.caregiverRequired) add("with a helper")
    when {
        locked -> add("locked until your physiotherapist approves the plan")
        line.doneToday -> add("done today")
        !line.hasGame -> add("no game in the app: open the caregiver guide")
        next -> add("next")
    }
}.joinToString(", ")

/** The approved plan's chip, its end date and the button that opens the caregiver guide. */
@Composable
fun PlanHeader(
    status: PlanStatus,
    until: LocalDate?,
    guideOpen: Boolean,
    onToggleGuide: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Pill(status.word(), tone = status.tone())
        until?.let {
            Spacer(Modifier.width(10.dp))
            Text("till ${shortDate(it)}", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
        Spacer(Modifier.weight(1f))
        RoundIconButton(KinIcons.Info, if (guideOpen) "Hide the caregiver guide" else "Caregiver guide", onToggleGuide)
    }
}

/** "Today" with "2 of 4 done" over a segment per exercise. */
@Composable
fun TodayBar(
    done: Int,
    total: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            Text("$done of $total done", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
        SegmentBar(total, done, height = 10.dp, description = "$done of $total exercises done today")
    }
}

/** Tiles two to a row (one at large text sizes), each row as tall as its tallest tile. */
@Composable
fun <T> TileGrid(
    items: List<T>,
    tile: @Composable (item: T, modifier: Modifier) -> Unit,
) {
    val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (item in row) tile(item, Modifier.weight(1f).fillMaxHeight())
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * One exercise as a picture tile: the picture with a done tick (or a lock), the name, the reps,
 * the best score by a star and the helper icon when a caregiver is needed. [next] has the teal
 * outline. Tapping plays it; [onClick] null makes it a picture only (a plan waiting for approval).
 */
@Composable
fun ExerciseTile(
    line: ExerciseLine,
    modifier: Modifier = Modifier,
    next: Boolean = false,
    locked: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val item = line.item
    val description = exerciseTileDescription(line, next, locked)
    KCard(
        modifier.semantics { contentDescription = description },
        onClick = onClick,
        highlight = next,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(Modifier.clearAndSetSemantics {}) {
            Box {
                ExercisePictogram(item.exerciseKey, Modifier.fillMaxWidth().height(92.dp), motion = if (locked) Kin.Faint else Kin.Accent)
                val badge = Modifier.align(Alignment.TopEnd).padding(6.dp)
                when {
                    locked -> CornerBadge(KinIcons.Lock, Kin.SurfaceHi, Kin.Muted, badge)
                    line.doneToday -> CornerBadge(KinIcons.Check, Kin.Good, Kin.Bg, badge)
                    !line.hasGame -> CornerBadge(KinIcons.Info, Kin.SurfaceHi, Kin.Muted, badge)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(line.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                item.reps?.let {
                    Text("$it×", style = KinType.count, color = Kin.Text)
                    Spacer(Modifier.width(10.dp))
                }
                Icon(KinIcons.Star, contentDescription = null, tint = Kin.Star, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text(
                    line.bestScore?.let { String.format(Locale.ROOT, "%.0f%%", it) } ?: "–",
                    style = KinType.count,
                    color = if (line.bestScore == null) Kin.Muted else Kin.Text,
                )
                Spacer(Modifier.weight(1f))
                if (item.caregiverRequired) Icon(KinIcons.Patients, contentDescription = null, tint = Kin.Warn, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun CornerBadge(
    icon: ImageVector,
    fill: Color,
    tint: Color,
    modifier: Modifier,
) {
    Box(modifier.size(26.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
    }
}

/** The warm-up as a slim tile: the apple, its name, a chevron. Practice only. */
@Composable
fun WarmUpTile(onPlay: () -> Unit) {
    KCard(
        Modifier.fillMaxWidth().semantics { contentDescription = "Warm-up: draw the apple. Practice, never saved." },
        onClick = onPlay,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            ExercisePictogram("apple_trace", Modifier.size(56.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Warm-up", style = MaterialTheme.typography.titleSmall)
                Text("Draw the apple", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
            }
            Icon(KinIcons.Chevron, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * One arm check as a tile: its picture, its name and the last test's grade in a badge, ink once
 * the physiotherapist confirmed it, pencil while it is the app's estimate, a dash before any test.
 */
@Composable
fun ArmCheckTile(
    movement: Movement,
    title: String,
    last: TestResult?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val grade =
        when {
            last == null -> "not measured yet"
            last.confirmed -> "last grade ${printedGrade(last.label)}, confirmed by your physio, ${shortDate(last.day)}"
            else -> "last grade ${last.label}, an estimate, ${shortDate(last.day)}"
        }
    KCard(
        modifier.semantics { contentDescription = "Check the ${title.lowercase(Locale.ROOT)}: $grade" },
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(Modifier.clearAndSetSemantics {}) {
            ExercisePictogram(movement.key, Modifier.fillMaxWidth().height(80.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                GradeBadge(last?.grade, label = last?.label?.let(::printedGrade), provisional = last?.confirmed == false, size = 40)
            }
        }
    }
}

/**
 * The caregiver's guide to the plan, behind the info button: per exercise its picture, the
 * assistance and reps, any resistance note, the physiotherapist's words and the safety steps.
 */
@Composable
fun CaregiverGuide(lines: List<ExerciseLine>) {
    KCard {
        TileHeader("For the caregiver", KinIcons.Patients, Kin.Warn)
        for (line in lines) {
            val item = line.item
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Kin.Hairline)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExercisePictogram(item.exerciseKey, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(line.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOfNotNull(line.modeLabel, item.reps?.let { "$it reps" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Kin.Muted,
                    )
                }
            }
            if (item.resistanceNote.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Resistance (your physiotherapist applies it): ${item.resistanceNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Warn,
                )
            }
            if (!line.hasGame) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "No game in the app yet: follow your physiotherapist's instructions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Muted,
                )
            }
            Spacer(Modifier.height(6.dp))
            CaregiverInstructions(item.assistanceMode, item.caregiverInstructions)
        }
    }
}
