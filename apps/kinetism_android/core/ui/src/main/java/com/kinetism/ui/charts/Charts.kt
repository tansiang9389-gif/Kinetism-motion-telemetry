package com.kinetism.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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

data class ChartPoint(
    val x: Double,
    val y: Double,
    /** Only estimated by the app: drawn as a hollow pencil ring (DESIGN.md, pencil and ink). */
    val estimate: Boolean = false,
)

data class Series(
    val points: List<ChartPoint>,
    val color: Color,
    val label: String,
    val showDots: Boolean = true,
    val strokeWidthDp: Float = 2.5f,
)

/**
 * Multi-series line chart drawn on a Canvas. [xLabels] are placed at their x value;
 * [threshold] draws a dashed reference line (e.g. the 80% unlock score).
 */
@Composable
fun LineChart(
    series: List<Series>,
    yMin: Double,
    yMax: Double,
    description: String,
    modifier: Modifier = Modifier,
    xMin: Double? = null,
    xMax: Double? = null,
    yTicks: List<Double> = emptyList(),
    yTickLabel: (Double) -> String = { it.toInt().toString() },
    xLabels: List<Pair<Double, String>> = emptyList(),
    threshold: Double? = null,
    thresholdLabel: String? = null,
    showLegend: Boolean = series.size > 1,
    height: Dp = 190.dp,
) {
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette
    val labelStyle = TextStyle(color = palette.faint, fontSize = 11.sp)
    val allX = series.flatMap { s -> s.points.map { it.x } }
    val x0 = xMin ?: allX.minOrNull() ?: 0.0
    val x1 = (xMax ?: allX.maxOrNull() ?: 1.0).let { if (it <= x0) x0 + 1.0 else it }
    val y1 = if (yMax <= yMin) yMin + 1.0 else yMax
    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .semantics { contentDescription = description },
        ) {
            drawRoundRect(palette.raised, cornerRadius = CornerRadius(14.dp.toPx()))
            val left = 34.dp.toPx()
            val right = size.width - 10.dp.toPx()
            val top = 12.dp.toPx()
            val bottom = size.height - (if (xLabels.isEmpty()) 12.dp.toPx() else 24.dp.toPx())
            fun px(x: Double) = (left + (x - x0) / (x1 - x0) * (right - left)).toFloat()

            fun py(y: Double) = (bottom - (y.coerceIn(yMin, y1) - yMin) / (y1 - yMin) * (bottom - top)).toFloat()

            for (t in yTicks) {
                drawLine(palette.guide, Offset(left, py(t)), Offset(right, py(t)), strokeWidth = 1f)
                val text = measurer.measure(yTickLabel(t), labelStyle)
                drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), py(t) - text.size.height / 2f))
            }
            for ((x, label) in xLabels) {
                val text = measurer.measure(label, labelStyle)
                val cx = px(x).coerceIn(left + text.size.width / 2f, right - text.size.width / 2f)
                drawText(text, topLeft = Offset(cx - text.size.width / 2f, bottom + 6.dp.toPx()))
            }
            if (threshold != null) {
                val y = py(threshold)
                drawLine(palette.attention.copy(alpha = 0.8f), Offset(left, y), Offset(right, y), strokeWidth = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                if (thresholdLabel != null) {
                    val text = measurer.measure(thresholdLabel, labelStyle.copy(color = palette.attention))
                    drawText(text, topLeft = Offset(right - text.size.width, y - text.size.height - 2.dp.toPx()))
                }
            }
            for (s in series) drawSeries(s, ::px, ::py, palette.raised, palette.pencil)
        }
        if (showLegend) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (s in series) {
                    Canvas(Modifier.size(10.dp)) { drawCircle(s.color) }
                    Spacer(Modifier.width(6.dp))
                    Text(s.label, style = MaterialTheme.typography.labelSmall, color = s.color)
                    Spacer(Modifier.width(14.dp))
                }
            }
        }
    }
}

