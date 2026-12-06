package com.kinetism.ui.body

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.kinetism.ui.theme.Kin
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

/** A still of an exercise for "How to move": the arm where the move starts, where it ends, and the way back. */
enum class MoveFrame { START, END, BACK }

/** Whether [key] has the stills of [MoveFrame] (every game exercise but the warm-up). */
fun hasMoveFrames(key: String): Boolean = key in MOVES

/**
 * A picture of an exercise for its row (DESIGN.md "Exercise row"): the body in the body
 * colour, the exercised arm and its movement in [motion] (teal, the range colour), props in the
 * faint colour, on a raised [well] (none when null). [key] is a plan exercise key or a measured
 * movement (`shoulder_abduction`, `elbow_flexion`); anything else shows a raised arm. With a
 * [frame], one still of the move instead, its hand's way dashed. Decorative: the row says what
 * it is.
 */
@Composable
fun ExercisePictogram(
    key: String,
    modifier: Modifier = Modifier,
    motion: Color = Kin.palette.primary,
    frame: MoveFrame? = null,
    well: Color? = Kin.palette.raised,
) {
    val palette = Kin.palette
    val apple = remember { APPLE.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.clearAndSetSemantics {}) {
        if (well != null) drawRoundRect(well, cornerRadius = CornerRadius(14.dp.toPx()))
        val side = minOf(size.width, size.height)
        val f = Frame(Offset((size.width - side) / 2f, (size.height - side) / 2f), side)
        val ink = Ink(palette.body, motion, palette.faint)
        val move = if (frame != null) MOVES[key] else null
        if (frame != null && move != null) {
            still(f, ink, move, frame)
            return@Canvas
        }
        when (key) {
            "pnf_d1" -> pnf(f, ink, d1 = true)
            "pnf_d2" -> pnf(f, ink, d1 = false)
            "tabletop_slide" -> tabletop(f, ink)
            "supine_lift" -> supine(f, ink)
            "isometric_hold" -> hold(f, ink)
            "antigravity_raise" -> raise(f, ink, armDeg = 118f, fromDeg = 25f, toDeg = 102f)
            "shoulder_abduction" -> raise(f, ink, armDeg = 92f, fromDeg = 18f, toDeg = 78f)
            "functional_reach" -> reach(f, ink)
            "elbow_flexion" -> elbow(f, ink)
            "apple_trace" -> appleTrace(f, ink, apple)
            else -> raise(f, ink, armDeg = 135f, fromDeg = null, toDeg = null)
        }
    }
}

/** A square drawing area: [side] pixels from [origin], addressed in 0..1. */
private class Frame(
    val origin: Offset,
    val side: Float,
) {
    fun at(
        x: Float,
        y: Float,
    ) = Offset(origin.x + x * side, origin.y + y * side)

    fun at(p: Offset) = at(p.x, p.y)

    fun len(v: Float) = v * side
}

private class Ink(
    val body: Color,
    val motion: Color,
    val prop: Color,
)

private fun DrawScope.seg(
    f: Frame,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    width: Float,
    color: Color,
) = drawLine(color, f.at(x1, y1), f.at(x2, y2), f.len(width), StrokeCap.Round)

/** A point [r] from [center] at [deg]: 0° straight down, 90° to the right, 180° straight up. */
private fun polar(
    center: Offset,
    r: Float,
    deg: Float,
): Offset {
    val a = Math.toRadians(deg.toDouble())
    return Offset(center.x + r * sin(a).toFloat(), center.y + r * cos(a).toFloat())
}

/** A filled arrowhead at [tip], pointing away from [from]. */
private fun DrawScope.head(
    f: Frame,
    from: Offset,
    tip: Offset,
    color: Color,
) {
    val d = tip - from
    val l = d.getDistance()
    if (l < 1f) return
    val u = d / l
    val n = Offset(-u.y, u.x)
    val size = f.len(0.075f)
    val base = tip - u * size
    val p = Path()
    p.moveTo(tip.x, tip.y)
    (base + n * (size * 0.55f)).let { p.lineTo(it.x, it.y) }
    (base - n * (size * 0.55f)).let { p.lineTo(it.x, it.y) }
    p.close()
    drawPath(p, color)
}

private fun DrawScope.arrow(
    f: Frame,
    from: Offset,
    to: Offset,
    color: Color,
) {
    val d = to - from
    val l = d.getDistance()
    if (l < 1f) return
    drawLine(color, from, to - d / l * f.len(0.06f), f.len(0.03f), StrokeCap.Round)
    head(f, from, to, color)
}

