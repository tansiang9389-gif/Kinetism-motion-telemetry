package com.kinetism.ui.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kinetism.ui.theme.Kin
import kotlin.math.sin

/** The horseshoe's sweep: open at the bottom, so it never reads as a closed activity ring. */
private const val ARC_SWEEP = 290f
private const val ARC_START = 90f + (360f - ARC_SWEEP) / 2f

/**
 * Today's plan as an open horseshoe (DESIGN.md): one segment per prescribed exercise, done in the
 * plan colour, the rest on the track. The [fresh] segment (just completed) fills in 600 ms, once.
 * [content] sits in the middle, usually the count.
 */
@Composable
fun PlanArc(
    total: Int,
    done: Int,
    modifier: Modifier = Modifier,
    diameter: Dp = 160.dp,
    stroke: Dp = 16.dp,
    gapDegrees: Float = 9f,
    fresh: Int? = null,
    description: String = "$done of $total exercises done today",
    content: @Composable BoxScope.() -> Unit = {},
) {
    val palette = Kin.palette
    val radius = diameter / 2 - stroke / 2 - 1.dp
    // The arc's lowest ends set the height: the open bottom is cut off, as in the design.
    val height = diameter / 2 + radius * sin(Math.toRadians(ARC_START.toDouble())).toFloat() + stroke / 2 + 2.dp
    val fill = remember(fresh) { Animatable(if (fresh == null) 1f else 0f) }
    LaunchedEffect(fresh) { if (fresh != null) fill.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
    Box(modifier.size(diameter, height).clearAndSetSemantics { contentDescription = description }) {
        Canvas(Modifier.matchParentSize()) {
            val r = radius.toPx()
            val center = Offset(size.width / 2f, diameter.toPx() / 2f)
            val box = Size(2 * r, 2 * r)
            val corner = Offset(center.x - r, center.y - r)
            val style = Stroke(stroke.toPx(), cap = StrokeCap.Butt)
            val n = total.coerceAtLeast(0)
            if (n == 0) {
                drawArc(palette.track, ARC_START, ARC_SWEEP, useCenter = false, topLeft = corner, size = box, style = style)
                return@Canvas
            }
            val seg = (ARC_SWEEP - (n - 1) * gapDegrees) / n
            for (i in 0 until n) {
                val start = ARC_START + i * (seg + gapDegrees)
                val isDone = i < done
                if (isDone && i == fresh) {
                    drawArc(palette.track, start, seg, useCenter = false, topLeft = corner, size = box, style = style)
                    drawArc(palette.plan, start, seg * fill.value, useCenter = false, topLeft = corner, size = box, style = style)
                } else {
                    drawArc(if (isDone) palette.plan else palette.track, start, seg, useCenter = false, topLeft = corner, size = box, style = style)
                }
            }
        }
        Box(Modifier.matchParentSize().padding(top = 6.dp), contentAlignment = Alignment.Center, content = content)
    }
}
