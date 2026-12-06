package com.kinetism.app.ui.session

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.Source
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.Tone
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin

fun StatusLevel.tone(): Tone = when (this) {
    StatusLevel.IDLE -> Tone.NEUTRAL
    StatusLevel.BUSY -> Tone.INFO
    StatusLevel.LIVE -> Tone.GOOD
    StatusLevel.SIMULATED -> Tone.INFO
    StatusLevel.WARN -> Tone.WARN
    StatusLevel.ERROR -> Tone.ERROR
}

private fun StatusLevel.label(): String = when (this) {
    StatusLevel.IDLE -> "Not connected"
    StatusLevel.BUSY -> "Connecting"
    StatusLevel.LIVE -> "Live"
    StatusLevel.SIMULATED -> "Simulator"
    StatusLevel.WARN -> "Check sensor"
    StatusLevel.ERROR -> "Error"
}

/**
 * The sensor link at a glance: state, facts (rate, packets, which IMUs report, Wi-Fi battery
 * and board) and, when [showHints], what to do about a problem.
 */
@Composable
fun SensorStatusCard(
    status: SensorStatus,
    modifier: Modifier = Modifier,
    showHints: Boolean = true,
    onClick: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    KCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(status.title, style = MaterialTheme.typography.titleMedium)
                Text("Arm sensor", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
            }
            Spacer(Modifier.width(8.dp))
            if (status.level == StatusLevel.BUSY) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Kin.Accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Pill(status.level.label(), tone = status.level.tone())
        }
        if (status.details.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            for (line in status.details) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
            }
        }
        if (showHints && status.hints.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (hint in status.hints) {
                    Text(hint, style = MaterialTheme.typography.bodyMedium, color = if (status.level == StatusLevel.ERROR) Kin.Error else Kin.Warn)
                }
            }
        }
        if (footer != null) {
            Spacer(Modifier.height(10.dp))
            footer()
        }
    }
}

/**
 * Where the straps go, front (mirror) view of the measured arm: sensor A on the outside of the
 * upper arm midway between shoulder and elbow; sensor B on the back of the forearm near the
 * wrist (drawn dashed: it sits on the far side). The Wi-Fi sensor is the upper-arm one only.
 */
@Composable
fun StrapGuide(
    wifi: Boolean,
    side: Side,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SensorMap(wifi, side)
        if (wifi) {
            GuideLine("W", "Wi-Fi sensor: outside of the upper arm, midway between shoulder and elbow. It has one IMU: shoulder abduction and the games work; elbow flexion needs the Bluetooth pair.")
        } else {
            GuideLine("A", "Upper-arm sensor (Physio_A): outside of the upper arm, midway between shoulder and elbow.")
            GuideLine("B", "Forearm sensor: back of the forearm, near the wrist.")
        }
        Text(
            "A caregiver can help. Straps should be snug, not tight. Seat the patient upright. Recalibrate whenever the straps move.",
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Muted,
        )
    }
}

/**
 * The arm with its sensors where they are strapped: A (W for the Wi-Fi sensor) on the upper arm,
 * B on the back of the forearm, dashed because it sits on the far side. [upper] and [forearm]
 * say whether each one reports: reporting sensors get a tick, a silent one turns to the
 * attention colour; null is not known yet (no data).
 */