/** A curved arrow round [center] from [fromDeg] to [toDeg]: a movement through an angle. */
private fun DrawScope.arcArrow(
    f: Frame,
    center: Offset,
    r: Float,
    fromDeg: Float,
    toDeg: Float,
    color: Color,
) {
    val path = Path()
    val steps = 24
    // Stop the line just short of the tip so the head covers its end.
    val end = toDeg - sign(toDeg - fromDeg) * 7f
    for (i in 0..steps) {
        val p = polar(center, r, fromDeg + (end - fromDeg) * i / steps)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    drawPath(path, color, style = Stroke(f.len(0.026f), cap = StrokeCap.Round))
    head(f, polar(center, r, end), polar(center, r, toDeg), color)
}

/** Seen from the front; the exercised arm hangs from (0.61, 0.31), on the right of the picture. */
private fun DrawScope.frontBody(
    f: Frame,
    c: Color,
) {
    drawCircle(c, f.len(0.075f), f.at(0.5f, 0.17f))
    val torso = Path()
    f.at(0.38f, 0.29f).let { torso.moveTo(it.x, it.y) }
    f.at(0.62f, 0.29f).let { torso.lineTo(it.x, it.y) }
    f.at(0.58f, 0.63f).let { torso.lineTo(it.x, it.y) }
    f.at(0.42f, 0.63f).let { torso.lineTo(it.x, it.y) }
    torso.close()
    drawPath(torso, c)
    seg(f, 0.39f, 0.31f, 0.35f, 0.48f, 0.055f, c)
    seg(f, 0.35f, 0.48f, 0.34f, 0.63f, 0.05f, c)
    seg(f, 0.455f, 0.63f, 0.45f, 0.9f, 0.06f, c)
    seg(f, 0.545f, 0.63f, 0.55f, 0.9f, 0.06f, c)
}

/** Seated, seen from the side, facing right; the shoulder is at (0.3, 0.33). */
private fun DrawScope.sideBody(
    f: Frame,
    c: Color,
) {
    drawCircle(c, f.len(0.075f), f.at(0.3f, 0.17f))
    seg(f, 0.3f, 0.3f, 0.3f, 0.6f, 0.12f, c)
    seg(f, 0.3f, 0.62f, 0.5f, 0.62f, 0.07f, c)
    seg(f, 0.5f, 0.62f, 0.5f, 0.88f, 0.06f, c)
}

/** PNF D1 (same-side hip up across the face) or D2 (opposite hip up and out above the shoulder). */
private fun DrawScope.pnf(
    f: Frame,
    ink: Ink,
    d1: Boolean,
) {
    frontBody(f, ink.body)
    if (d1) {
        seg(f, 0.61f, 0.31f, 0.66f, 0.47f, 0.055f, ink.motion)
        seg(f, 0.66f, 0.47f, 0.69f, 0.62f, 0.05f, ink.motion)
        arrow(f, f.at(0.7f, 0.6f), f.at(0.36f, 0.11f), ink.motion)
    } else {
        seg(f, 0.61f, 0.31f, 0.56f, 0.47f, 0.055f, ink.motion)
        seg(f, 0.56f, 0.47f, 0.45f, 0.6f, 0.05f, ink.motion)
        arrow(f, f.at(0.44f, 0.62f), f.at(0.88f, 0.1f), ink.motion)
    }
}

private fun DrawScope.table(
    f: Frame,
    c: Color,
) {
    seg(f, 0.42f, 0.55f, 0.95f, 0.55f, 0.035f, c)
    seg(f, 0.88f, 0.55f, 0.88f, 0.88f, 0.03f, c)
}

private fun DrawScope.tabletop(
    f: Frame,
    ink: Ink,
) {
    sideBody(f, ink.body)
    table(f, ink.prop)
    seg(f, 0.3f, 0.33f, 0.4f, 0.5f, 0.055f, ink.motion)
    seg(f, 0.4f, 0.5f, 0.58f, 0.5f, 0.05f, ink.motion)
    arrow(f, f.at(0.64f, 0.43f), f.at(0.92f, 0.43f), ink.motion)
}

/** Lying on the back on a bed, head on the left; the shoulder is at (0.3, 0.64). */
private fun DrawScope.lyingBody(
    f: Frame,
    ink: Ink,
) {
    seg(f, 0.05f, 0.8f, 0.95f, 0.8f, 0.025f, ink.prop)
    drawCircle(ink.body, f.len(0.07f), f.at(0.14f, 0.66f))
    seg(f, 0.24f, 0.68f, 0.62f, 0.68f, 0.13f, ink.body)
    seg(f, 0.62f, 0.7f, 0.92f, 0.72f, 0.07f, ink.body)
}

private fun DrawScope.supine(
    f: Frame,
    ink: Ink,
) {
    lyingBody(f, ink)
    seg(f, 0.3f, 0.64f, 0.3f, 0.26f, 0.055f, ink.motion)
    arcArrow(f, f.at(0.3f, 0.64f), f.len(0.25f), 100f, 168f, ink.motion)
}

/** The arm held out level; the pause mark above the hand says "hold". */
private fun DrawScope.hold(
    f: Frame,
    ink: Ink,
) {
    frontBody(f, ink.body)
    seg(f, 0.61f, 0.31f, 0.9f, 0.31f, 0.055f, ink.motion)
    pauseMark(f, ink.motion)
}

private fun DrawScope.pauseMark(
    f: Frame,
    c: Color,
) {
    seg(f, 0.83f, 0.13f, 0.83f, 0.21f, 0.03f, c)
    seg(f, 0.89f, 0.13f, 0.89f, 0.21f, 0.03f, c)
}

/** The arm lifted out to the side to [armDeg], with the movement as a curved arrow when given. */
private fun DrawScope.raise(
    f: Frame,
    ink: Ink,
    armDeg: Float,
    fromDeg: Float?,
    toDeg: Float?,
) {
    frontBody(f, ink.body)
    val shoulder = f.at(0.61f, 0.31f)
    drawLine(ink.motion, shoulder, polar(shoulder, f.len(0.29f), armDeg), f.len(0.055f), StrokeCap.Round)
    if (fromDeg != null && toDeg != null) arcArrow(f, shoulder, f.len(0.18f), fromDeg, toDeg, ink.motion)
}

/** The shelf with a cup on it, ahead of the seated body. */
private fun DrawScope.shelf(
    f: Frame,
    c: Color,
) {
    seg(f, 0.66f, 0.21f, 0.95f, 0.21f, 0.03f, c)
    drawRoundRect(c, f.at(0.79f, 0.1f), Size(f.len(0.08f), f.len(0.095f)), CornerRadius(f.len(0.015f)))
}

/** Reaching forward and up for a cup on a shelf. */
private fun DrawScope.reach(
    f: Frame,
    ink: Ink,
) {
    sideBody(f, ink.body)
    shelf(f, ink.prop)
    seg(f, 0.3f, 0.33f, 0.74f, 0.22f, 0.055f, ink.motion)
}

/** The upper arm by the side and the elbow bending the forearm up. */
private fun DrawScope.elbow(
    f: Frame,
    ink: Ink,
) {
    sideBody(f, ink.body)
    seg(f, 0.33f, 0.33f, 0.33f, 0.56f, 0.055f, ink.body)
    val elbow = f.at(0.33f, 0.56f)
    drawLine(ink.motion, elbow, polar(elbow, f.len(0.23f), 140f), f.len(0.05f), StrokeCap.Round)
    arcArrow(f, elbow, f.len(0.14f), 22f, 122f, ink.motion)
}

/** The warm-up: the apple's outline, dashed, to trace in the air. */
private fun DrawScope.appleTrace(
    f: Frame,
    ink: Ink,
    apple: List<Path>,
) {
    val scale = f.len(0.9f) / 24f
    withTransform({
        translate(f.origin.x + f.len(0.05f), f.origin.y + f.len(0.07f))
        scale(scale, scale, pivot = Offset.Zero)
    }) {
        drawPath(apple[0], ink.motion, style = Stroke(1.4f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.2f, 1.6f))))
        drawPath(apple[1], ink.body, style = Stroke(1.4f, cap = StrokeCap.Round))
    }
}

