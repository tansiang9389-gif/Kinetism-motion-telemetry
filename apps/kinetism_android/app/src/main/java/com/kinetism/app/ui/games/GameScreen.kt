package com.kinetism.app.ui.games

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kinetism.domain.model.GameLevel
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import kotlin.math.ln

private val GOLD = Color(0xFFFFD54F)
private val SCRIM = Color(0xFF0B141A)
private val TEXT_SHADOW = Shadow(Color.Black.copy(alpha = 0.7f), Offset(2f, 2f), 4f)

/**
 * The playing screen: portrait, screen kept on, system bars hidden, the 3D scene full screen
 * with the HUD over it, pause / skip / exit, and the result card at the end.
 */
@Composable
internal fun GameStage(
    session: PlaySession,
    isDemo: Boolean,
    onDone: () -> Unit,
) {
    val spec = session.spec ?: return
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(activity) {
        if (activity != null) {
            if (session.originalOrientation == null) session.originalOrientation = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose {
            // A configuration change recreates the activity: the new one keeps playing upright.
            if (activity != null && !activity.isChangingConfigurations) {
                activity.requestedOrientation = session.originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                session.originalOrientation = null
            }
        }
    }
    DisposableEffect(view, activity) {
        view.keepScreenOn = true
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = false
            if (activity?.isChangingConfigurations != true) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    // A real trip to the background pauses the round; recreating the activity for a configuration change does not.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (activity?.isChangingConfigurations != true) session.pauseForBackground()
    }
    val result = session.result
    BackHandler {
        when {
            result != null -> onDone()
            session.confirmingExit -> session.cancelExit()
            else -> session.requestExit()
        }
    }
    val hud = session.hud
    Box(Modifier.fillMaxSize().background(SCRIM)) {
        SceneCanvas(session, simulated = hud.simulated, description = sceneDescription(spec.level))
        Hud(session, hud, spec, isDemo)
        when {
            result != null -> {
                ResultOverlay(result, isDemo, onPlayAgain = session::playAgain, onDone = onDone)
            }

            hud.countdown != null && !session.paused -> {
                CountdownOverlay(hud.countdown)
            }

            session.paused && !session.confirmingExit -> {
                PausedOverlay(onResume = session::togglePause, onExit = session::requestExit)
            }
        }
        if (session.confirmingExit) {
            AlertDialog(
                onDismissRequest = session::cancelExit,
                title = { Text("Leave this round?") },
                text = { Text("This round will not be saved. You can start it again from the exercise page.") },
                confirmButton = { TextButton(onClick = session::endRound) { Text("Leave round", color = Kin.Warn) } },
                dismissButton = { TextButton(onClick = session::cancelExit) { Text("Keep playing") } },
            )
        }
    }
}

private fun sceneDescription(level: GameLevel): String = when {
    level == GameLevel.APPLE_TRACE -> "3D game: your arm and an apple outline to trace in the air in front of you."
    level.isReach() -> "3D game: your arm and numbered glowing targets around your shoulder."
    else -> "3D game: your arm with a blade, the dotted diagonal path, the start and target rings and the fruit to slice."
}

@Composable
private fun SceneCanvas(
    session: PlaySession,
    simulated: Boolean,
    description: String,
) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val density = LocalDensity.current.density
    val renderer = remember(measurer, density) { GameRenderer(measurer, density) }
    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = description }
            .pointerInput(simulated, density) {
                if (simulated) {
                    // Simulator: the finger moves the virtual hand (desktop: the mouse drives it).
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        session.simTouch(down.position.x, down.position.y)
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            for (change in event.changes) {
                                if (change.pressed) {
                                    session.simTouch(change.position.x, change.position.y)
                                    change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                } else {
                    detectTransformGestures { _, pan, zoom, _ ->
                        session.orbit(-pan.x / density * 0.01, pan.y / density * 0.01)
                        if (zoom != 1f && zoom > 0f) session.zoom(ln(zoom.toDouble()))
                    }
                }
            },
    ) {
        // Reading the frame counter redraws the scene every frame without recomposing.
        if (session.frame >= 0L) renderer.draw(this, session)
    }
}

private val hudText = TextStyle(shadow = TEXT_SHADOW)

/**
 * The HUD over the scene. Upright (phones): stats and points at the top, messages under them, the
 * instruction and the buttons at the bottom, so the middle stays clear for the arm and the fruit.
 * Sideways (tablets, where Android ignores the orientation request): the buttons in a column on the
 * right and the instruction along the bottom.
 */
