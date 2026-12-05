package com.kinetism.app.ui.games

import android.content.pm.ActivityInfo
import android.content.res.Configuration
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kinetism.domain.model.GameLevel
import com.kinetism.ui.charts.AngleFan
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SegmentBar
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import com.kinetism.ui.theme.KinetismTheme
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
    // The game is always black, whatever the app's appearance: the 3D scene is drawn for it.
    KinetismTheme(dark = true) {
        Box(Modifier.fillMaxSize().background(SCRIM)) {
            SceneCanvas(session, simulated = hud.simulated, description = sceneDescription(spec.level))
            Hud(session, hud, spec)
            when {
                result != null -> {
                    ResultOverlay(result, isDemo, onPlayAgain = session::playAgain, onDone = onDone)
                }

                hud.countdown != null && !session.paused -> {
                    CountdownOverlay(hud.countdown)
                }

                session.paused && !session.confirmingExit -> {
                    PauseSheet(session, spec, hud, isDemo)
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

/** Text in the HUD grows with the phone's font size up to this factor, so the bands never cover the scene. */
private const val MAX_HUD_FONT_SCALE = 1.5f

/** Test tags of the HUD's top band (reps and pause) and bottom band (dial, simulator, instruction). */
internal const val HUD_TOP_TAG = "hud-top"
internal const val HUD_BOTTOM_TAG = "hud-bottom"

/**
 * The phone's density with the font scale capped at [MAX_HUD_FONT_SCALE]. It is built from a
 * configuration context, so Android's non-linear font scaling still applies: body text grows,
 * big numbers barely do.
 */
@Composable
private fun hudDensity(): Density {
    val density = LocalDensity.current
    if (density.fontScale <= MAX_HUD_FONT_SCALE) return density
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        val capped = Configuration(configuration).apply { fontScale = MAX_HUD_FONT_SCALE }
        Density(context.createConfigurationContext(capped))
    }
}

/**
 * The quiet HUD over the scene (DESIGN.md): reps with a tally and one pause button at the top,
 * the angle dial and the instruction at the bottom, and no running score while moving: points
 * and stars wait for the result card. Upright (phones) the bands keep the middle clear for the
 * arm and the fruit; sideways (tablets, where Android ignores the orientation request) the dial
 * moves to the bottom right. Pause, skip, the camera view and exit live in the pause sheet.
 */
@Composable
private fun Hud(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
) {
    val finished = session.result != null
    CompositionLocalProvider(LocalDensity provides hudDensity()) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (maxWidth > maxHeight) {
                SidewaysHud(session, hud, spec, finished)
            } else {
                UprightHud(session, hud, spec, finished)
            }
        }
    }
}

@Composable
private fun BoxScope.UprightHud(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
    finished: Boolean,
) {
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().testTag(HUD_TOP_TAG), verticalAlignment = Alignment.Top) {
            Reps(spec, hud, Modifier.weight(1f))
            if (!finished) PauseButton(session)
        }
        Notices(session, hud, finished, Modifier.fillMaxWidth())
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().testTag(HUD_BOTTOM_TAG), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The dial and the simulator share one row, so large text still leaves the scene clear.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                if (!finished) AngleDial(hud)
            }
            SimulatorControls(session, hud, finished, Alignment.End)
        }
        Instruction(session, hud, finished, Modifier.fillMaxWidth())
    }
}

@Composable
private fun BoxScope.SidewaysHud(
    session: PlaySession,
    hud: HudState,
    spec: RoundSpec,
    finished: Boolean,
) {
    Reps(spec, hud, Modifier.align(Alignment.TopStart).widthIn(max = 320.dp).testTag(HUD_TOP_TAG))
    if (!finished) PauseButton(session, Modifier.align(Alignment.TopEnd))
    Notices(session, hud, finished, Modifier.align(Alignment.Center).padding(bottom = 120.dp).widthIn(max = 520.dp))
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().testTag(HUD_BOTTOM_TAG), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomStart) {
            SimulatorControls(session, hud, finished, Alignment.Start)
        }
        Box(Modifier.weight(2.4f), contentAlignment = Alignment.BottomCenter) {
            Instruction(session, hud, finished)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomEnd) {
            if (!finished) AngleDial(hud)
        }
    }
}