/** The warm-up's apple (KinIcons.Apple): the fruit, then its stem. */
private val APPLE =
    listOf(
        "M12 8.2c-1.6-1.4-5.5-1.6-6.2 2.4-.6 3.6 1.9 8.4 4 8.4 1 0 1.3-.5 2.2-.5s1.2.5 2.2.5c2.1 0 4.6-4.8 4-8.4-.7-4-4.6-3.8-6.2-2.4z",
        "M12 8V5.5c.6-1 1.6-1.6 2.8-1.6",
    )

/** A movement through an angle round [center]: 0° straight down, 90° to the right, 180° straight up. */
private class Arc(
    val center: Offset,
    val radius: Float,
    val fromDeg: Float,
    val toDeg: Float,
) {
    fun at(deg: Float): Offset = polar(center, radius, deg)
}

/**
 * One exercise's move for its stills: the [scene] (the body and any props), the arm's joints
 * from the shoulder to the hand at the [start] and at the [end], and the hand's way between
 * them: the [arc] round the shoulder of a lift, else a straight line. [atEnd] marks the end
 * still (the hold's pause mark).
 */
private class Move(
    val scene: DrawScope.(Frame, Ink) -> Unit,
    val start: List<Offset>,
    val end: List<Offset>,
    val arc: Arc? = null,
    val atEnd: (DrawScope.(Frame, Ink) -> Unit)? = null,
)

