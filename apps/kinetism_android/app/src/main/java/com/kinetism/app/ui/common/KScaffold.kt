package com.kinetism.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kinetism.app.settings.EdgeLine
import com.kinetism.data.repo.SyncState
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import java.time.Duration
import java.time.Instant

/** Whether the demo is running; every screen shows a banner so it is never mistaken for real data. */
val LocalDemo = compositionLocalOf { false }

/** Exit the demo from anywhere (shown on the demo banner). */
val LocalExitDemo = compositionLocalOf<(() -> Unit)?> { null }

const val EDGE_LINE_TAG = "edge-line"

val LocalSnackbar = compositionLocalOf { SnackbarHostState() }

/** The patient's opt-in line for one-sided neglect (Settings); physiotherapist screens never show it. */
val LocalEdgeLine = compositionLocalOf { EdgeLine.OFF }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scrollable: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    bottomBar: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val snackbar = LocalSnackbar.current
    Scaffold(
        modifier = modifier,
        containerColor = Kin.Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Kin.Bg, titleContentColor = Kin.Text),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    }
                },
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
                    }
                },
                actions = actions,
            )
        },
        bottomBar = bottomBar,
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DemoBanner()
                content()
            }
            val edge = LocalEdgeLine.current
            if (edge != EdgeLine.OFF) {
                // A scanning anchor: decorative, so screen readers skip it. Left means the
                // physical left, also in right-to-left languages.
                Box(
                    Modifier
                        .align(if (edge == EdgeLine.LEFT) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
                        .fillMaxHeight()
                        .width(6.dp)
                        .background(Kin.Accent)
                        .testTag(EDGE_LINE_TAG),
                )
            }
        }
    }
}

@Composable
fun DemoBanner() {
    if (!LocalDemo.current) return
    val exit = LocalExitDemo.current
    Banner(
        "DEMO · synthetic patients and simulated sensors. Nothing is sent anywhere, and it is all cleared when you exit.",
        tone = Tone.WARN,
        actionLabel = if (exit != null) "Exit" else null,
        onAction = exit,
    )
}

/** Compact sync status for top bars. */
@Composable
fun SyncPill(
    state: SyncState,
    pending: Int,
    onClick: () -> Unit,
) {
    val (text, tone) =
        when {
            state is SyncState.Syncing -> "Syncing…" to Tone.INFO
            state is SyncState.Failed && state.offline -> (if (pending > 0) "Offline · $pending queued" else "Offline") to Tone.WARN
            state is SyncState.Failed -> "Sync problem" to Tone.ERROR
            pending > 0 -> "$pending to upload" to Tone.WARN
            state is SyncState.Synced -> "Synced ${ago(state.at)}" to Tone.GOOD
            else -> "Sync" to Tone.NEUTRAL
        }
    Pill(text, tone = tone, onClick = onClick, modifier = Modifier.padding(end = 8.dp))
}

fun ago(
    at: Instant,
    now: Instant = Instant.now(),
): String {
    val d = Duration.between(at, now)
    return when {
        d.isNegative || d.seconds < 60 -> "just now"
        d.toMinutes() < 60 -> "${d.toMinutes()} min ago"
        d.toHours() < 24 -> "${d.toHours()} h ago"
        else -> "${d.toDays()} d ago"
    }
}

@Composable
fun rememberSnackbar(): SnackbarHostState = remember { SnackbarHostState() }
