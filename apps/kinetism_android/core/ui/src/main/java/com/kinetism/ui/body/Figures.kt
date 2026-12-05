package com.kinetism.ui.body

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Pt
import com.kinetism.ui.theme.Kin
import kotlin.math.cos
import kotlin.math.sin

private fun DrawScope.bone(
    a: Offset,
    b: Offset,
    width: Float,
    color: Color,
) {
    drawLine(color, a, b, strokeWidth = width, cap = StrokeCap.Round)
}

/**
 * Front (mirror) view of the patient with the measured arm from the live pose
 * (desktop `figures::measure_figure`). [elbow] and [hand] are in arm lengths from
 * the shoulder, x to the patient's side, y up; null shows the arm at rest.
 */
@Composable
fun ArmFigure(
    side: Side,
    elbow: Pt?,
    hand: Pt?,
    elevationDeg: Double?,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    showArc: Boolean = true,
) {
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette
    val description = elevationDeg?.let { "Live ${side.label.lowercase()} arm, ${it.toInt()} degrees from the side" } ?: "Arm figure, waiting for sensor data"
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
        drawRoundRect(palette.raised, cornerRadius = CornerRadius(14.dp.toPx()))
        val unit = minOf(size.height, size.width * 0.9f) * 0.36f
        val s = side.sign.toFloat()
        val cx = size.width / 2f
        val shoulder = Offset(cx + s * unit * 0.32f, size.height * 0.34f)
        val other = Offset(cx - s * unit * 0.32f, shoulder.y)
        val neck = Offset(cx, shoulder.y - unit * 0.08f)
        val hipY = shoulder.y + unit * 1.15f
        drawCircle(palette.body, radius = unit * 0.2f, center = Offset(neck.x, neck.y - unit * 0.28f))
        val torso =
            Path().apply {
                moveTo(other.x, other.y)
                lineTo(shoulder.x, shoulder.y)
                lineTo(cx + s * unit * 0.24f, hipY)
                lineTo(cx - s * unit * 0.24f, hipY)
                close()
            }
        drawPath(torso, palette.body)
        bone(other, Offset(other.x, other.y + unit * 0.55f), unit * 0.11f, palette.body)
        bone(Offset(other.x, other.y + unit * 0.55f), Offset(other.x, other.y + unit), unit * 0.1f, palette.body)

        fun toScreen(p: Pt) = Offset(shoulder.x + p.x.toFloat() * unit, shoulder.y - p.y.toFloat() * unit)
        val e = elbow?.let(::toScreen) ?: Offset(shoulder.x, shoulder.y + unit * 0.55f)
        val h = hand?.let(::toScreen) ?: Offset(shoulder.x, shoulder.y + unit)
        if (showArc && elevationDeg != null) {
            val radius = unit * 0.45f
            val sweep = Math.toRadians(elevationDeg).toFloat()
            val arc = Path()
            for (i in 0..32) {
                val a = sweep * i / 32f
                val p = Offset(shoulder.x + s * sin(a) * radius, shoulder.y + cos(a) * radius)
                if (i == 0) arc.moveTo(p.x, p.y) else arc.lineTo(p.x, p.y)
            }
            drawPath(arc, palette.primary, style = Stroke(3.dp.toPx()))
            val mid = sweep * 0.5f
            val text = measurer.measure("${elevationDeg.toInt()}°", TextStyle(color = palette.primary, fontSize = 18.sp))
            val at = Offset(shoulder.x + s * sin(mid) * radius * 1.35f, shoulder.y + cos(mid) * radius * 1.35f)
            drawText(text, topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f))
        }
        bone(shoulder, e, unit * 0.12f, palette.primary)
        bone(e, h, unit * 0.11f, lerp(palette.primary, palette.text, 0.35f))
        drawCircle(palette.text, radius = unit * 0.075f, center = h)
        val caption = measurer.measure("${side.label} arm · mirror view", TextStyle(color = palette.faint, fontSize = 12.sp))
        drawText(caption, topLeft = Offset(size.width - caption.size.width - 10.dp.toPx(), 8.dp.toPx()))
    }
}

/** Calibration pose illustration, side view: step 1 arm relaxed at side, step 2 arm forward. */
@Composable
fun CalibrationPose(
    step: Int,
    active: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
) {
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette
    val label = if (step == 1) "1  Arm relaxed at side" else "2  Arm forward, elbow straight"
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = "Calibration pose $label" }) {
        drawRoundRect(palette.raised, cornerRadius = CornerRadius(14.dp.toPx()))
        val color = if (active) palette.primary else palette.faint
        val u = size.height * 0.22f
        val c = Offset(size.width / 2f - u * 0.3f, size.height * 0.3f)
        drawCircle(palette.body, radius = u * 0.32f, center = Offset(c.x, c.y - u * 0.55f))
        bone(c, Offset(c.x, c.y + u * 1.6f), u * 0.28f, palette.body)
        bone(Offset(c.x, c.y + u * 1.6f), Offset(c.x + u, c.y + u * 1.6f), u * 0.22f, palette.body)
        bone(Offset(c.x + u, c.y + u * 1.6f), Offset(c.x + u, c.y + u * 2.5f), u * 0.2f, palette.body)
        val (elbow, hand) =
            if (step == 1) {
                Offset(c.x, c.y + u * 0.95f) to Offset(c.x, c.y + u * 1.8f)
            } else {
                val a = Math.toRadians(30.0).toFloat()
                val dir = Offset(cos(a), sin(a))
                (c + dir * (u * 0.95f)) to (c + dir * (u * 1.85f))
            }
        bone(c, elbow, u * 0.22f, color)
        bone(elbow, hand, u * 0.2f, color)
        val text = measurer.measure(label, TextStyle(color = color, fontSize = 13.sp))
        drawText(text, topLeft = Offset(10.dp.toPx(), 8.dp.toPx()))
    }
}
