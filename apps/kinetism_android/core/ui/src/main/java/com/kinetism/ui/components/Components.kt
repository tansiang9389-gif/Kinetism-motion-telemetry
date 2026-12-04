package com.kinetism.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kinetism.ui.theme.Kin

/** Rounded surface card used for every content block. */
@Composable
fun KCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = Kin.Surface, contentColor = Kin.Text)
    val border = if (highlight) BorderStroke(1.5.dp, Kin.Accent.copy(alpha = 0.7f)) else BorderStroke(1.dp, Kin.SurfaceHi)
    val shape = RoundedCornerShape(18.dp)
    val inner: @Composable ColumnScope.() -> Unit = { Column(Modifier.padding(contentPadding), content = content) }
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, border = border, content = inner)
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, border = border, content = inner)
    }
}

/** Upper-case label + large value, as in the original motion dashboard tiles. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    caption: String? = null,
    accent: Color? = null,
) {
    val glow = accent?.let { Brush.linearGradient(listOf(it.copy(alpha = 0.16f), Kin.Surface)) }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Kin.Surface,
        border = BorderStroke(1.dp, (accent ?: Kin.SurfaceHi).copy(alpha = if (accent != null) 0.5f else 1f)),
    ) {
        Column(
            Modifier
                .then(if (glow != null) Modifier.background(glow) else Modifier)
                .padding(16.dp),
        ) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = Kin.Muted)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.headlineMedium, color = accent ?: Kin.Text, fontWeight = FontWeight.Bold)
                if (unit != null) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, style = MaterialTheme.typography.titleMedium, color = Kin.Muted, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (eyebrow != null) Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelMedium, color = Kin.Muted)
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        action?.invoke(this)
    }
}

/** Primary action: full width, 56 dp tall, easy to hit for an older caregiver. */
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
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Kin.Accent, contentColor = Kin.Deep),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = Kin.Deep, strokeWidth = 2.5.dp)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Kin.Accent.copy(alpha = if (enabled) 0.6f else 0.25f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Kin.Accent),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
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

enum class Tone(
    val color: Color,
) {
    INFO(Kin.Accent),
    WARN(Kin.Warn),
    ERROR(Kin.Error),
    GOOD(Kin.Good),
    NEUTRAL(Kin.Muted),
}

/** Small rounded label (status, sync, grade source). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        shape = RoundedCornerShape(50),
        color = tone.color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tone.color.copy(alpha = 0.45f)),
    ) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = tone.color, style = MaterialTheme.typography.labelSmall)
    }
}

/** Full-width message strip (offline, demo, warnings, errors). */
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
        color = tone.color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tone.color.copy(alpha = 0.4f)),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (tone == Tone.WARN || tone == Tone.ERROR) Icons.Filled.Warning else Icons.Filled.Info,
                contentDescription = null,
                tint = tone.color,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Kin.Text)
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) { Text(actionLabel, color = tone.color, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

/** Coloured circle with the MMT grade (and +/-), or a dash when there is none. */
@Composable
fun GradeBadge(
    grade: Int?,
    modifier: Modifier = Modifier,
    label: String? = null,
    provisional: Boolean = false,
    size: Int = 52,
) {
    val color = grade?.let(Kin::gradeColor) ?: Kin.NoData
    Box(
        modifier
            .size(size.dp)
            .background(if (provisional) Color.Transparent else color, CircleShape)
            .then(if (provisional) Modifier.background(color.copy(alpha = 0.18f), CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label ?: grade?.toString() ?: "–",
            color = if (provisional) color else Kin.Deep,
            style = if (size >= 48) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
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
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}
