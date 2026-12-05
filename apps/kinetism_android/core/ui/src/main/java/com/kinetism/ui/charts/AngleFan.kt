package com.kinetism.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kinetism.ui.theme.Kin
import kotlin.math.cos
import kotlin.math.sin

/**
 * A goniometer drawn from the shoulder: 0° is the arm hanging down, 90° level with the shoulder,
 * 180° straight overhead, so a higher line is a higher arm. [history] holds one best angle per
 * session, oldest first: earlier sessions faint, the first one dashed, the newest bold in the
 * range colour. [target] is the physiotherapist's goal as a translucent wedge. During a game the
 * dial shows [live] (bold, in the text colour) and the round's [best] as a tick on the rim.
 */
@Composable
fun AngleFan(
    description: String,
    modifier: Modifier = Modifier,
    radius: Dp = 64.dp,
    history: List<Double> = emptyList(),
    target: ClosedFloatingPointRange<Double>? = null,
    live: Double? = null,
    best: Double? = null,
) {
    val p = Kin.palette
    Canvas(modifier.size(width = radius + 16.dp, height = radius * 2 + 12.dp).clearAndSetSemantics { contentDescription = description }) {
        val r = radius.toPx()
        val pivot = Offset(6.dp.toPx(), size.height / 2f)

        fun at(
            degrees: Double,
            length: Float = r,
        ): Offset {
            val a = Math.toRadians(degrees.coerceIn(0.0, 180.0))
            return Offset(pivot.x + length * sin(a).toFloat(), pivot.y + length * cos(a).toFloat())
        }
        val box = Size(2 * r, 2 * r)
        val corner = Offset(pivot.x - r, pivot.y - r)
        drawArc(p.track, startAngle = -90f, sweepAngle = 180f, useCenter = false, topLeft = corner, size = box, style = Stroke(1.5.dp.toPx()))
        target?.let {
            val from = it.start.coerceIn(0.0, 180.0)
            val to = it.endInclusive.coerceIn(from, 180.0)
            drawArc(
                p.primary.copy(alpha = 0.28f),
                startAngle = (90.0 - to).toFloat(),
                sweepAngle = (to - from).toFloat(),
                useCenter = true,
                topLeft = corner,
                size = box,
            )
        }
        history.forEachIndexed { i, angle ->
            val newest = i == history.lastIndex
            when {
                newest -> {
                    drawLine(p.primary, pivot, at(angle), 4.5.dp.toPx(), StrokeCap.Round)
                    drawCircle(p.primary, 4.5.dp.toPx(), at(angle))
                }

                i == 0 -> {
                    drawLine(p.muted, pivot, at(angle), 1.5.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                }

                else -> {
                    drawLine(p.faint, pivot, at(angle), 1.5.dp.toPx(), StrokeCap.Round)
                }
            }
        }
        best?.let { drawLine(p.primary, at(it, r - 8.dp.toPx()), at(it, r + 3.dp.toPx()), 4.dp.toPx(), StrokeCap.Round) }
        live?.let {
            drawLine(p.text, pivot, at(it), 5.dp.toPx(), StrokeCap.Round)
            drawCircle(p.text, 5.dp.toPx(), at(it))
        }
        drawCircle(p.text, 4.dp.toPx(), pivot)
    }
}
