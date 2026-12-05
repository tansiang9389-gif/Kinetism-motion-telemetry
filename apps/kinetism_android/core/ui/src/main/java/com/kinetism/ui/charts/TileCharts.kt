package com.kinetism.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kinetism.ui.theme.BarlowSemiCondensed
import com.kinetism.ui.theme.Kin

/*
 * The small charts inside the Calm Instrument tiles (DESIGN.md): a grade as five segments,
 * a week as seven bars, and a range trend as one line with dashed reference lines.
 */

/**
 * An MMT grade as five segments. A confirmed grade fills solid ink; the app's estimate
 * ([provisional]) is outlined in dashed pencil, never ink. Decorative unless [description] is set,
 * because the tile beside it carries the grade in words.
 */
@Composable
fun GradeBar(
    grade: Int?,
    modifier: Modifier = Modifier,
    provisional: Boolean = false,
    width: Dp = 104.dp,
    height: Dp = 10.dp,
    gap: Dp = 4.dp,
    description: String? = null,
) {
    val palette = Kin.palette
    val semantics = if (description == null) Modifier.clearAndSetSemantics {} else Modifier.clearAndSetSemantics { contentDescription = description }
    Canvas(modifier.size(width, height).then(semantics)) {
        val g = gap.toPx()
        val seg = (size.width - 4 * g) / 5f
        val h = size.height
        for (i in 0 until 5) {
            val x = i * (seg + g)
            val filled = grade != null && i < grade
            if (filled && provisional) {
                val w = 2.dp.toPx()
                drawRoundRect(
                    palette.pencil,
                    topLeft = Offset(x + w / 2f, w / 2f),
                    size = Size(seg - w, h - w),
                    cornerRadius = CornerRadius((h - w) / 2f),
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx()))),
                )
            } else {
                drawRoundRect(if (filled) palette.ink else palette.track, topLeft = Offset(x, 0f), size = Size(seg, h), cornerRadius = CornerRadius(h / 2f))
            }
        }
    }
}

/**
 * One bar per day, oldest first, scaled to the highest value; a day without a value is a short
 * stub on the track. Decorative: the tile states the number in words.
 */
@Composable
fun DayBars(
    values: List<Double?>,
    modifier: Modifier = Modifier,
    color: Color = Kin.Accent,
    width: Dp = 112.dp,
    height: Dp = 30.dp,
    gap: Dp = 5.dp,
) {
    val track = Kin.Track
    Canvas(modifier.size(width, height).clearAndSetSemantics {}) {
        if (values.isEmpty()) return@Canvas
        val g = gap.toPx()
        val w = (size.width - (values.size - 1) * g) / values.size
        val top = values.filterNotNull().maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        val stub = 4.dp.toPx()
        values.forEachIndexed { i, v ->
            val h = if (v == null || v <= 0.0) stub else maxOf(stub, (size.height * v / top).toFloat())
            drawRoundRect(
                if (v == null || v <= 0.0) track else color,
                topLeft = Offset(i * (w + g), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/** A dashed reference line on a [RangeChart], labelled at the right ("Start 62°"). */
data class RangeReference(
    val value: Double,
    val label: String,
)

/**
 * A range trend: one value per day, oldest first, as a teal line with hollow dots and the newest
 * dot filled, over dashed [references] (where the patient started, a milestone) labelled in the
 * right margin.
 */
@Composable
fun RangeChart(
    values: List<Double>,
    description: String,
    modifier: Modifier = Modifier,
    references: List<RangeReference> = emptyList(),
    height: Dp = 100.dp,
) {
    val palette = Kin.palette
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.02.em, color = palette.muted)
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics { contentDescription = description }) {
        val left = 4.dp.toPx()
        val right = size.width - 64.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 10.dp.toPx()
        val all = values + references.map { it.value }
        if (all.isEmpty()) return@Canvas
        var lo = (all.min() - 8.0).coerceAtLeast(0.0)
        var hi = all.max() + 8.0
        if (hi - lo < 20.0) {
            val mid = (hi + lo) / 2.0
            lo = (mid - 10.0).coerceAtLeast(0.0)
            hi = lo + 20.0
        }

        fun y(v: Double): Float = (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat()

        fun x(i: Int): Float = if (values.size < 2) right else left + (right - left) * i / (values.size - 1)

        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
        var lastLabelY = Float.NaN
        for (ref in references.sortedByDescending { it.value }) {
            val ry = y(ref.value)
            drawLine(palette.faint, Offset(left, ry), Offset(right, ry), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
            val text = measurer.measure(ref.label, labelStyle)
            // Keep two close labels apart: the lower one moves down.
            var ty = ry - text.size.height / 2f
            if (!lastLabelY.isNaN() && ty < lastLabelY + text.size.height) ty = lastLabelY + text.size.height
            lastLabelY = ty
            drawText(text, topLeft = Offset(right + 12.dp.toPx(), ty))
        }
        if (values.size >= 2) {
            val path = Path()
            values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
            drawPath(path, palette.primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        values.forEachIndexed { i, v ->
            val c = Offset(x(i), y(v))
            if (i == values.lastIndex) {
                drawCircle(palette.primary, 6.dp.toPx(), c)
            } else {
                drawCircle(palette.surface, 3.5.dp.toPx(), c)
                drawCircle(palette.primary, 3.5.dp.toPx(), c, style = Stroke(2.dp.toPx()))
            }
        }
    }
}
