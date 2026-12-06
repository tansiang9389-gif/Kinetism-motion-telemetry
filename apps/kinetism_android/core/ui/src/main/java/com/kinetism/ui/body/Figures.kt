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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Calibration pose illustration, side view: step 1 arm relaxed at side, step 2 arm forward with
 * its angle from the hanging arm (about 60°) as a dashed arc. [caption] writes the pose in the
 * picture; small pose cards say it under the picture instead.
 */
@Composable
fun CalibrationPose(
    step: Int,
    active: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
    caption: Boolean = true,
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
        if (step == 2) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            val r = u * 1.25f
            val arc = Path()
            for (i in 0..24) {
                val a = Math.toRadians(60.0 * i / 24).toFloat()
                val p = Offset(c.x + sin(a) * r, c.y + cos(a) * r)
                if (i == 0) arc.moveTo(p.x, p.y) else arc.lineTo(p.x, p.y)
            }
            drawPath(arc, color, style = Stroke(2.dp.toPx(), pathEffect = dash))
        }
        bone(c, elbow, u * 0.22f, color)
        bone(elbow, hand, u * 0.2f, color)
        if (caption) {
            val text = measurer.measure(label, TextStyle(color = color, fontSize = 13.sp))
            drawText(text, topLeft = Offset(10.dp.toPx(), 8.dp.toPx()))
        }
    }
}
