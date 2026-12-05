package com.kinetism.app.ui.session

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.theme.Kin

/**
 * Controls for the simulator's virtual arm (desktop simulator window): a pad where up is more
 * elevation and right is further forward (plane of elevation), an elbow slider, and the two
 * calibration poses. The arm streams real sensor packets through the same pipeline as Physio_A.
 */
@Composable
fun SimulatorControls(
    arm: LiveArm,
    sim: SimSnapshot,
    modifier: Modifier = Modifier,
) {
    KCard(modifier.fillMaxWidth()) {
        SectionHeader("Simulator", eyebrow = "Virtual arm")
        Text(
            "Drag on the pad to move the arm: up lifts it higher, right moves it forward (left of the side line is behind the body).",
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Muted,
        )
        Spacer(Modifier.height(10.dp))
        SimPad(sim.elevationDeg, sim.planeDeg) { elevation, plane -> arm.simSetAngles(elevationDeg = elevation, planeDeg = plane) }
        Spacer(Modifier.height(6.dp))
        Text(
            "Elevation ${degrees(sim.elevationDeg)} · plane ${degrees(sim.planeDeg)} (0 side, 90 front)",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(10.dp))
        Text("Elbow flexion ${degrees(sim.elbowDeg)}", style = MaterialTheme.typography.bodyMedium)
        val elbow = rememberSliderState(sim.elbowDeg.toFloat(), 0, 0f..LiveArm.SIM_ELBOW_MAX.toFloat())
        // Presets (rest / forward pose) move the virtual arm: keep the slider on it.
        LaunchedEffect(sim.elbowDeg) { elbow.value = sim.elbowDeg.toFloat() }
        Slider(
            state = elbow,
            onValueChange = {
                elbow.value = it
                arm.simSetAngles(elbowDeg = it.toDouble())
            },
            colors = SliderDefaults.colors(thumbColor = Kin.Accent, activeTrackColor = Kin.Accent),
            modifier =
            Modifier.semantics {
                contentDescription = "Simulated elbow flexion"
                stateDescription = degrees(sim.elbowDeg)
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Rest pose", { arm.simRestPose() }, Modifier.weight(1f))
            SecondaryButton("Forward pose", { arm.simForwardPose() }, Modifier.weight(1f))
        }
    }
}

private const val PAD_STEP_DEG = 10.0

@Composable
private fun SimPad(
    elevationDeg: Double,
    planeDeg: Double,
    onChange: (elevationDeg: Double, planeDeg: Double) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val measurer = rememberTextMeasurer()
    val palette = Kin.palette
    val span = LiveArm.SIM_PLANE_MAX - LiveArm.SIM_PLANE_MIN
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .pointerInput(Unit) {
                fun update(position: Offset) {
                    val x = (position.x / size.width).coerceIn(0f, 1f)
                    val y = (position.y / size.height).coerceIn(0f, 1f)
                    change((1f - y) * 180.0, LiveArm.SIM_PLANE_MIN + x * span)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    update(down.position)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        for (c in event.changes) {
                            if (c.pressed) {
                                update(c.position)
                                c.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }.semantics {
                contentDescription = "Simulator arm pad"
                stateDescription = "Elevation ${degrees(elevationDeg)}, plane ${degrees(planeDeg)}"
                customActions =
                    listOf(
                        CustomAccessibilityAction("Raise the arm") {
                            change((elevationDeg + PAD_STEP_DEG).coerceAtMost(180.0), planeDeg)
                            true
                        },
                        CustomAccessibilityAction("Lower the arm") {
                            change((elevationDeg - PAD_STEP_DEG).coerceAtLeast(0.0), planeDeg)
                            true
                        },
                        CustomAccessibilityAction("Move the arm forward") {
                            change(elevationDeg, planeDeg + PAD_STEP_DEG)
                            true
                        },
                        CustomAccessibilityAction("Move the arm back to the side") {
                            change(elevationDeg, planeDeg - PAD_STEP_DEG)
                            true
                        },
                    )
            },
    ) {
        drawRoundRect(palette.raised, cornerRadius = CornerRadius(14.dp.toPx()))
        val label = TextStyle(color = palette.faint, fontSize = 11.sp)

        fun x(plane: Double) = ((plane - LiveArm.SIM_PLANE_MIN) / span * size.width).toFloat()

        fun y(elevation: Double) = ((1.0 - elevation / 180.0) * size.height).toFloat()
        for (e in listOf(45.0, 90.0, 135.0)) {
            drawLine(palette.guide, Offset(0f, y(e)), Offset(size.width, y(e)), strokeWidth = 1.dp.toPx())
            val text = measurer.measure("${e.toInt()}°", label)
            drawText(text, topLeft = Offset(6.dp.toPx(), y(e) - text.size.height - 2.dp.toPx()))
        }
        for ((plane, name) in listOf(0.0 to "side", 90.0 to "front")) {
            drawLine(palette.guide, Offset(x(plane), 0f), Offset(x(plane), size.height), strokeWidth = 1.dp.toPx())
            val text = measurer.measure(name, label)
            drawText(text, topLeft = Offset(x(plane) + 4.dp.toPx(), size.height - text.size.height - 4.dp.toPx()))
        }
        val dot = Offset(x(planeDeg), y(elevationDeg))
        drawCircle(palette.primary.copy(alpha = 0.25f), radius = 22.dp.toPx(), center = dot)
        drawCircle(palette.primary, radius = 10.dp.toPx(), center = dot)
    }
}
