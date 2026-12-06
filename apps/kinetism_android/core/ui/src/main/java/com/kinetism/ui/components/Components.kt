package com.kinetism.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType

private val TileShape = RoundedCornerShape(24.dp)
private val PillShape = RoundedCornerShape(50)

/** A tile: the one content block. Depth comes from the surface step, never a shadow or border. */
@Composable
fun KCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = Kin.Surface, contentColor = Kin.Text)
    val border = if (highlight) BorderStroke(2.dp, Kin.Accent) else null
    val inner: @Composable ColumnScope.() -> Unit = { Column(Modifier.padding(contentPadding), content = content) }
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = TileShape, colors = colors, border = border, content = inner)
    } else {
        Card(modifier = modifier, shape = TileShape, colors = colors, border = border, content = inner)
    }
}

/** A tile's title line (DESIGN.md): the icon in the colour of what the tile measures, then its name. */
@Composable
fun TileHeader(
    title: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = Kin.Text, modifier = Modifier.semantics { heading() })
    }
}

/** A data field name in caps and a big tabular number, in the colour of what it measures. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    caption: String? = null,
    accent: Color? = null,
) {
    Surface(modifier = modifier, shape = TileShape, color = Kin.Surface) {
        Column(Modifier.padding(16.dp)) {
            Text(label.uppercase(), style = KinType.label, color = Kin.Muted)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.displaySmall, color = accent ?: Kin.Text)
                if (unit != null) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, style = MaterialTheme.typography.titleMedium, color = accent ?: Kin.Muted, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
            if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
        }
    }
}

/**
 * A heading with an optional context line ([eyebrow]) under it, in sentence case: capitals are
 * harder to read with aphasia, and nothing sits above a heading.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (eyebrow != null) Text(eyebrow, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
        }
        action?.invoke(this)
    }
}

/** The one teal action: a full-width 64 dp pill. Disabled, it turns into a quiet raised pill. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp),
        shape = PillShape,
        colors =
        ButtonDefaults.buttonColors(
            containerColor = Kin.Accent,
            contentColor = Kin.OnPrimary,
            disabledContainerColor = Kin.SurfaceHi,
            disabledContentColor = Kin.Faint,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = Kin.Faint, strokeWidth = 2.5.dp)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** A raised pill for the second choice. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        shape = PillShape,
        colors =
        ButtonDefaults.buttonColors(
            containerColor = Kin.SurfaceHi,
            contentColor = Kin.Text,
            disabledContainerColor = Kin.SurfaceHi,
            disabledContentColor = Kin.Faint,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Kin.Accent,
) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

/** What a chip or banner means. Each carries a colour, an icon and, from the caller, a word. */
enum class Tone {
    /** Information, and the teal action colour. */
    INFO,

    /** Somebody needs to act (orange). */
    WARN,

    /** Stop: pain, errors (red). Never a low grade or a missed day. */
    ERROR,

    /** Done (plan green). */
    GOOD,
    NEUTRAL,

    /** Only estimated by the app: dashed, grey. */
    PENCIL,

    /** Confirmed by the physiotherapist (lavender). */
    INK,
    ;

    val color: Color
        @Composable @ReadOnlyComposable
        get() =
            when (this) {
                INFO -> Kin.Accent
                WARN -> Kin.Warn
                ERROR -> Kin.Error
                GOOD -> Kin.Good
                NEUTRAL -> Kin.Muted
                PENCIL -> Kin.Pencil
                INK -> Kin.Ink
            }

    val icon: ImageVector?
        get() =
            when (this) {
                INFO -> KinIcons.Info
                WARN -> KinIcons.Attention
                ERROR -> KinIcons.Stop
                GOOD -> KinIcons.Check
                NEUTRAL -> null
                PENCIL -> KinIcons.Pencil
                INK -> KinIcons.Check
            }
}

