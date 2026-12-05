package com.kinetism.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The Calm Instrument icons (DESIGN.md): 24 dp with round 2 dp strokes, drawn from the design's
 * own paths. Tint them like any icon; the black here is only the mask.
 */
object KinIcons {
    val Today: ImageVector by lazy { icon("today", stroke = listOf(circle(12f, 12f, 8f)), fill = listOf(circle(12f, 12f, 3f))) }

    val Exercises: ImageVector by lazy {
        icon(
            "exercises",
            stroke = listOf("M9 6.5h11M9 12h11M9 17.5h11"),
            fill = listOf("M3.5 4.5v4l3-2z", circle(5f, 12f, 1.2f), circle(5f, 17.5f, 1.2f)),
        )
    }

    val Progress: ImageVector by lazy { icon("progress", stroke = listOf("M4 18.5l5-6 4 3.5 7-9")) }

    val Me: ImageVector by lazy { icon("me", stroke = listOf(circle(12f, 8.5f, 3.5f), "M5 19.5a7 7 0 0 1 14 0")) }

    val Patients: ImageVector by lazy {
        icon(
            "patients",
            stroke = listOf(circle(9f, 9f, 3f), "M3.5 19a5.5 5.5 0 0 1 11 0", "M15.5 6.3a3 3 0 0 1 0 5.4M17.5 14.2A5.5 5.5 0 0 1 20.5 19"),
        )
    }

    val Inbox: ImageVector by lazy { icon("inbox", stroke = listOf("M4 13.5l2-8h12l2 8v5H4z", "M4 13.5h4.5a3.5 3.5 0 0 0 7 0H20")) }

    val Settings: ImageVector by lazy { icon("settings", stroke = listOf("M5 7h9M18 7h1M5 17h1M10 17h9", circle(16f, 7f, 2f), circle(8f, 17f, 2f))) }

    val Bell: ImageVector by lazy { icon("bell", stroke = listOf("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15zM10 20.5a2 2 0 0 0 4 0")) }

    val Search: ImageVector by lazy { icon("search", stroke = listOf(circle(11f, 11f, 6.5f), "M16 16l4.5 4.5")) }

    val Add: ImageVector by lazy { icon("add", stroke = listOf("M12 5v14M5 12h14")) }

    val Close: ImageVector by lazy { icon("close", stroke = listOf("M6.5 6.5l11 11M17.5 6.5l-11 11")) }

    val Play: ImageVector by lazy { icon("play", fill = listOf("M8 5.5v13l10.5-6.5z")) }

    val Pause: ImageVector by lazy { icon("pause", fill = listOf("M8 5h3v14H8zM13 5h3v14h-3z")) }

    val Chevron: ImageVector by lazy { icon("chevron", stroke = listOf("M9.5 6l6 6-6 6")) }

    /** Range of motion: a goniometer. */
    val Angle: ImageVector by lazy { icon("angle", stroke = listOf("M4 19.5h16M4 19.5L15.5 6", "M10.5 19.5a6.5 6.5 0 0 0-2.3-5")) }

    /** Muscle strength: a dumbbell. */
    val Strength: ImageVector by lazy { icon("strength", stroke = listOf("M6.5 7.5v9M17.5 7.5v9M3.5 10v4M20.5 10v4M6.5 12h11")) }

    val Apple: ImageVector by lazy {
        icon(
            "apple",
            stroke =
            listOf(
                "M12 8.2c-1.6-1.4-5.5-1.6-6.2 2.4-.6 3.6 1.9 8.4 4 8.4 1 0 1.3-.5 2.2-.5s1.2.5 2.2.5c2.1 0 4.6-4.8 4-8.4-.7-4-4.6-3.8-6.2-2.4z",
                "M12 8V5.5c.6-1 1.6-1.6 2.8-1.6",
            ),
        )
    }

    val Check: ImageVector by lazy { icon("check", stroke = listOf("M5 12.5l4.5 4.5L19 7.5")) }

    /** Somebody needs to act. */
    val Attention: ImageVector by lazy { icon("attention", stroke = listOf("M12 4l9 15.5H3z", "M12 10v4M12 17.2v.3")) }

