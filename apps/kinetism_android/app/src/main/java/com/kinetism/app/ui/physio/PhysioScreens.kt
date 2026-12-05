package com.kinetism.app.ui.physio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PhysioDeps
import com.kinetism.app.ui.PhysioNav
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.SyncPill
import com.kinetism.app.ui.common.syncNeedsAttention
import com.kinetism.app.ui.patient.firstName
import com.kinetism.app.ui.progress.printedGrade
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.data.repo.SyncState
import com.kinetism.domain.clinical.Side
import com.kinetism.ui.components.Avatar
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.RoundIconButton
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.AtkinsonNext
import com.kinetism.ui.theme.BarlowSemiCondensed
import com.kinetism.ui.theme.Kin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

/*
 * Physiotherapist screens. This file: the patient list (home). The others are in
 * PatientDetailScreen.kt, ConfirmGradeScreen.kt, PlanScreens.kt and NewPatientScreen.kt;
 * the rules behind them are in PatientFlags.kt, PhysioForms.kt and PhysioText.kt.
 */

/** The repository has no all-patients measurement query: combine the per-patient ones. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun allMeasurements(repository: KinetismRepository): Flow<List<MeasurementRow>> = repository
    .patients()
    .map { patients -> patients.map { it.id } }
    .distinctUntilChanged()
    .flatMapLatest { ids ->
        if (ids.isEmpty()) {
            flowOf(emptyList<MeasurementRow>())
        } else {
            combine(ids.map { repository.measurements(it) }) { lists -> lists.flatMap { it } }
        }
    }

private val GlanceLabel = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp)
private val RowName = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp)
private val RowMeta = TextStyle(fontFamily = AtkinsonNext, fontSize = 13.sp, lineHeight = 18.sp)
private val GradeLetter = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.06.em)
private val GradeNumber = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum")

/**
 * Patients (DESIGN.md), the physiotherapist's first tab: three counts at a glance, search, then
 * the patients who need attention (most urgent first) and those on track, each with the latest
 * confirmed shoulder (S) and elbow (E) grades and chips that say why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhysioHomeScreen(
    deps: PhysioDeps,
    nav: PhysioNav,
) {
    val repo = deps.repository
    val refresher = rememberRefresher(repo)
    val patients by remember(repo) { repo.patients() }.collectAsStateWithLifecycle(initialValue = null)
    val assessments by remember(repo) { repo.allAssessments() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val measurements by remember(repo) { allMeasurements(repo) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val plans by remember(repo) { repo.allPlans() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val games by remember(repo) { repo.allGameSessions() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val outbox by remember(repo) { repo.outboxItems }.collectAsStateWithLifecycle(initialValue = emptyList())
    val sync by repo.syncState.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }

    val zone = remember { ZoneId.systemDefault() }
    val now = remember(patients, assessments, measurements, plans, games, sync) { Instant.now() }
    val overviews =
        remember(patients, assessments, measurements, plans, games, now) {
            PatientFlags.byUrgency(PatientFlags.computeAll(patients.orEmpty(), assessments, measurements, plans, games, now, zone))
        }
    val summary = remember(overviews) { PatientFlags.summary(overviews) }
    val visible = remember(overviews, query) { overviews.filter { PatientFlags.matches(it.patient, query) } }
    val name = firstName(deps.profile.fullName)

    KScaffold(
        title = "Patients",
        subtitle = if (name.isBlank()) greeting(now, zone) else "${greeting(now, zone)}, $name",
        largeTitle = true,
        scrollable = false,
        actions = {
            RoundIconButton(KinIcons.Add, contentDescription = "Add patient", onClick = nav.toNewPatient)
            Avatar(deps.profile.fullName, onClick = nav.toSettings, contentDescription = "Settings")
        },
    ) {
        PullToRefreshBox(
            isRefreshing = refresher.refreshing,
            onRefresh = refresher::refresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (syncNeedsAttention(sync, outbox.size)) item(key = "sync") { SyncPill(sync, outbox.size, refresher::refresh) }
                item(key = "glance") { GlanceTiles(summary) }
                item(key = "search") { SearchPill(query) { query = it.take(60) } }
                when {
                    patients == null || (overviews.isEmpty() && sync is SyncState.Syncing) -> {
                        item(key = "loading") { LoadingRow("Loading patients…") }
                    }

                    overviews.isEmpty() -> {
                        item(key = "empty") {
                            EmptyState(
                                "No patients yet",
                                "Add a patient, then give them an invitation code so they can link the Kinetism app.",
                                action = { PrimaryButton("Add patient", nav.toNewPatient) },
                            )
                        }
                    }

                    visible.isEmpty() -> {
                        item(key = "nomatch") { EmptyState("No match", "No patient name or code contains \"${query.trim()}\".") }
                    }

                    else -> {
                        val (onTrack, attention) = visible.partition { it.onTrack }
                        if (attention.isNotEmpty()) {
                            item(key = "attention-title") { GroupTitle("Needs attention") }
                            item(key = "attention") { PatientGroup(attention) { nav.toPatient(it) } }
                        }
                        if (onTrack.isNotEmpty()) {
                            item(key = "on-track-title") { GroupTitle("On track") }
                            item(key = "on-track") { PatientGroup(onTrack) { nav.toPatient(it) } }
                        }
                    }
                }
            }
        }
    }
}

/** Need attention and plans to review in the attention colour; grades to confirm in ink. */
@Composable
private fun GlanceTiles(summary: PhysioSummary) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        GlanceTile(summary.needAttention, if (summary.needAttention == 1) "Needs attention" else "Need attention", Kin.Warn, tile)
        GlanceTile(summary.pendingPlans, if (summary.pendingPlans == 1) "Plan to review" else "Plans to review", Kin.Warn, tile)
        GlanceTile(summary.unconfirmedGrades, if (summary.unconfirmedGrades == 1) "Grade to confirm" else "Grades to confirm", Kin.Ink, tile)
    }
}