@Composable
fun SensorMap(
    wifi: Boolean,
    side: Side,
    modifier: Modifier = Modifier,
    upper: Boolean? = null,
    forearm: Boolean? = null,
    height: Dp = 220.dp,
) {
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette

    fun state(reports: Boolean?) = when (reports) {
        true -> " (reporting)"
        false -> " (not reporting)"
        null -> ""
    }
    val description =
        if (wifi) {
            "Sensor map: the Wi-Fi sensor on the outside of the upper arm, midway between shoulder and elbow${state(upper)}."
        } else {
            "Sensor map: sensor A on the outside of the upper arm, midway between shoulder and elbow${state(upper)}; " +
                "sensor B on the back of the forearm, near the wrist${state(forearm)}."
        }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description },
    ) {
        drawRoundRect(palette.raised, cornerRadius = CornerRadius(14.dp.toPx()))
        val u = size.height * 0.2f
        val s = side.sign.toFloat()
        val cx = size.width / 2f
        val shoulderY = size.height * 0.3f
        drawCircle(palette.body, radius = u * 0.38f, center = Offset(cx, shoulderY - u * 0.72f))
        val torso =
            Path().apply {
                moveTo(cx - u * 0.8f, shoulderY)
                lineTo(cx + u * 0.8f, shoulderY)
                lineTo(cx + u * 0.58f, shoulderY + u * 2.7f)
                lineTo(cx - u * 0.58f, shoulderY + u * 2.7f)
                close()
            }
        drawPath(torso, palette.body)
        // The other arm, at rest.
        val otherShoulder = Offset(cx - s * u * 0.92f, shoulderY + u * 0.12f)
        val otherElbow = Offset(otherShoulder.x - s * u * 0.2f, shoulderY + u * 1.45f)
        limb(otherShoulder, otherElbow, u * 0.32f, palette.body)
        limb(otherElbow, Offset(otherElbow.x - s * u * 0.1f, shoulderY + u * 2.6f), u * 0.27f, palette.body)
        // The measured arm.
        val armColor = palette.body
        val shoulder = Offset(cx + s * u * 0.92f, shoulderY + u * 0.12f)
        val elbow = Offset(shoulder.x + s * u * 0.2f, shoulderY + u * 1.45f)
        val wrist = Offset(elbow.x + s * u * 0.1f, shoulderY + u * 2.6f)
        limb(shoulder, elbow, u * 0.34f, armColor)
        limb(elbow, wrist, u * 0.29f, armColor)
        drawCircle(armColor, radius = u * 0.17f, center = Offset(wrist.x, wrist.y + u * 0.18f))

        val letter = TextStyle(color = palette.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        val a = Offset((shoulder.x + elbow.x) / 2f + s * u * 0.2f, (shoulder.y + elbow.y) / 2f)
        val aBox = Size(u * 0.42f, u * 0.56f)
        if (upper == false) {
            sensor(a, aBox, palette.attention, dashed = true, strap = palette.faint, well = palette.raised)
        } else {
            sensor(a, aBox, palette.primary, dashed = false, strap = palette.faint, well = palette.raised)
        }
        val aText = measurer.measure(if (wifi) "W" else "A", if (upper == false) letter.copy(color = palette.attention) else letter)
        drawText(aText, topLeft = a - Offset(aText.size.width / 2f, aText.size.height / 2f))
        if (upper == true) tick(a + Offset(s * (aBox.width / 2f + u * 0.26f), -aBox.height / 2f), u * 0.2f, palette.plan, palette.canvas)
        if (!wifi) {
            val b = Offset(elbow.x + (wrist.x - elbow.x) * 0.8f + s * u * 0.16f, elbow.y + (wrist.y - elbow.y) * 0.8f)
            val bBox = Size(u * 0.4f, u * 0.5f)
            val bColor = if (forearm == false) palette.attention else palette.primary
            sensor(b, bBox, bColor, dashed = true, strap = palette.faint, well = palette.raised)
            val bText = measurer.measure("B", letter.copy(color = bColor))
            drawText(bText, topLeft = b - Offset(bText.size.width / 2f, bText.size.height / 2f))
            if (forearm == true) tick(b + Offset(s * (bBox.width / 2f + u * 0.26f), -bBox.height / 2f), u * 0.2f, palette.plan, palette.canvas)
        }
    }
}

