package com.kinetism.app.ui.physio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PhysioDeps
import com.kinetism.app.ui.PhysioNav
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.SyncPill
import com.kinetism.app.ui.patient.firstName
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.data.repo.SyncState
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.StatTile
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
    val notifications by remember(repo) { repo.notifications() }.collectAsStateWithLifecycle(initialValue = emptyList())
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
    val unread = notifications.count { it.readAt == null }

    KScaffold(
        title = "Patients",
        scrollable = false,
        actions = {
            IconButton(onClick = nav.toNotifications) {
                BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString()) } }) {
                    Icon(Icons.Filled.Notifications, contentDescription = if (unread > 0) "Notifications, $unread unread" else "Notifications")
                }
            }
            IconButton(onClick = nav.toSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = refresher.refreshing,
            onRefresh = refresher::refresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "greeting") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val name = firstName(deps.profile.fullName)
                        Text(
                            if (name.isBlank()) greeting(now, zone) else "${greeting(now, zone)}, $name",
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        SyncPill(sync, outbox.size, refresher::refresh)
                    }
                }
                item(key = "summary") { SummaryTiles(summary) }
                item(key = "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(60) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Search name or patient code") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon =
                        if (query.isNotEmpty()) {
                            { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Clear search") } }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                }
                item(key = "header") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Your patients", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        SecondaryButton("Add patient", nav.toNewPatient, icon = Icons.Filled.Add)
                    }
                }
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
                        items(visible, key = { it.patient.id }) { overview ->
                            PatientCard(overview, now, zone) { nav.toPatient(overview.patient.id) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryTiles(summary: PhysioSummary) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        maxItemsInEachRow = 2,
    ) {
        val tile = Modifier.weight(1f)
        StatTile("Patients", summary.patients.toString(), tile)
        StatTile("Need attention", summary.needAttention.toString(), tile, accent = Kin.Warn.takeIf { summary.needAttention > 0 })
        StatTile("Plans to review", summary.pendingPlans.toString(), tile, accent = Kin.Warn.takeIf { summary.pendingPlans > 0 })
        StatTile("Grades to confirm", summary.unconfirmedGrades.toString(), tile, accent = Kin.Warn.takeIf { summary.unconfirmedGrades > 0 })
    }
}

@Composable
private fun PatientCard(
    overview: PatientOverview,
    now: Instant,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val p = overview.patient
    KCard(Modifier.fillMaxWidth(), onClick = onClick, highlight = overview.needsAttention) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.fullName, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOf(p.patientCode, "${sideLabel(p.affectedSide)} side", if (p.linked) "Linked" else "Not linked").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Muted,
                )
                Text("Last activity: ${activityLabel(overview.lastActivity, now, zone)}", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
            }
            Spacer(Modifier.width(10.dp))
            LatestGrade(overview.shoulder, "Shoulder")
            Spacer(Modifier.width(8.dp))
            LatestGrade(overview.elbow, "Elbow")
        }
        if (overview.flags.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlagPills(overview)
        }
    }
}

/** Latest confirmed grade of one movement (never the provisional estimate). */
@Composable
private fun LatestGrade(
    grades: MovementGrades,
    label: String,
) {
    val latest = grades.latestConfirmed
    val grade = latest?.clinicalGrade
    val spoken = if (latest != null && grade != null) "$label: confirmed grade ${spokenGrade(grade, modifierOf(latest))}" else "$label: no confirmed grade"
    Column(
        Modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GradeBadge(grade, label = latest?.let(::confirmedGradeText), size = 40)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Kin.Muted)
    }
}