private val FRONT: DrawScope.(Frame, Ink) -> Unit = { f, ink -> frontBody(f, ink.body) }
private val SHOULDER = Offset(0.61f, 0.31f)
private val SEATED_SHOULDER = Offset(0.3f, 0.33f)
private val SUPINE_LIFT = Arc(Offset(0.3f, 0.64f), 0.38f, 100f, 180f)
private val HOLD_LIFT = Arc(SHOULDER, 0.29f, 12f, 90f)
private val SIDE_LIFT = Arc(SHOULDER, 0.29f, 12f, 118f)

private val MOVES: Map<String, Move> =
    mapOf(
        "pnf_d1" to Move(FRONT, listOf(SHOULDER, Offset(0.66f, 0.47f), Offset(0.69f, 0.62f)), listOf(SHOULDER, Offset(0.48f, 0.21f), Offset(0.36f, 0.12f))),
        "pnf_d2" to Move(FRONT, listOf(SHOULDER, Offset(0.56f, 0.47f), Offset(0.45f, 0.6f)), listOf(SHOULDER, Offset(0.73f, 0.21f), Offset(0.85f, 0.11f))),
        "tabletop_slide" to
            Move(
                { f, ink ->
                    sideBody(f, ink.body)
                    table(f, ink.prop)
                },
                listOf(SEATED_SHOULDER, Offset(0.37f, 0.5f), Offset(0.52f, 0.5f)),
                listOf(SEATED_SHOULDER, Offset(0.48f, 0.43f), Offset(0.68f, 0.5f)),
            ),
        "supine_lift" to Move({ f, ink -> lyingBody(f, ink) }, listOf(SUPINE_LIFT.center, SUPINE_LIFT.at(100f)), listOf(SUPINE_LIFT.center, SUPINE_LIFT.at(180f)), SUPINE_LIFT),
        "isometric_hold" to Move(FRONT, listOf(SHOULDER, HOLD_LIFT.at(12f)), listOf(SHOULDER, HOLD_LIFT.at(90f)), HOLD_LIFT, atEnd = { f, ink -> pauseMark(f, ink.motion) }),
        "antigravity_raise" to Move(FRONT, listOf(SHOULDER, SIDE_LIFT.at(12f)), listOf(SHOULDER, SIDE_LIFT.at(118f)), SIDE_LIFT),
        "functional_reach" to
            Move(
                { f, ink ->
                    sideBody(f, ink.body)
                    shelf(f, ink.prop)
                },
                listOf(SEATED_SHOULDER, Offset(0.35f, 0.5f), Offset(0.49f, 0.57f)),
                listOf(SEATED_SHOULDER, Offset(0.52f, 0.275f), Offset(0.74f, 0.22f)),
            ),
    )

/**
 * One still of [move]: the hand's way dashed in the prop colour, the body, then the arm at the
 * start or the end with a dot on the hand; the way back is an arrow from the end to the start.
 */
private fun DrawScope.still(
    f: Frame,
    ink: Ink,
    move: Move,
    frame: MoveFrame,
) {
    val arc = move.arc
    val way = Path()
    if (arc != null) {
        val steps = 24
        for (i in 0..steps) {
            val p = f.at(arc.at(arc.fromDeg + (arc.toDeg - arc.fromDeg) * i / steps))
            if (i == 0) way.moveTo(p.x, p.y) else way.lineTo(p.x, p.y)
        }
    } else {
        f.at(move.start.last()).let { way.moveTo(it.x, it.y) }
        f.at(move.end.last()).let { way.lineTo(it.x, it.y) }
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(f.len(0.035f), f.len(0.03f)))
    drawPath(way, ink.prop, style = Stroke(f.len(0.022f), cap = StrokeCap.Round, pathEffect = dash))
    move.scene(this, f, ink)
    val arm = if (frame == MoveFrame.END) move.end else move.start
    for (i in 0 until arm.lastIndex) {
        drawLine(ink.motion, f.at(arm[i]), f.at(arm[i + 1]), f.len(if (i == 0) 0.055f else 0.05f), StrokeCap.Round)
    }
    when (frame) {
        MoveFrame.START, MoveFrame.END -> {
            drawCircle(ink.motion, f.len(0.045f), f.at(arm.last()))
        }

        MoveFrame.BACK -> {
            if (arc != null) {
                arcArrow(f, f.at(arc.center), f.len(arc.radius * 0.7f), arc.toDeg, arc.fromDeg + 8f, ink.motion)
            } else {
                val from = move.end.last()
                val to = move.start.last()
                arrow(f, f.at(lerp(from, to, 0.12f)), f.at(lerp(from, to, 0.82f)), ink.motion)
            }
        }
    }
    if (frame == MoveFrame.END) move.atEnd?.invoke(this, f, ink)
}