@Composable
private fun Hud(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
    isDemo: Boolean,
) {
    val finished = session.result != null
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (maxWidth > maxHeight) {
            SidewaysHud(session, hud, spec, isDemo, finished)
        } else {
            UprightHud(session, hud, spec, isDemo, finished)
        }
    }
}

@Composable
private fun BoxScope.UprightHud(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
    isDemo: Boolean,
    finished: Boolean,
) {
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Stats(spec, hud, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) { Points(hud) }
        }
        Notices(session, hud, finished, Modifier.fillMaxWidth())
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SimulatorControls(session, hud, spec, isDemo, finished)
        Instruction(hud, finished, Modifier.fillMaxWidth())
        if (!finished) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton(if (session.paused) "Resume" else "Pause", session::togglePause, Modifier.weight(1f))
                HudButton(skipLabel(spec.level), session::skip, Modifier.weight(1f))
                HudButton("Exit", session::requestExit, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewControl(session, hud)
            }
        }
    }
}

@Composable
private fun BoxScope.SidewaysHud(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
    isDemo: Boolean,
    finished: Boolean,
) {
    Stats(spec, hud, Modifier.align(Alignment.TopStart).widthIn(max = 340.dp))
    Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
        Points(hud)
        if (!finished) {
            // A column on the right edge keeps the top of the scene (the diagonal's target) clear.
            Spacer(Modifier.height(10.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton(if (session.paused) "Resume" else "Pause", session::togglePause)
                HudButton(skipLabel(spec.level), session::skip)
                HudButton("Exit", session::requestExit)
            }
        }
    }
    Notices(session, hud, finished, Modifier.align(Alignment.Center).padding(bottom = 120.dp).widthIn(max = 520.dp))
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SimulatorControls(session, hud, spec, isDemo, finished)
        }
        Box(Modifier.weight(2.4f), contentAlignment = Alignment.BottomCenter) {
            Instruction(hud, finished)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            if (!finished) ViewControl(session, hud)
        }
    }
}

@Composable
private fun Stats(
    spec: RoundSpec,
    hud: HudState,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(spec.title, style = MaterialTheme.typography.labelLarge.merge(hudText), color = Kin.Muted)
        if (hud.progress.isNotEmpty()) Text(hud.progress, style = MaterialTheme.typography.titleMedium.merge(hudText), color = Kin.Text)
        if (hud.score.isNotEmpty()) Text(hud.score, style = MaterialTheme.typography.bodyMedium.merge(hudText), color = Kin.Muted)
        if (hud.combo >= 2) Text("Combo x${hud.combo}", style = MaterialTheme.typography.titleSmall.merge(hudText), color = GOLD)
        hud.shoulder?.let { Text(it, style = MaterialTheme.typography.bodySmall.merge(hudText), color = Kin.Muted) }
    }
}

@Composable
private fun Points(hud: HudState) {
    Text(
        "${hud.points}",
        style = MaterialTheme.typography.displaySmall.merge(hudText),
        color = GOLD,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.semantics { contentDescription = "${hud.points} points" },
    )
    Stars(hud.stars, 22)
}