@Composable
private fun GlanceTile(
    count: Int,
    label: String,
    color: Color,
    modifier: Modifier,
) {
    Surface(modifier.semantics(mergeDescendants = true) {}, shape = RoundedCornerShape(20.dp), color = Kin.Surface) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(count.toString(), style = MaterialTheme.typography.displaySmall, color = if (count > 0) color else Kin.Muted)
            Text(label, style = GlanceLabel, color = Kin.Muted)
        }
    }
}

/** The search field as a raised pill: icon, words, and a clear button once something is typed. */
@Composable
private fun SearchPill(
    query: String,
    onQuery: (String) -> Unit,
) {
    val style = MaterialTheme.typography.bodyMedium.copy(color = Kin.Text)
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(Kin.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorationBox = { field ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(Kin.SurfaceHi, RoundedCornerShape(24.dp))
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(KinIcons.Search, contentDescription = null, tint = Kin.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search name or code", style = style, color = Kin.Muted)
                    field()
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) { Icon(KinIcons.Close, contentDescription = "Clear search", tint = Kin.Muted) }
                }
            }
        },
    )
}

@Composable
private fun GroupTitle(title: String) {
    Text(title, Modifier.padding(top = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

/** One tile per group, a hairline between its patients. */
@Composable
private fun PatientGroup(
    overviews: List<PatientOverview>,
    onOpen: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Kin.Surface)) {
        overviews.forEachIndexed { i, overview ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Kin.Hairline)
            PatientRow(overview) { onOpen(overview.patient.id) }
        }
    }
}

@Composable
private fun PatientRow(
    overview: PatientOverview,
    onClick: () -> Unit,
) {
    val p = overview.patient
    val arm = p.affectedSide?.let(Side::fromKey)?.let { "${it.label.lowercase()} arm" } ?: "side not set"
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.fullName, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.fullName, style = RowName)
                Text("${p.patientCode} · $arm", style = RowMeta, color = Kin.Muted)
            }
            Spacer(Modifier.width(8.dp))
            LatestGrades(overview)
        }
        FlagPills(overview)
    }
}

/** The latest confirmed grades, shoulder (S) and elbow (E); never the provisional estimate. */
@Composable
private fun LatestGrades(overview: PatientOverview) {
    val spoken =
        listOf(overview.shoulder to "Shoulder", overview.elbow to "Elbow").joinToString(". ", postfix = ".") { (grades, label) ->
            val latest = grades.latestConfirmed
            val grade = latest?.clinicalGrade
            if (latest != null && grade != null) "$label: confirmed grade ${spokenGrade(grade, modifierOf(latest))}" else "$label: no confirmed grade"
        }
    Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GradeField("S", overview.shoulder)
        GradeField("E", overview.elbow)
    }
}

@Composable
private fun GradeField(
    letter: String,
    grades: MovementGrades,
) {
    val text = grades.latestConfirmed?.let(::confirmedGradeText)?.let(::printedGrade)
    Row {
        Text(letter, Modifier.alignByBaseline(), style = GradeLetter, color = Kin.Muted)
        Spacer(Modifier.width(4.dp))
        Text(text ?: "–", Modifier.alignByBaseline(), style = GradeNumber, color = if (text != null) Kin.Ink else Kin.Muted)
    }
}
