package com.kinetism.app.reports

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.LocalDemo
import com.kinetism.app.ui.progress.InfoLine
import com.kinetism.app.ui.progress.dateTime
import com.kinetism.app.ui.progress.longDate
import com.kinetism.app.ui.progress.percent
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.LoadingBox
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private const val PDF_MIME = "application/pdf"

private sealed interface PdfState {
    data object Idle : PdfState

    data object Writing : PdfState

    data class Ready(
        val report: WrittenReport,
    ) : PdfState

    data class Failed(
        val message: String,
    ) : PdfState
}

/**
 * Progress report: choose a period, check the summary, create the PDF (off the main
 * thread) and share or open it. Works offline from the local cache.
 */
@Composable
fun ReportScreen(
    repository: KinetismRepository,
    patientId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val demo = LocalDemo.current
    val patients by remember(repository) { repository.patients() }.collectAsStateWithLifecycle(initialValue = null)
    val assessments by remember(repository, patientId) { repository.assessments(patientId) }.collectAsStateWithLifecycle(initialValue = null)
    val measurements by remember(repository, patientId) { repository.measurements(patientId) }.collectAsStateWithLifecycle(initialValue = null)
    val games by remember(repository, patientId) { repository.gameSessions(patientId) }.collectAsStateWithLifecycle(initialValue = null)
    val plans by remember(repository, patientId) { repository.plans(patientId) }.collectAsStateWithLifecycle(initialValue = null)
    var range by rememberSaveable { mutableStateOf(ReportRange.LAST_30_DAYS) }
    var pdf by remember { mutableStateOf<PdfState>(PdfState.Idle) }
    var notice by remember { mutableStateOf<String?>(null) }
    val zone = remember { ZoneId.systemDefault() }
    val patient = patients?.firstOrNull { it.id == patientId }
    val report =
        remember(patient, assessments, measurements, games, plans, range, demo) {
            val p = patient
            val a = assessments
            val m = measurements
            val g = games
            val pl = plans
            if (p == null || a == null || m == null || g == null || pl == null) null else assembleReport(p, a, m, g, pl, range, Instant.now(), zone, demo)
        }

    KScaffold(
        title = "Progress report",
        subtitle = patient?.let { "${it.fullName} · ${it.patientCode}" },
        onBack = onBack,
    ) {
        when {
            patients != null && patient == null -> {
                EmptyState("Patient not found", "This patient's record is not on this phone. Go back and sync, then try again.")
            }

            report == null -> {
                LoadingBox(Modifier.height(240.dp), text = "Preparing the report…")
            }

            else -> {
                RangeCard(range, report, enabled = pdf !is PdfState.Writing) {
                    range = it
                    pdf = PdfState.Idle
                    notice = null
                }
                ReportPreview(report)
                PrimaryButton(
                    "Create PDF",
                    onClick = {
                        notice = null
                        pdf = PdfState.Writing
                        val appContext = context.applicationContext
                        scope.launch {
                            pdf =
                                try {
                                    PdfState.Ready(withContext(Dispatchers.IO) { PdfReportWriter.write(appContext, report) })
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    PdfState.Failed(e.message ?: e.javaClass.simpleName)
                                }
                        }
                    },
                    loading = pdf is PdfState.Writing,
                )
                when (val state = pdf) {
                    PdfState.Idle -> Unit

                    PdfState.Writing -> {
                        Text("Creating the PDF…", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
                    }

                    is PdfState.Failed -> {
                        Banner("The PDF could not be created: ${state.message}", tone = Tone.ERROR)
                    }

                    is PdfState.Ready -> {
                        val pages = state.report.pages
                        Banner("PDF ready: ${state.report.file.name} ($pages ${if (pages == 1) "page" else "pages"}).", tone = Tone.GOOD)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SecondaryButton("Share", { notice = shareReport(context, state.report.file) }, Modifier.weight(1f))
                            SecondaryButton("Open", { notice = openReport(context, state.report.file) }, Modifier.weight(1f))
                        }
                    }
                }
                notice?.let { Banner(it, tone = Tone.WARN) }
                Spacer(Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun RangeCard(
    range: ReportRange,
    report: ProgressReport,
    enabled: Boolean,
    onRange: (ReportRange) -> Unit,
) {
    KCard {
        SectionHeader("Period")
        Spacer(Modifier.height(8.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in ReportRange.entries) {
                FilterChip(selected = option == range, onClick = { onRange(option) }, label = { Text(option.label) }, enabled = enabled)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(report.period.label, style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
    }
}

/** What the PDF will contain, in short. */
@Composable
private fun ReportPreview(report: ProgressReport) {
    if (report.demo) Banner("DEMO report: synthetic patient and data. Every PDF page says so.", tone = Tone.WARN)
    KCard {
        SectionHeader("Patient")
        Spacer(Modifier.height(6.dp))
        InfoLine("Name", report.patientName)
        InfoLine("Patient ID", report.patientCode)
        InfoLine("Affected side", report.affectedSide.label)
        InfoLine("Generated", dateTime(report.generatedAt, report.zone))
    }
    if (report.isEmpty) {
        KCard { EmptyState("Nothing recorded in this period", "The PDF will show the current plan only. Choose a longer period to include older records.") }
    }
    KCard {
        SectionHeader("Confirmed grades", eyebrow = "Confirmed by the physiotherapist")
        Spacer(Modifier.height(6.dp))
        if (report.confirmedGrades.isEmpty()) {
            Text("No confirmed grade yet.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
        for (g in report.confirmedGrades) {
            GradeLine(
                grade = g.latest.value.grade,
                label = g.latest.value.label,
                spoken = "Confirmed grade ${g.latest.value.spoken}",
                provisional = false,
                title = "${g.movement.label} · ${g.side?.label ?: "side not recorded"}",
                lines = listOf(g.muscles.joinToString(", ") { it.label }, "${g.latest.value.title} · ${longDate(g.latest.day)}", g.changeText),
            )
        }
    }
    KCard {
        SectionHeader("Provisional estimates", eyebrow = "Not confirmed · awaiting review")
        Spacer(Modifier.height(6.dp))
        if (report.pendingEstimates.isEmpty()) {
            Text("No estimates awaiting confirmation in this period.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        }
        for (e in report.pendingEstimates) {
            GradeLine(
                grade = e.latest.value.grade,
                label = e.latest.value.label,
                spoken = "Provisional estimate ${e.latest.value.spoken}",
                provisional = true,
                title = "${e.movement.label} · ${e.side?.label ?: "side not recorded"}",
                lines = listOf("Provisional estimate ${e.latest.value.label} · ${longDate(e.latest.day)}", if (e.attempts == 1) "1 attempt awaiting review" else "${e.attempts} attempts awaiting review"),
            )
        }
    }
    val a = report.adherence
    KCard {
        SectionHeader("Game adherence")
        Spacer(Modifier.height(6.dp))
        InfoLine("Sessions", a.sessions.toString())
        InfoLine("Sessions per week", String.format(Locale.ROOT, "%.1f", a.sessionsPerWeek))
        InfoLine("Active days", "${a.activeDays} of ${a.periodDays}")
        InfoLine("Average score", a.averageScore?.let(::percent) ?: "–")
        InfoLine("Best score", a.bestScore?.let(::percent) ?: "–")
        InfoLine("Current streak", if (a.currentStreak == 1) "1 day" else "${a.currentStreak} days")
    }
    KCard {
        SectionHeader("Measurements")
        Spacer(Modifier.height(6.dp))
        val count = report.measurements.size
        Text(
            if (count == 0) "No measurements in this period." else "$count measurement(s) with peak angle and torque estimate are listed in the PDF, with a range-of-motion chart.",
            style = MaterialTheme.typography.bodyMedium,
            color = Kin.Muted,
        )
    }
    KCard {
        SectionHeader("Current exercise plan")
        Spacer(Modifier.height(6.dp))
        val plan = report.plan
        if (plan == null) {
            Text("No approved, unexpired plan.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        } else {
            InfoLine("Version", plan.version.toString())
            InfoLine("Valid until", plan.validUntil?.let { longDate(it.atZone(report.zone).toLocalDate()) } ?: "No end date")
            for (item in plan.items) {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${item.dose} · ${item.assistance} · caregiver ${if (item.caregiverRequired) "required" else "not required"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kin.Muted,
                    )
                }
            }
        }
    }
    Text(report.disclaimer, style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
}

@Composable
private fun GradeLine(
    grade: Int,
    label: String,
    spoken: String,
    provisional: Boolean,
    title: String,
    lines: List<String>,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        GradeBadge(grade, Modifier.clearAndSetSemantics { contentDescription = spoken }, label = label, provisional = provisional, size = 44)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            for (line in lines) Text(line, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
        }
    }
}

private fun reportUri(
    context: Context,
    file: File,
): Uri = FileProvider.getUriForFile(context, "${context.packageName}.reports", file)

/** Sends the PDF through the share sheet; returns a message when that is not possible. */
private fun shareReport(
    context: Context,
    file: File,
): String? = try {
    val uri = reportUri(context, file)
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = PDF_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Kinetism progress report")
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(send, "Share progress report"))
    null
} catch (_: ActivityNotFoundException) {
    "No app on this phone can share the PDF."
} catch (_: IllegalArgumentException) {
    "The PDF could not be shared. Create it again."
}

/** Opens the PDF in a viewer; returns a message when none is installed. */
private fun openReport(
    context: Context,
    file: File,
): String? = try {
    val view =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(reportUri(context, file), PDF_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(view)
    null
} catch (_: ActivityNotFoundException) {
    "No PDF viewer is installed. Use Share to send the report to another app."
} catch (_: IllegalArgumentException) {
    "The PDF could not be opened. Create it again."
}