@Composable
private fun Notices(
    session: PlaySession,
    hud: HudState,
    finished: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hud.waiting && !hud.finished) {
            Text(
                "Waiting for sensor data… (game paused)",
                style = MaterialTheme.typography.titleMedium.merge(hudText),
                color = Kin.Warn,
                textAlign = TextAlign.Center,
            )
        } else {
            hud.tracking?.let {
                Text(it, style = MaterialTheme.typography.titleMedium.merge(hudText), color = Kin.Warn, textAlign = TextAlign.Center)
            }
        }
        if (!hud.calibrated && !finished) {
            HudButton("Recalibrate", session::endRound)
        }
        hud.hold?.let { Text(it, style = MaterialTheme.typography.headlineSmall.merge(hudText), color = Kin.Accent, textAlign = TextAlign.Center) }
        for (line in hud.feedback) {
            Text(line, style = MaterialTheme.typography.titleLarge.merge(hudText), color = Color.White, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SimulatorControls(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
    isDemo: Boolean,
    finished: Boolean,
) {
    if (!hud.simulated) return
    val saved = isDemo && !spec.warmup
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Pill(if (saved) "SIMULATOR · saved to the demo" else "SIMULATOR · practice only, not saved", tone = Tone.WARN)
        if (!finished) {
            FilterChip(
                selected = session.autoPlay,
                onClick = { session.autoPlay = !session.autoPlay },
                label = { Text("Auto-play") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Kin.AccentDark, selectedLabelColor = Kin.Accent),
            )
        }
    }
    if (!finished) {
        Text("Drag on the scene to move the virtual hand", style = MaterialTheme.typography.bodySmall.merge(hudText), color = Kin.Muted)
    }
}

@Composable
private fun Instruction(
    hud: HudState,
    finished: Boolean,
    modifier: Modifier = Modifier,
) {
    if (hud.instruction.isEmpty() || finished) return
    Surface(modifier, color = SCRIM.copy(alpha = 0.72f), shape = RoundedCornerShape(14.dp)) {
        Text(
            hud.instruction,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun ViewControl(
    session: PlaySession,
    hud: HudState,
) {
    HudButton("View: ${CameraView.entries[session.cameraView].label}", session::cycleCamera)
    if (!hud.simulated) {
        Text("Drag to turn the view", style = MaterialTheme.typography.bodySmall.merge(hudText), color = Kin.Faint)
    }
}

@Composable
private fun HudButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = SCRIM.copy(alpha = 0.78f), contentColor = Kin.Text),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Stars(
    stars: Int,
    size: Int,
) {
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "$stars of 3 stars" }) {
        repeat(3) { i ->
            Icon(Icons.Filled.Star, contentDescription = null, tint = if (i < stars) GOLD else Kin.Faint.copy(alpha = 0.6f), modifier = Modifier.size(size.dp))
        }
    }
}

@Composable
private fun CountdownOverlay(seconds: Int) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$seconds", style = TextStyle(fontSize = 110.sp, fontWeight = FontWeight.Bold, shadow = TEXT_SHADOW), color = Color.White)
            Text("Get ready", style = MaterialTheme.typography.titleLarge.merge(hudText), color = Kin.Text)
        }
    }
}

@Composable
private fun PausedOverlay(
    onResume: () -> Unit,
    onExit: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 360.dp).padding(16.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Paused", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            PrimaryButton("Resume", onResume)
            TextButton(onClick = onExit, modifier = Modifier.heightIn(min = 48.dp)) { Text("Exit round", color = Kin.Warn) }
        }
    }
}

@Composable
private fun ResultOverlay(
    result: RoundResult,
    isDemo: Boolean,
    onPlayAgain: () -> Unit,
    onDone: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        KCard(Modifier.widthIn(max = 560.dp).padding(12.dp)) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(result.title, style = MaterialTheme.typography.titleMedium, color = Kin.Muted, textAlign = TextAlign.Center)
                Text(percentText(result.scorePercent), style = MaterialTheme.typography.displaySmall, color = Kin.Accent, fontWeight = FontWeight.Bold)
                Stars(result.stars, 34)
                Text(
                    resultSummary(result.level, result.reps, result.cleanReps, result.accuracyPercent, result.maxElevationDeg, result.points),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kin.Muted,
                    textAlign = TextAlign.Center,
                )
                Text(
                    result.bestBefore?.let { "Best before: ${percentText(it)}" } ?: "First round of this exercise",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                result.unlockLine?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, color = if (result.unlocked) Kin.Good else Kin.Warn, textAlign = TextAlign.Center)
                }
                if (result.streakDays > 0) {
                    Text("🔥 ${result.streakDays}-day streak", style = MaterialTheme.typography.titleSmall, color = Kin.Warn)
                }
                val (saveText, saveColor) =
                    when (val save = result.save) {
                        is SaveState.NotSaved -> save.reason to Kin.Warn
                        SaveState.Saving -> "Saving…" to Kin.Muted
                        SaveState.Saved -> (if (isDemo) "Saved to the demo only." else "Saved. It uploads for your physiotherapist when you are online.") to Kin.Good
                        is SaveState.Failed -> "Not saved: ${save.message}" to Kin.Error
                    }
                Text(saveText, style = MaterialTheme.typography.bodyMedium, color = saveColor, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton("Play again", onPlayAgain, Modifier.weight(1f))
                    SecondaryButton("Done", onDone, Modifier.weight(1f))
                }
            }
        }
    }
}