/** A small filled circle with a tick: this sensor reports. */
private fun DrawScope.tick(
    center: Offset,
    radius: Float,
    fill: Color,
    mark: Color,
) {
    drawCircle(fill, radius, center)
    val path =
        Path().apply {
            moveTo(center.x - radius * 0.5f, center.y + radius * 0.02f)
            lineTo(center.x - radius * 0.12f, center.y + radius * 0.4f)
            lineTo(center.x + radius * 0.52f, center.y - radius * 0.34f)
        }
    drawPath(path, mark, style = Stroke(radius * 0.28f, cap = StrokeCap.Round))
}

/**
 * The sensor link in one tappable line (it opens the sensor screen): a dot in the state's colour,
 * the sensor and its rate, and A and B with a tick (or the attention mark) once data arrives. A
 * problem's hint follows as a banner.
 */
@Composable
fun SensorLine(
    status: SensorStatus,
    source: Source,
    stats: LinkStats,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tone = status.level.tone()
    val marks =
        when {
            stats.packets == 0L && source != Source.SIMULATOR -> emptyList()
            source == Source.WIFI -> listOf("W" to stats.upperPresent)
            source == Source.SIMULATOR -> listOf("A" to true, "B" to true)
            else -> listOf("A" to stats.upperPresent, "B" to stats.forearmPresent)
        }
    val spoken =
        buildString {
            append("Sensor: ${status.title}, ${status.level.label().lowercase()}")
            for ((name, ok) in marks) append(if (ok) ". $name reports" else ". $name not reporting")
        }
    KCard(modifier.fillMaxWidth().semantics { contentDescription = spoken }, onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            if (status.level == StatusLevel.BUSY) {
                CircularProgressIndicator(Modifier.size(14.dp), color = Kin.Accent, strokeWidth = 2.dp)
            } else {
                Box(Modifier.size(12.dp).background(tone.color, CircleShape))
            }
            Spacer(Modifier.width(10.dp))
            Text(status.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            for ((name, ok) in marks) {
                Spacer(Modifier.width(10.dp))
                Text(name, style = MaterialTheme.typography.titleSmall, color = Kin.Muted)
                Icon(if (ok) KinIcons.Check else KinIcons.Attention, contentDescription = null, tint = if (ok) Kin.Good else Kin.Warn, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            if (status.level == StatusLevel.IDLE || status.level == StatusLevel.ERROR) {
                Pill("Connect", tone = Tone.INFO, icon = KinIcons.Sensor)
            } else {
                Icon(KinIcons.Chevron, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(20.dp))
            }
        }
    }
    if ((status.level == StatusLevel.WARN || status.level == StatusLevel.ERROR) && status.hints.isNotEmpty()) {
        Banner(status.hints.joinToString(" "), tone = if (status.level == StatusLevel.ERROR) Tone.ERROR else Tone.WARN)
    }
}

@Composable
private fun GuideLine(
    letter: String,
    text: String,
) {
    Row {
        Text(letter, style = MaterialTheme.typography.titleSmall, color = Kin.Accent, modifier = Modifier.width(24.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

private fun DrawScope.limb(
    a: Offset,
    b: Offset,
    width: Float,
    color: Color,
) {
    drawLine(color, a, b, strokeWidth = width, cap = StrokeCap.Round)
}

private fun DrawScope.sensor(
    center: Offset,
    box: Size,
    color: Color,
    dashed: Boolean,
    strap: Color,
    well: Color,
) {
    val topLeft = center - Offset(box.width / 2f, box.height / 2f)
    val radius = CornerRadius(4.dp.toPx())
    // The strap around the arm, under the sensor.
    drawLine(strap, Offset(topLeft.x - box.width * 0.6f, center.y), Offset(topLeft.x + box.width * 1.6f, center.y), strokeWidth = 2.dp.toPx())
    if (dashed) {
        drawRoundRect(well, topLeft, box, radius)
        drawRoundRect(color.copy(alpha = 0.18f), topLeft, box, radius)
        drawRoundRect(color, topLeft, box, radius, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
    } else {
        drawRoundRect(color, topLeft, box, radius)
    }
}