    /** Stop: pain, errors. */
    val Stop: ImageVector by lazy { icon("stop", stroke = listOf("M8.3 3h7.4L21 8.3v7.4L15.7 21H8.3L3 15.7V8.3z", "M12 7.5v5.5M12 16.3v.3")) }

    val Info: ImageVector by lazy { icon("info", stroke = listOf(circle(12f, 12f, 8.5f), "M12 11v5.5M12 7.8v.3")) }

    val Sensor: ImageVector by lazy {
        icon(
            "sensor",
            stroke = listOf("M8 8a5.7 5.7 0 0 0 0 8M16 8a5.7 5.7 0 0 1 0 8M5.2 5.2a9.6 9.6 0 0 0 0 13.6M18.8 5.2a9.6 9.6 0 0 1 0 13.6"),
            fill = listOf(circle(12f, 12f, 2.2f)),
        )
    }

    /** What the app only estimates. */
    val Pencil: ImageVector by lazy { icon("pencil", stroke = listOf("M15.5 4.5l4 4L9 19H5v-4z", "M13 7l4 4")) }

    val Up: ImageVector by lazy { icon("up", stroke = listOf("M12 18.5V6M6.5 11.5L12 6l5.5 5.5")) }

    val Down: ImageVector by lazy { icon("down", stroke = listOf("M12 5.5V18M6.5 12.5L12 18l5.5-5.5")) }

    val Same: ImageVector by lazy { icon("same", stroke = listOf("M5.5 10h13M5.5 14h13")) }

    /** The MMT test: a clipboard with a tick. */
    val Test: ImageVector by lazy {
        icon(
            "test",
            stroke =
            listOf(
                "M8 4.5H6.5A1.5 1.5 0 0 0 5 6v13a1.5 1.5 0 0 0 1.5 1.5h11A1.5 1.5 0 0 0 19 19V6a1.5 1.5 0 0 0-1.5-1.5H16",
                "M9 3.5h6v3H9z",
                "M9 13.5l2 2 4-4",
            ),
        )
    }

    /** A massage of the arm: an open hand. */
    val Hand: ImageVector by lazy {
        icon(
            "hand",
            stroke =
            listOf(
                "M8 14.5V6.8a1.3 1.3 0 0 1 2.6 0v4.7",
                "M10.6 11V5.3a1.3 1.3 0 0 1 2.6 0V11",
                "M13.2 11V6.3a1.3 1.3 0 0 1 2.6 0v5.2",
                "M15.8 11.5V8.8a1.3 1.3 0 0 1 2.6 0v5.4a6.3 6.3 0 0 1-6.3 6.3h-.8a6.2 6.2 0 0 1-4.9-2.4l-2.7-3.6a1.35 1.35 0 0 1 2.1-1.7L8 14.5",
            ),
        )
    }

    /** The day's exercises all done. */
    val Trophy: ImageVector by lazy {
        icon(
            "trophy",
            stroke = listOf("M8 4.5h8V10a4 4 0 0 1-8 0z", "M8 6H5.5v1.5a3 3 0 0 0 2.8 3", "M16 6h2.5v1.5a3 3 0 0 1-2.8 3", "M12 14v3.5", "M8.5 20h7"),
        )
    }

    val Lock: ImageVector by lazy {
        icon(
            "lock",
            stroke =
            listOf(
                "M7 11h10a1.5 1.5 0 0 1 1.5 1.5v6A1.5 1.5 0 0 1 17 20H7a1.5 1.5 0 0 1-1.5-1.5v-6A1.5 1.5 0 0 1 7 11z",
                "M8.5 11V8a3.5 3.5 0 0 1 7 0v3",
                "M12 14.5v2",
            ),
        )
    }
}

/** A circle as path data (the design draws some icons with SVG circles). */
private fun circle(
    cx: Float,
    cy: Float,
    r: Float,
): String = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun icon(
    name: String,
    stroke: List<String> = emptyList(),
    fill: List<String> = emptyList(),
): ImageVector = ImageVector
    .Builder(name, 24.dp, 24.dp, 24f, 24f)
    .apply {
        for (d in stroke) {
            addPath(
                PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        for (d in fill) addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
    }.build()
