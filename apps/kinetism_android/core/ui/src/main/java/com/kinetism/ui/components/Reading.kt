package com.kinetism.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import com.kinetism.ui.theme.KinType
import kotlin.math.roundToInt

/** Barlow's cap height as a share of its size: the degree sign rises by this much of the size gap. */
private const val DEGREE_RAISE = 0.72f

/**
 * A number and its unit as one reading on one baseline, as on a watch face: "96°", "2/4", "88%".
 * The degree sign rides at the top of the digits; other units sit on the line. The reading's
 * baseline is the digits' own, so a caption beside it can align to it; it is one node for a
 * screen reader.
 */
@Composable
fun Reading(
    value: String,
    unit: String?,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    unitStyle: TextStyle = KinType.unit,
    unitColor: Color = color,
) {
    Layout(
        content = {
            Text(value, color = color, style = style, maxLines = 1)
            if (unit != null) Text(unit, color = unitColor, style = unitStyle, maxLines = 1)
        },
        modifier = modifier.semantics(mergeDescendants = true) {},
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val digits = measurables[0].measure(loose)
        val room = if (loose.hasBoundedWidth) (loose.maxWidth - digits.width).coerceAtLeast(0) else Constraints.Infinity
        val unitText = measurables.getOrNull(1)?.measure(loose.copy(maxWidth = room))
        val baseline = digits[FirstBaseline]
        val unitBaseline = unitText?.get(FirstBaseline) ?: AlignmentLine.Unspecified
        // Intrinsic measurements carry no baselines: the reading is then as tall as its taller
        // part, the digits in every style used, which is also its measured height.
        val aligned = baseline != AlignmentLine.Unspecified && unitBaseline != AlignmentLine.Unspecified
        val sizes = style.fontSize.isSp && unitStyle.fontSize.isSp
        val raise = if (unit == "°" && sizes) ((style.fontSize.toPx() - unitStyle.fontSize.toPx()) * DEGREE_RAISE).roundToInt() else 0
        // The unit's top, with the digits at the top: it shares their baseline, less any raise.
        val unitTop = if (aligned) baseline - unitBaseline - raise else 0
        val shift = (-unitTop).coerceAtLeast(0)
        val width = digits.width + (unitText?.width ?: 0)
        val height = maxOf(digits.height, (unitText?.let { unitTop + it.height } ?: 0)) + shift
        val lines: Map<AlignmentLine, Int> =
            if (baseline == AlignmentLine.Unspecified) emptyMap() else mapOf(FirstBaseline to baseline + shift, LastBaseline to baseline + shift)
        layout(width, height, lines) {
            digits.place(0, shift)
            unitText?.place(digits.width, unitTop + shift)
        }
    }
}