private fun DrawScope.drawSeries(
    s: Series,
    px: (Double) -> Float,
    py: (Double) -> Float,
    hole: Color,
    pencil: Color,
) {
    if (s.points.isEmpty()) return
    val sorted = s.points.sortedBy { it.x }
    if (sorted.size > 1) {
        val path = Path()
        sorted.forEachIndexed { i, p -> if (i == 0) path.moveTo(px(p.x), py(p.y)) else path.lineTo(px(p.x), py(p.y)) }
        drawPath(path, s.color, style = Stroke(width = s.strokeWidthDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (s.showDots) {
        for (p in sorted) {
            val center = Offset(px(p.x), py(p.y))
            if (p.estimate) {
                drawCircle(hole, radius = 6.dp.toPx(), center = center)
                drawCircle(pencil, radius = 4.5.dp.toPx(), center = center, style = Stroke(width = 2.dp.toPx()))
            } else {
                drawCircle(hole, radius = 5.dp.toPx(), center = center)
                drawCircle(s.color, radius = 3.5.dp.toPx(), center = center)
            }
        }
    }
}

/** One row of the daily MMT grid: best grade per day (null = not measured) and game sessions per day. */
data class GridRow(
    val label: String,
    val grades: List<Int?>,
    val games: List<Int>,
)

/**
 * The physiotherapist's "Daily MMT level" grid (desktop `progress.rs`): one row per
 * muscle, one column per day, coloured by the best grade that day, with a dot for
 * days the patient played.
 */
@Composable
fun DailyGrid(
    rows: List<GridRow>,
    dayLabels: List<String>,
    description: String,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette
    val labelStyle = TextStyle(color = palette.muted, fontSize = 11.sp)
    val days = dayLabels.size.coerceAtLeast(1)
    Canvas(
        modifier
            .fillMaxWidth()
            .height((28 * rows.size + 26).dp)
            .semantics { contentDescription = description },
    ) {
        val labelWidth = 96.dp.toPx()
        val cell = (size.width - labelWidth) / days
        val rowHeight = 28.dp.toPx()
        rows.forEachIndexed { r, row ->
            val y = r * rowHeight
            val text = measurer.measure(row.label, labelStyle, maxLines = 1)
            drawText(text, topLeft = Offset(0f, y + (rowHeight - text.size.height) / 2f))
            for (d in 0 until days) {
                val grade = row.grades.getOrNull(d)
                val x = labelWidth + d * cell
                val color = grade?.let(palette::gradeColor) ?: palette.noData.copy(alpha = 0.45f)
                drawRoundRect(color, topLeft = Offset(x + 1.5f, y + 3f), size = Size(cell - 3f, rowHeight - 6f), cornerRadius = CornerRadius(4.dp.toPx()))
                if ((row.games.getOrNull(d) ?: 0) > 0) {
                    drawCircle(palette.text, radius = 2.5.dp.toPx(), center = Offset(x + cell / 2f, y + rowHeight - 7.dp.toPx()))
                }
            }
        }
        val labelY = rows.size * rowHeight + 4.dp.toPx()
        dayLabels.forEachIndexed { d, label ->
            if (label.isNotEmpty()) {
                val text = measurer.measure(label, labelStyle.copy(color = palette.faint, fontSize = 10.sp))
                drawText(text, topLeft = Offset(labelWidth + d * cell + (cell - text.size.width) / 2f, labelY))
            }
        }
    }
}

/** Compact horizontal bar (0..1) used for progress towards reps, coverage and goals. */
@Composable
fun ProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = Kin.Accent,
    heightDp: Int = 10,
) {
    val palette = Kin.palette
    Canvas(modifier.fillMaxWidth().height(heightDp.dp)) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(palette.raised, cornerRadius = r)
        drawRoundRect(color, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height), cornerRadius = r)
    }
}
