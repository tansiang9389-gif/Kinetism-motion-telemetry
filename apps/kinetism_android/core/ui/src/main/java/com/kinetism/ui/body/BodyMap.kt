package com.kinetism.ui.body

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.Side
import com.kinetism.ui.theme.Kin

private data class MuscleShape(
    val muscle: Muscle,
    val front: Boolean,
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
)

/** Authored on the viewer's left half of each view; mirrored for the other side (desktop `figures.rs`). */
private val shapes =
    listOf(
        MuscleShape(Muscle.MIDDLE_DELTOID, true, 0.255f, 0.285f, 0.034f, 0.048f),
        MuscleShape(Muscle.ANTERIOR_DELTOID, true, 0.305f, 0.300f, 0.030f, 0.045f),
        MuscleShape(Muscle.PECTORALIS_MAJOR, true, 0.405f, 0.335f, 0.075f, 0.048f),
        MuscleShape(Muscle.BICEPS_BRACHII, true, 0.262f, 0.395f, 0.026f, 0.07f),
        MuscleShape(Muscle.SUPRASPINATUS, false, 0.375f, 0.272f, 0.06f, 0.02f),
        MuscleShape(Muscle.INFRASPINATUS, false, 0.365f, 0.335f, 0.062f, 0.042f),
        MuscleShape(Muscle.MIDDLE_DELTOID, false, 0.255f, 0.285f, 0.034f, 0.048f),
    )

/**
 * Front + back body map. The affected arm's muscles are coloured by their latest
 * confirmed MMT grade; game-trained muscles without an MMT test are outlined in the
 * accent colour; the other arm is greyed out. Tapping a muscle reports it.
 */
@Composable
fun BodyMap(
    grades: Map<Muscle, Int?>,
    side: Side,
    modifier: Modifier = Modifier,
    selected: Muscle? = null,
    onSelect: ((Muscle) -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette
    val label = TextStyle(color = palette.faint, fontSize = 12.sp)
    val summary =
        Muscle.entries.joinToString("; ") { m ->
            val g = grades[m]
            when {
                g != null -> "${m.label} grade $g"
                m.gradedBy() == null -> "${m.label} trained in games"
                else -> "${m.label} not measured"
            }
        }
    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(1.4f)
            .semantics { contentDescription = "Body map, ${side.label} arm affected. $summary" }
            .then(
                if (onSelect != null) {
                    Modifier.pointerInput(grades, side) {
                        detectTapGestures { tap -> hit(tap, Size(size.width.toFloat(), size.height.toFloat()), side)?.let(onSelect) }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        drawRoundRect(palette.raised, cornerRadius = CornerRadius(14f * density))
        for (front in listOf(true, false)) {
            val geo = panel(size, front)
            silhouette(geo, palette.silhouette)
            val (l, r) = if (front) "R" to "L" else "L" to "R"
            listOf(0.2f to l, 0.8f to r).forEach { (x, t) ->
                val text = measurer.measure(t, label.copy(fontSize = 14.sp))
                drawText(text, topLeft = geo.to(x, 0.2f) - Offset(text.size.width / 2f, text.size.height / 2f))
            }
            val caption = measurer.measure(if (front) "FRONT" else "BACK", label)
            drawText(caption, topLeft = Offset(geo.panelCenterX - caption.size.width / 2f, size.height - caption.size.height - 8f * density))
            val affectedOnLeft = (side == Side.RIGHT) == front
            for (shape in shapes.filter { it.front == front }) {
                for (onLeft in listOf(true, false)) {
                    val cx = if (onLeft) shape.cx else 1f - shape.cx
                    val center = geo.to(cx, shape.cy)
                    val radius = Size(shape.rx * geo.scale, shape.ry * geo.scale)
                    val affected = onLeft == affectedOnLeft
                    val grade = grades[shape.muscle]
                    val gameOnly = shape.muscle.gradedBy() == null
                    val fill =
                        when {
                            !affected -> palette.unaffected
                            grade != null -> palette.gradeColor(grade)
                            gameOnly -> palette.primary.copy(alpha = 0.35f)
                            else -> palette.noData
                        }
                    val topLeft = center - Offset(radius.width, radius.height)
                    val box = Size(radius.width * 2, radius.height * 2)
                    drawOval(fill, topLeft, box)
                    if (affected && grade == null) drawOval(if (gameOnly) palette.primary else palette.faint, topLeft, box, style = Stroke(1.2f * density))
                    if (affected && selected == shape.muscle) {
                        val pad = 3f * density
                        drawOval(palette.text, topLeft - Offset(pad, pad), Size(box.width + 2 * pad, box.height + 2 * pad), style = Stroke(2f * density))
                    }
                }
            }
        }
    }
}

private class PanelGeo(
    val originX: Float,
    val originY: Float,
    val scale: Float,
    val panelCenterX: Float,
) {
    fun to(
        x: Float,
        y: Float,
    ) = Offset(originX + x * scale, originY + y * scale)
}

private fun panel(
    size: Size,
    front: Boolean,
): PanelGeo {
    val half = size.width / 2f
    val left = if (front) 0f else half
    val scale = minOf(size.height, half * 1.25f)
    val centerX = left + half / 2f
    return PanelGeo(centerX - scale * 0.5f, (size.height - scale) * 0.5f + 6f, scale, centerX)
}

private fun hit(
    tap: Offset,
    size: Size,
    side: Side,
): Muscle? {
    for (front in listOf(true, false)) {
        val geo = panel(size, front)
        val affectedOnLeft = (side == Side.RIGHT) == front
        for (shape in shapes.filter { it.front == front }) {
            val cx = if (affectedOnLeft) shape.cx else 1f - shape.cx
            val c = geo.to(cx, shape.cy)
            val dx = (tap.x - c.x) / (shape.rx * geo.scale)
            val dy = (tap.y - c.y) / (shape.ry * geo.scale)
            if (dx * dx + dy * dy <= 1.6f) return shape.muscle
        }
    }
    return null
}

private fun DrawScope.bone(
    a: Offset,
    b: Offset,
    width: Float,
    color: Color,
) {
    drawLine(color, a, b, strokeWidth = width, cap = StrokeCap.Round)
}

private fun DrawScope.silhouette(
    geo: PanelGeo,
    c: Color,
) {
    val s = geo.scale
    drawCircle(c, radius = 0.07f * s, center = geo.to(0.5f, 0.12f))
    polygon(c, listOf(geo.to(0.30f, 0.245f), geo.to(0.70f, 0.245f), geo.to(0.63f, 0.62f), geo.to(0.37f, 0.62f)))
    polygon(c, listOf(geo.to(0.46f, 0.17f), geo.to(0.54f, 0.17f), geo.to(0.55f, 0.25f), geo.to(0.45f, 0.25f)))
    for ((sx, ex, wx) in listOf(Triple(0.29f, 0.245f, 0.225f), Triple(0.71f, 0.755f, 0.775f))) {
        bone(geo.to(sx, 0.27f), geo.to(ex, 0.45f), 0.055f * s, c)
        bone(geo.to(ex, 0.45f), geo.to(wx, 0.62f), 0.045f * s, c)
    }
    polygon(c, listOf(geo.to(0.37f, 0.62f), geo.to(0.63f, 0.62f), geo.to(0.66f, 0.74f), geo.to(0.34f, 0.74f)))
}

private fun DrawScope.polygon(
    color: Color,
    points: List<Offset>,
) {
    val path = Path()
    points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
    path.close()
    drawPath(path, color)
}
