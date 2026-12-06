package com.kinetism.app.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.app.ui.patient.CaregiverInstructions
import com.kinetism.ui.body.ExercisePictogram
import com.kinetism.ui.body.MoveFrame
import com.kinetism.ui.body.hasMoveFrames
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import com.kinetism.ui.theme.LocalKinPalette
import com.kinetism.ui.theme.Palettes
import java.util.Locale

/*
 * The exercise screen before a round (DESIGN.md "Exercise screen"): the picture on the game's
 * scene colour with the plan's dots, the move in a few words, reps, best and rounds played, "How
 * to move" in three stills and the last rounds as bars. How it works and the helper's steps sit
 * behind the info button; the sensor, the calibration, the stop line and Start follow.
 */

/**
 * The exercise's picture on the scene colour, dark in every appearance like the game it opens,
 * with a dot per exercise of today's plan ([position]: this one's number and the plan's size),
 * then the move in a few words.
 */
@Composable
internal fun ExerciseHero(
    key: String,
    cue: String,
    position: Pair<Int, Int>?,
) {
    Box(Modifier.fillMaxWidth().height(208.dp).background(SCENE_BACKGROUND, RoundedCornerShape(24.dp)), contentAlignment = Alignment.TopCenter) {
        CompositionLocalProvider(LocalKinPalette provides Palettes.Dark) {
            ExercisePictogram(key, Modifier.padding(top = 10.dp).size(168.dp), well = null)
        }
        if (position != null) {
            val (index, total) = position
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .clearAndSetSemantics { contentDescription = "Exercise $index of $total in today's plan" },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (i in 1..total) {
                    val current = i == index
                    Box(
                        Modifier
                            .size(width = if (current) 18.dp else 7.dp, height = 7.dp)
                            .background(if (current) Palettes.Dark.primary else Color.White.copy(alpha = 0.3f), RoundedCornerShape(50)),
                    )
                }
            }
        }
    }
    Text(cue, style = MaterialTheme.typography.titleMedium)
}

/** Reps (or rounds, or apples) of this round, then, for a plan exercise, the best score and the rounds played. */
@Composable
internal fun ExerciseFacts(
    spec: RoundSpec,
    stats: RoundStats?,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val noun = repNoun(spec.level).replaceFirstChar { it.titlecase(Locale.ROOT) }
        Fact(KinIcons.Again, Kin.Muted, noun, "${spec.reps}", null, Modifier.weight(1f).fillMaxHeight())
        if (stats != null) {
            val best = stats.best
            Fact(
                KinIcons.Star,
                Kin.Star,
                "Best",
                best?.let { String.format(Locale.ROOT, "%.0f", it) } ?: "–",
                if (best != null) "%" else null,
                Modifier.weight(1f).fillMaxHeight(),
            )
            Fact(KinIcons.Rounds, Kin.Muted, "Played", "${stats.rounds}", null, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Fact(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String,
    unit: String?,
    modifier: Modifier,
) {
    KCard(modifier.clearAndSetSemantics { contentDescription = "$label: $value${unit.orEmpty()}" }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = Kin.Muted, maxLines = 1)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = KinType.metricSmall, color = Kin.Text)
            if (unit != null) Text(unit, style = KinType.count.copy(fontSize = 16.sp), color = Kin.Muted, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

/** "How to move": three numbered stills of the move (start, end, the way back) with a word under each. */
@Composable
internal fun HowToMove(
    key: String,
    steps: List<String>,
) {
    if (steps.size != MOVE_FRAMES.size || !hasMoveFrames(key)) return
    SectionHeader("How to move")
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clearAndSetSemantics { contentDescription = "How to move: " + steps.mapIndexed { i, step -> "${i + 1}, $step" }.joinToString("; ") },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MOVE_FRAMES.forEachIndexed { i, frame ->
            KCard(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(6.dp)) {
                ExercisePictogram(key, Modifier.fillMaxWidth().aspectRatio(1f), frame = frame)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).background(Kin.palette.tinted(Kin.Accent), CircleShape), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = KinType.count.copy(fontSize = 13.sp, lineHeight = 14.sp), color = Kin.Accent)
                    }
                    Spacer(Modifier.width(5.dp))
                    Text(steps[i], style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private val MOVE_FRAMES = listOf(MoveFrame.START, MoveFrame.END, MoveFrame.BACK)

/** "Last rounds": the newest scores as `plan` bars (saved rounds), oldest first, the best with a star. */
@Composable
internal fun LastRounds(scores: List<Double>) {
    if (scores.isEmpty()) return
    val best = scores.max()
    val bestIndex = scores.indexOfLast { it == best }
    val words = scores.joinToString(", ") { String.format(Locale.ROOT, "%.0f", it) }
    SectionHeader("Last rounds")
    KCard(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "Last ${scores.size} rounds, percent: $words. Best ${String.format(Locale.ROOT, "%.0f", best)}."
        },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(104.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            scores.forEachIndexed { i, score ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (i == bestIndex) {
                            Icon(KinIcons.Star, contentDescription = null, tint = Kin.Star, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(2.dp))
                        }
                        Text(
                            String.format(Locale.ROOT, "%.0f", score),
                            style = KinType.count.copy(fontSize = 16.sp, lineHeight = 18.sp),
                            color = if (i == bestIndex) Kin.Text else Kin.Muted,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val fraction = (score / 100.0).coerceIn(0.0, 1.0).toFloat()
                    Box(Modifier.fillMaxWidth().height(10.dp + 54.dp * fraction).background(Kin.Good, RoundedCornerShape(8.dp)))
                }
            }
        }
    }
}

/** Behind the info button: how the exercise works in full, then the helper's steps for its assistance. */
@Composable
internal fun HowItWorks(spec: RoundSpec) {
    KCard(Modifier.fillMaxWidth()) {
        TileHeader("How it works", KinIcons.Info, Kin.Accent)
        Spacer(Modifier.height(6.dp))
        Text(spec.level.description, style = MaterialTheme.typography.bodyMedium)
        val item = spec.item ?: return@KCard
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Kin.Hairline)
        Spacer(Modifier.height(12.dp))
        TileHeader("For the helper", KinIcons.Patients, Kin.Muted)
        Spacer(Modifier.height(6.dp))
        CaregiverInstructions(item.assistanceMode, item.caregiverInstructions)
    }
}