/** The exercise, then the rep count with its tally: with the angle and its best, three live numbers. */
@Composable
private fun Reps(
    spec: RoundSpec,
    hud: HudState,
    modifier: Modifier = Modifier,
) {
    val noun = repNoun(spec.level)
    Column(modifier) {
        Text(
            spec.title,
            style = MaterialTheme.typography.titleSmall.merge(hudText),
            color = Kin.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hud.repTotal > 0) {
            Row {
                Text("${hud.repDone}", style = KinType.metric.merge(hudText), color = Kin.Text, modifier = Modifier.alignByBaseline())
                Text("/${hud.repTotal}", style = KinType.metricSmall.merge(hudText), color = Kin.Muted, modifier = Modifier.alignByBaseline())
                Text(
                    noun,
                    style = MaterialTheme.typography.bodyMedium.merge(hudText),
                    color = Kin.Muted,
                    modifier = Modifier.alignByBaseline().padding(start = 8.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            SegmentBar(
                hud.repTotal,
                hud.repDone,
                Modifier.widthIn(max = 160.dp),
                height = 8.dp,
                gap = 5.dp,
                description = "${hud.repDone} of ${hud.repTotal} $noun",
            )
        }
    }
}

/** The one button on the scene: 76 dp, pauses (or resumes) and opens the pause sheet. */
@Composable
private fun PauseButton(
    session: PlaySession,
    modifier: Modifier = Modifier,
) {
    val label = if (session.paused) "Resume" else "Pause"
    Surface(
        onClick = session::togglePause,
        modifier = modifier.size(76.dp).semantics { contentDescription = label },
        shape = CircleShape,
        color = Kin.SurfaceHi.copy(alpha = 0.92f),
        contentColor = Kin.Text,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (session.paused) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(36.dp))
            } else {
                val color = Kin.Text
                Canvas(Modifier.size(28.dp)) {
                    val bar = size.width * 0.3f
                    val radius = CornerRadius(bar / 3f)
                    drawRoundRect(color, topLeft = Offset(size.width * 0.12f, 0f), size = Size(bar, size.height), cornerRadius = radius)
                    drawRoundRect(color, topLeft = Offset(size.width * 0.58f, 0f), size = Size(bar, size.height), cornerRadius = radius)
                }
            }
        }
    }
}

/** The live shoulder angle on a goniometer dial with the round's best: shown only while tracked. */
@Composable
private fun AngleDial(hud: HudState) {
    val live = hud.shoulderDeg ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AngleFan("Shoulder $live degrees, best ${hud.bestDeg ?: live} degrees", radius = 44.dp, live = live.toDouble(), best = hud.bestDeg?.toDouble())
        Column {
            Text("SHOULDER", style = KinType.label.merge(hudText), color = Kin.Muted)
            Text("$live°", style = KinType.angleLive.merge(hudText), color = Kin.Text)
            hud.bestDeg?.let { Text("best $it°", style = MaterialTheme.typography.bodyMedium.merge(hudText), color = Kin.Muted) }
        }
    }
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
            Text(line, style = MaterialTheme.typography.titleLarge.merge(hudText), color = Kin.Text, textAlign = TextAlign.Center)
        }
    }
}

/**
 * The simulator's badge and the Auto-play switch, kept compact so they fit beside the dial;
 * whether simulator rounds are saved is spelt out in the briefing, the pause sheet and the result.
 */
@Composable
private fun SimulatorControls(
    session: PlaySession,
    hud: HudState,
    finished: Boolean,
    alignment: Alignment.Horizontal,
) {
    if (!hud.simulated) return
    Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pill("Simulator", tone = Tone.WARN)
        if (!finished) {
            FilterChip(
                selected = session.autoPlay,
                onClick = { session.autoPlay = !session.autoPlay },
                label = { Text("Auto-play") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Kin.AccentDark, selectedLabelColor = Kin.Accent),
            )
        }
    }
}

/** What to do now; with the simulator under the finger, also how to move the virtual hand. */
@Composable
private fun Instruction(
    session: PlaySession,
    hud: HudState,
    finished: Boolean,
    modifier: Modifier = Modifier,
) {
    if (finished) return
    val hint = if (hud.simulated && !session.autoPlay) "Drag on the scene to move the hand" else null
    if (hud.instruction.isEmpty() && hint == null) return
    Surface(modifier, color = SCRIM.copy(alpha = 0.72f), shape = RoundedCornerShape(20.dp)) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (hud.instruction.isNotEmpty()) {
                Text(hud.instruction, style = MaterialTheme.typography.titleMedium, color = Kin.Text, textAlign = TextAlign.Center)
            }
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Kin.Muted, textAlign = TextAlign.Center) }
        }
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

/**
 * The pause sheet, within thumb reach: Resume, the round's skip (End round / Skip apple), the
 * camera view, Exit, and "It hurts, stop now", which ends the round unsaved in one tap.
 */
@Composable
private fun PauseSheet(
    session: PlaySession,
    spec: RoundSpec,
    hud: HudState,
    isDemo: Boolean,
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        Surface(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(28.dp), color = Kin.Surface, contentColor = Kin.Text) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Paused", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (hud.repTotal > 0) "${hud.repDone} of ${hud.repTotal} ${repNoun(spec.level)} · ${spec.title}" else spec.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kin.Muted,
                )
                if (hud.simulated) {
                    Text(
                        if (isDemo && !spec.warmup) "Simulator: saved to the demo only." else "Simulator: practice only, not saved.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kin.Warn,
                    )
                }
                PrimaryButton("Resume", session::togglePause, icon = Icons.Filled.PlayArrow)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(skipLabel(spec.level), session::skip, Modifier.weight(1f))
                    SecondaryButton("View: ${CameraView.entries[session.cameraView].label}", session::cycleCamera, Modifier.weight(1f))
                }
                SecondaryButton("Exit round", session::requestExit, Modifier.fillMaxWidth())
                Button(
                    onClick = session::stopForPain,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Kin.palette.tinted(Kin.Error), contentColor = Kin.Error),
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("It hurts, stop now", style = MaterialTheme.typography.labelLarge)
                }
                if (!hud.simulated) Text("Drag on the scene to turn the view.", style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
            }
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