/** A dashed outline for anything drawn in pencil (estimates, practice). */
fun Modifier.dashedOutline(
    color: Color,
    width: Dp = 1.5.dp,
): Modifier = drawBehind {
    val stroke = width.toPx()
    drawRoundRect(
        color,
        topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
        size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius((size.height - stroke) / 2),
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/** A 32 dp chip: icon and word in the tone's colour on its tint (pencil: dashed outline). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    icon: ImageVector? = tone.icon,
) {
    val color = tone.color
    val background =
        when (tone) {
            Tone.PENCIL -> Color.Transparent
            Tone.NEUTRAL -> Kin.SurfaceHi
            // Opaque, so the text contrast is the same on the canvas, a tile or the 3D scene.
            else -> Kin.palette.tinted(color)
        }
    Row(
        modifier
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 32.dp)
            .background(background, PillShape)
            .then(if (tone == Tone.PENCIL) Modifier.dashedOutline(color) else Modifier)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelSmall)
    }
}

/** Full-width message strip (offline, demo, warnings, errors): icon, words, optional action. */
@Composable
fun Banner(
    text: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.INFO,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Kin.palette.tinted(tone.color),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(tone.icon ?: KinIcons.Info, contentDescription = null, tint = tone.color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Kin.Text)
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(actionLabel, color = tone.color, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * The MMT grade in a circle: ink (solid lavender) once the physiotherapist confirmed it, pencil
 * (dashed grey) while it is only the app's estimate, a dash when there is none.
 */
@Composable
fun GradeBadge(
    grade: Int?,
    modifier: Modifier = Modifier,
    label: String? = null,
    provisional: Boolean = false,
    size: Int = 52,
) {
    val text = label ?: grade?.toString() ?: "–"
    val style = if (size >= 48) KinType.metricSmall else KinType.metricSmall.copy(fontSize = 20.sp, lineHeight = 24.sp)
    val (fill, textColor) =
        when {
            grade == null -> Kin.SurfaceHi to Kin.Faint
            provisional -> Color.Transparent to Kin.Pencil
            else -> Kin.Ink to Kin.OnInk
        }
    Box(
        modifier
            .size(size.dp)
            .background(fill, CircleShape)
            .then(if (provisional && grade != null) Modifier.dashedOutline(Kin.Pencil, 2.dp) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = textColor, style = style)
    }
}

/**
 * Segments you can count: [done] of [total] filled ([doneColor]), the rest in the track colour.
 * Used for the day's plan, reps (tally) and steps. Straight, because curves only mean angles.
 */
@Composable
fun SegmentBar(
    total: Int,
    done: Int,
    modifier: Modifier = Modifier,
    height: Dp = 12.dp,
    gap: Dp = 6.dp,
    doneColor: Color = Kin.Good,
    todoColor: Color = Kin.Track,
    currentColor: Color? = null,
    description: String = "$done of $total done",
) {
    val n = total.coerceAtLeast(1)
    Row(
        modifier.fillMaxWidth().height(height).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        repeat(n) { i ->
            val color =
                when {
                    i < done -> doneColor
                    i == done && currentColor != null -> currentColor
                    else -> todoColor
                }
            Box(Modifier.weight(1f).fillMaxSize().background(color, PillShape))
        }
    }
}

/**
 * Where the user is in a short flow (Sensors, Calibrate, Live MMT): an icon per step on a
 * straight track with its word under it. Done steps are `plan` with a tick, the current one teal
 * on its tint, the rest faint; the track turns `plan` between done steps. [current] is 0-based.
 */
@Composable
fun StepBar(
    steps: List<String>,
    icons: List<ImageVector>,
    current: Int,
    modifier: Modifier = Modifier,
) {
    val palette = Kin.palette
    val n = steps.size.coerceAtLeast(1)
    Row(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "Step ${current + 1} of ${steps.size}: ${steps.getOrElse(current) { "" }}" }
            .drawBehind {
                val slot = size.width / n
                val y = 22.dp.toPx()
                val gap = 26.dp.toPx()
                for (i in 0 until n - 1) {
                    val from = slot * (i + 0.5f) + gap
                    val to = slot * (i + 1.5f) - gap
                    if (to > from) {
                        drawLine(
                            if (i < current) palette.plan else palette.track,
                            androidx.compose.ui.geometry.Offset(from, y),
                            androidx.compose.ui.geometry.Offset(to, y),
                            3.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                }
            },
    ) {
        steps.forEachIndexed { i, step ->
            val (fill, tint) =
                when {
                    i < current -> palette.plan to palette.canvas
                    i == current -> palette.tinted(palette.primary) to palette.primary
                    else -> palette.raised to palette.faint
                }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(fill, CircleShape)
                        .then(if (i == current) Modifier.border(2.dp, palette.primary, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (i < current) KinIcons.Check else icons.getOrElse(i) { KinIcons.Info }, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    step,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == current) palette.primary else palette.muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun LoadingBox(
    modifier: Modifier = Modifier,
    text: String? = null,
) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = Kin.Accent)
        if (text != null) {
            Spacer(Modifier.size(12.dp))
            Text(text, color = Kin.Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.size(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.size(16.dp))
            action()
        }
    }
}

/** Two-column key/value line inside cards. */
@Composable
fun KeyValue(
    key: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Kin.Text,
) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(key, Modifier.weight(1f), color = Kin.Muted, style = MaterialTheme.typography.bodyMedium)
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
}
