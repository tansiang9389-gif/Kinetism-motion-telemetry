package com.kinetism.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kinetism.domain.clinical.GradeZone
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.zoneOf
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlin.math.cos
import kotlin.math.sin

/** Which joint the fan turns around: the shoulder seen from the front, the elbow from the side. */
enum class FanJoint { SHOULDER, ELBOW }

/**
 * The live MMT as a picture (DESIGN.md "Grade fan"): wedges round the moving joint, one per
 * grade a peak there earns, from the arm (or forearm) hanging down at 0° to straight up at 180°,
 * numbered at the rim and never in degrees. The zone this try reached is pencil, dashed, because
 * the grade is an estimate. The arm is the teal needle at [angleDeg] (faint and hanging without
 * data); this try's peak is a dashed pencil line. [physioGrades] ("4–5" for the shoulder) marks,
 * with the hand above the fan, the grades only the physiotherapist tests.
 */
@Composable
fun GradeFan(
    zones: List<GradeZone>,
    joint: FanJoint,
    side: Side,
    angleDeg: Double?,
    peakDeg: Double?,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    physioGrades: String? = null,
) {
    val p = Kin.palette
    val measurer = rememberTextMeasurer()
    val hand = rememberVectorPainter(KinIcons.Hand)
    val numeral = KinType.count
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics { contentDescription = description }) {
        drawRoundRect(p.raised, cornerRadius = CornerRadius(14.dp.toPx()))
        val s = side.sign.toFloat()
        val out = 18.dp.toPx()
        val g = geometry(joint, s, out)
        val pivot = g.pivot
        val r = g.radius
        val reached = peakDeg?.takeIf { it > 0.5 }?.let { zones.zoneOf(it) }

        // The zones, alternately deeper, the reached one in pencil.
        zones.forEachIndexed { i, zone ->
            val base = if (i % 2 == 0) p.track else lerp(p.raised, p.track, 0.45f)
            val fill = if (zone == reached) p.pencil.copy(alpha = 0.3f).compositeOver(base) else base
            val start = if (s > 0) 90f - zone.toDeg.toFloat() else 90f + zone.fromDeg.toFloat()
            val sweep = (zone.toDeg - zone.fromDeg).toFloat()
            drawArc(fill, start, sweep, useCenter = true, topLeft = pivot - Offset(r, r), size = Size(2 * r, 2 * r))
        }
        for (zone in zones.drop(1)) {
            drawLine(p.raised, pivot, polar(pivot, r, zone.fromDeg, s), 2.dp.toPx())
        }
        reached?.let { zone ->
            val outline = Path()
            outline.moveTo(pivot.x, pivot.y)
            val steps = maxOf(2, ((zone.toDeg - zone.fromDeg) / 3.0).toInt())
            for (k in 0..steps) {
                val point = polar(pivot, r, zone.fromDeg + (zone.toDeg - zone.fromDeg) * k / steps, s)
                outline.lineTo(point.x, point.y)
            }
            outline.close()
            drawPath(outline, p.pencil, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        }

        // Each zone's grade at the rim. Like the game HUD the numerals grow with the font size
        // only up to 1.5×, and a label too close to the one before slides along the rim.
        val grow = minOf(fontScale, 1.5f) / fontScale
        val labelRadius = r + 12.dp.toPx()
        var previous: Pair<Double, Float>? = null
        for (zone in zones) {
            if (zone.toDeg - zone.fromDeg < 2.5) continue
            val color = if (zone == reached) p.pencil else p.muted
            val text = measurer.measure(zone.grade.toString(), numeral.copy(color = color, fontSize = numeral.fontSize * grow))
            val half = text.size.width / 2f
            var angle = (zone.fromDeg + zone.toDeg) / 2.0
            previous?.let { (before, beforeHalf) ->
                val apart = before + Math.toDegrees(((beforeHalf + half + 10.dp.toPx()) / labelRadius).toDouble())
                if (angle < apart) angle = minOf(apart, zone.toDeg)
            }
            val at = polar(pivot, labelRadius, angle, s)
            drawText(text, topLeft = at - Offset(half, text.size.height / 2f))
            previous = angle to half
        }

        when (joint) {
            FanJoint.SHOULDER -> frontBody(pivot, r, s, p.body)
            FanJoint.ELBOW -> sideBody(pivot, r, s, p.body, lerp(p.body, p.text, 0.25f))
        }

        peakDeg?.takeIf { it > 0.5 }?.let {
            drawLine(
                p.pencil,
                pivot,
                polar(pivot, r, it, s),
                2.5.dp.toPx(),
                StrokeCap.Round,
                PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
        }
        val length = r * if (joint == FanJoint.SHOULDER) 0.92f else 0.8f
        val tip = polar(pivot, length, angleDeg ?: 0.0, s)
        drawLine(if (angleDeg != null) p.primary else p.faint, pivot, tip, 9.dp.toPx(), StrokeCap.Round)
        drawCircle(p.text, 5.dp.toPx(), tip)
        drawCircle(p.text, 4.dp.toPx(), pivot)

        if (physioGrades != null) {
            val icon = 18.dp.toPx()
            val label = measurer.measure(physioGrades, KinType.label.copy(color = p.muted, fontSize = KinType.label.fontSize * grow))
            val width = icon + 4.dp.toPx() + label.size.width
            val left = if (s > 0) pivot.x + 8.dp.toPx() else pivot.x - 8.dp.toPx() - width
            val top = pivot.y - r - 26.dp.toPx()
            translate(left, top) {
                with(hand) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(p.muted)) }
            }
            drawText(label, topLeft = Offset(left + icon + 4.dp.toPx(), top + (icon - label.size.height) / 2f))
        }
    }
}

private class FanGeometry(
    val pivot: Offset,
    val radius: Float,
)

/**
 * Where the joint sits and how big the fan is: room above for the numerals (and the hand), the
 * body on the inner side, the whole picture centred.
 */
private fun DrawScope.geometry(
    joint: FanJoint,
    s: Float,
    out: Float,
): FanGeometry {
    val w = size.width
    val h = size.height
    return when (joint) {
        FanJoint.SHOULDER -> {
            val top = 30.dp.toPx()
            val r = minOf((h - top - 26.dp.toPx()) / 2f, (w - out - 12.dp.toPx()) / 1.7f)
            val inner = 0.7f * r
            FanGeometry(Offset(w / 2f - s * (r + out - inner) / 2f, top + r), r)
        }

        FanJoint.ELBOW -> {
            val top = 24.dp.toPx()
            val r = minOf((h - top - 26.dp.toPx()) / 2f, (w - out - 12.dp.toPx()) / 1.36f)
            val inner = 0.36f * r
            FanGeometry(Offset(w / 2f - s * (r + out - inner) / 2f, top + r), r)
        }
    }
}

/** [deg] from [center]: 0° straight down, 90° out to the side [s], 180° straight up. */
private fun polar(
    center: Offset,
    r: Float,
    deg: Double,
    s: Float,
): Offset {
    val a = Math.toRadians(deg.coerceIn(0.0, 180.0))
    return Offset(center.x + s * r * sin(a).toFloat(), center.y + r * cos(a).toFloat())
}

/** From the front, as in the mirror: the head, the torso and the other arm resting. */
private fun DrawScope.frontBody(
    shoulder: Offset,
    r: Float,
    s: Float,
    c: Color,
) {
    val u = r * 0.92f
    val other = Offset(shoulder.x - s * u * 0.64f, shoulder.y)
    val neck = Offset(shoulder.x - s * u * 0.32f, shoulder.y - u * 0.08f)
    drawCircle(c, u * 0.2f, Offset(neck.x, neck.y - u * 0.28f))
    val hip = shoulder.y + u * 1.05f
    val torso = Path()
    torso.moveTo(other.x, other.y)
    torso.lineTo(shoulder.x, shoulder.y)
    torso.lineTo(neck.x + s * u * 0.24f, hip)
    torso.lineTo(neck.x - s * u * 0.24f, hip)
    torso.close()
    drawPath(torso, c)
    drawLine(c, other, Offset(other.x, other.y + u * 0.55f), u * 0.11f, StrokeCap.Round)
    drawLine(c, Offset(other.x, other.y + u * 0.55f), Offset(other.x, other.y + u * 0.95f), u * 0.1f, StrokeCap.Round)
}

/** From the side, facing [s]: the head, the trunk and the upper arm ([arm]) hanging to the elbow. */
private fun DrawScope.sideBody(
    elbow: Offset,
    r: Float,
    s: Float,
    c: Color,
    arm: Color,
) {
    val shoulder = Offset(elbow.x, elbow.y - r * 0.62f)
    val trunkX = elbow.x - s * r * 0.16f
    drawLine(c, Offset(trunkX, shoulder.y - r * 0.02f), Offset(trunkX, elbow.y + r * 0.72f), r * 0.36f, StrokeCap.Round)
    drawCircle(c, r * 0.17f, Offset(elbow.x - s * r * 0.1f, shoulder.y - r * 0.33f))
    drawLine(arm, shoulder, elbow, 9.dp.toPx(), StrokeCap.Round)
}
