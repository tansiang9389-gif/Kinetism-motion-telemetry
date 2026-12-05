package com.kinetism.app.ui.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.patient.PatientPlans
import com.kinetism.app.ui.patient.ProposePlanCard
import com.kinetism.app.ui.patient.canProposePlan
import com.kinetism.app.ui.patient.gradeMeaning
import com.kinetism.app.ui.patient.levelUp
import com.kinetism.app.ui.patient.patientPlans
import com.kinetism.app.ui.patient.suggestionLevel
import com.kinetism.data.backend.BackendException
import com.kinetism.data.local.OutboxItem
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.MmtResult
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.PHONE_APP_DEFAULT_ACCEL_G
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.mmtTitle
import com.kinetism.domain.kinematics.CalStep
import com.kinetism.domain.sensor.Source
import com.kinetism.sensor.SensorSnapshot
import com.kinetism.ui.body.ArmFigure
import com.kinetism.ui.body.CalibrationPose
import com.kinetism.ui.charts.ChartPoint
import com.kinetism.ui.charts.GradeBar
import com.kinetism.ui.charts.LineChart
import com.kinetism.ui.charts.Series
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.GradeBadge
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.KeyValue
import com.kinetism.ui.components.Pill
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.Reading
import com.kinetism.ui.components.SecondaryButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.StatTile
import com.kinetism.ui.components.StepBar
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import com.kinetism.ui.theme.KinType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale
import java.util.UUID

enum class AssessStage { SETUP, CALIBRATE, LIVE, SUMMARY }

/** One visit of the assessment screen; survives rotation (the live arm itself is app-wide). */
class AssessSession(
    initialSide: Side,
    initialSizes: Anthropometrics?,
) : ViewModel() {
    var stage by mutableStateOf(AssessStage.SETUP)
    var side by mutableStateOf(initialSide)
    var bicep by mutableStateOf(formatCm(initialSizes?.bicepCm))
    var forearm by mutableStateOf(formatCm(initialSizes?.forearmCm))
    var length by mutableStateOf(formatCm(initialSizes?.armLengthCm))
    var editSizes by mutableStateOf(false)

    /** The checked sizes this session's estimates use. */
    var arm by mutableStateOf<Anthropometrics?>(null)
    var sizeError by mutableStateOf<String?>(null)
    var sizeNotice by mutableStateOf<String?>(null)
    val attempts = mutableStateListOf<SessionAttempt>()
    var showResult by mutableStateOf(false)
    var discomfort by mutableStateOf(false)
    var leaving = false

    /** Which test is measured: the MMT test runs two, the shoulder then the elbow. */
    var index by mutableIntStateOf(0)

    /** The degrees behind the live MMT estimate are shown (folded away by default). */
    var showAngles by mutableStateOf(false)

    /**
     * The current test is done: on to the next test of [tests], straight into its live
     * measurement while the calibration holds (desktop `advance_test`), or to the results.
     */
    fun finishTest(
        tests: Int,
        calibrated: Boolean,
    ) {
        showResult = false
        discomfort = false
        if (index + 1 < tests) {
            index += 1
            stage = if (calibrated) AssessStage.LIVE else AssessStage.CALIBRATE
        } else {
            stage = AssessStage.SUMMARY
        }
    }

    fun showSizes(sizes: Anthropometrics) {
        bicep = formatCm(sizes.bicepCm)
        forearm = formatCm(sizes.forearmCm)
        length = formatCm(sizes.armLengthCm)
    }

    fun typedSizes(): Anthropometrics = Anthropometrics(parseCm(bicep), parseCm(forearm), parseCm(length))

    fun update(attempt: SessionAttempt) {
        val index = attempts.indexOfFirst { it.clientId == attempt.clientId }
        if (index >= 0) attempts[index] = attempt
    }
}

/**
 * Check one movement (`shoulder_abduction` or `elbow_flexion`), or run the MMT test ([MMT_TEST]:
 * the shoulder test, then the elbow test, as the desktop's "START YOUR DAY"). Set up the arm,
 * calibrate (desktop two-pose flow), then the live measurement: the MMT estimate graded at the
 * attempt's peak while the patient moves (desktop "Step 5 · Live measurement"), with the degrees
 * folded away under it. Grades are provisional until the physiotherapist confirms them;
 * simulator attempts in a real account are practice only.
 */
@Composable
fun AssessScreen(
    deps: PatientDeps,
    movement: String,
    onBack: () -> Unit,
    onConnectSensor: () -> Unit,
    onDone: () -> Unit,
) {
    val queue = remember(movement) { testQueue(movement) }
    if (queue.isEmpty()) {
        KScaffold(title = "Check my arm", onBack = onBack) {
            EmptyState("Unknown check", "This measurement is not available in the app.")
        }
        return
    }
    val testFlow = queue.size > 1
    val patient = deps.patient
    val repository = deps.repository
    val affected = patient.affectedSide?.let(Side::fromKey)
    val saved = savedArm(patient)
    val session = viewModel { AssessSession(affected ?: Side.DEFAULT, saved) }
    val move = queue[session.index.coerceIn(queue.indices)]
    val arm = rememberLiveArm(deps)
    val live by arm.state.collectAsStateWithLifecycle()
    val sensor by deps.container.sensorHub.snapshot.collectAsStateWithLifecycle()
    val assessmentFlow = remember(repository, patient.id) { repository.assessments(patient.id) }
    val planFlow = remember(repository, patient.id) { repository.plans(patient.id) }
    val assessments by assessmentFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val planRows by planFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val outbox by repository.outboxItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    LaunchedEffect(arm) { arm.setSide(session.side) }
    LaunchedEffect(live.isCalibrated, session.stage) {
        if (session.stage == AssessStage.CALIBRATE && live.isCalibrated) {
            arm.resetPeaks()
            session.stage = AssessStage.LIVE
        } else if (session.stage == AssessStage.LIVE && !live.isCalibrated) {
            session.showResult = false
            session.stage = AssessStage.CALIBRATE
        }
    }

    fun leave(done: Boolean) {
        if (session.leaving) return
        session.leaving = true
        if (done) onDone() else onBack()
    }

    fun back() {
        when (session.stage) {
            AssessStage.SETUP -> leave(done = false)
            AssessStage.CALIBRATE -> session.stage = AssessStage.SETUP
            AssessStage.LIVE -> session.stage = if (session.attempts.isEmpty()) AssessStage.SETUP else AssessStage.SUMMARY
            AssessStage.SUMMARY -> leave(done = true)
        }
    }
    BackHandler { back() }

    val showForm = session.editSizes || saved == null || saved.validate() != null || session.side != (affected ?: session.side)
    val sizes = session.arm ?: saved?.takeIf { it.validate() == null } ?: Anthropometrics()

    fun chooseSide(side: Side) {
        if (side == session.side) return
        session.side = side
        arm.setSide(side)
        // The affected arm's saved sizes come back; another arm keeps the form to be edited for it.
        if (side == affected && saved != null) session.showSizes(saved)
    }

    fun start() {
        val chosen = if (showForm) session.typedSizes() else saved
        val error = chosen.validate()
        if (error != null) {
            session.sizeError = error
            session.editSizes = true
            return
        }
        session.sizeError = null
        session.arm = chosen
        patientArmChanges(patient, session.side, chosen)?.let { changes ->
            scope.launch {
                session.sizeNotice =
                    try {
                        repository.updatePatient(patient.id, changes)
                        null
                    } catch (e: BackendException) {
                        if (e is BackendException.Offline) {
                            "No connection: the arm sizes were not saved with your record, but this check uses them."
                        } else {
                            "The arm sizes were not saved with your record (${e.message}), but this check uses them."
                        }
                    }
            }
        }
        session.stage = if (live.isCalibrated) AssessStage.LIVE else AssessStage.CALIBRATE
        arm.resetPeaks()
    }

    fun record() {
        val state = arm.state.value
        val measure = state.attempt(move, sizes, arm.attemptDurationSeconds())
        val result = gradeAttempt(measure)
        val practice = practiceOnly(state.simulated, deps.isDemo)
        val number = session.attempts.count { it.measure.movement == move } + 1
        val attempt = SessionAttempt(number, UUID.randomUUID().toString(), measure, result, practice)
        session.attempts.add(attempt)
        session.showResult = true
        arm.resetPeaks()
        if (practice) return
        val upload =
            attemptUpload(
                clientId = attempt.clientId,
                patientId = patient.id,
                measure = measure,
                result = result,
                sensorQuality = sensorQuality(sensor.source, sensor.stats),
                simulated = state.simulated,
                at = Instant.now(),
            )
        // The app scope: leaving the screen must never cancel a half-written save.
        deps.container.scope.launch(Dispatchers.Main) {
            val outcome =
                try {
                    repository.recordAttempt(upload.assessment, upload.measurement)
                    attempt.copy(saved = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    attempt.copy(saveError = e.message ?: "this phone could not store it")
                }
            session.update(outcome)
        }
    }

    /** This test is done: the next test of the MMT test, or the results. */
    fun finishTest() {
        session.finishTest(queue.size, live.isCalibrated)
        arm.resetPeaks()
    }

    val nextTest = queue.getOrNull(session.index + 1)
    val finishLabel =
        when {
            nextTest != null -> "Next: ${testName(nextTest)}"
            testFlow -> "See my results"
            else -> "Finish"
        }
    val stageLabel =
        when (session.stage) {
            AssessStage.SETUP -> "set up"
            AssessStage.CALIBRATE -> "calibrate"
            AssessStage.LIVE -> "live measurement"
            AssessStage.SUMMARY -> if (testFlow) "results" else "summary"
        }
    val subtitle =
        if (testFlow && session.stage != AssessStage.SUMMARY) {
            "Test ${session.index + 1} of ${queue.size}: ${testName(move)} · ${session.side.label.lowercase()} arm"
        } else {
            "${session.side.label} arm · $stageLabel"
        }
    KScaffold(title = if (testFlow) "MMT test" else move.label, subtitle = subtitle, onBack = { back() }) {
        if (session.stage != AssessStage.SETUP) {
            session.sizeNotice?.let { Banner(it, tone = Tone.WARN, actionLabel = "OK", onAction = { session.sizeNotice = null }) }
        }
        if (session.stage != AssessStage.SUMMARY) {
            StepBar(
                listOf("Set up", "Calibrate", "Live measurement"),
                current =
                when (session.stage) {
                    AssessStage.SETUP -> 0
                    AssessStage.CALIBRATE -> 1
                    else -> 2
                },
            )
        }
        when (session.stage) {
            AssessStage.SETUP -> {
                SetupStage(
                    heading = if (testFlow) "MMT test" else move.label,
                    about = if (testFlow) "Test 1: lift your arm to the side. Test 2: bend your elbow. Then your results." else movementSubtitle(move),
                    forearmMovement = if (Movement.ELBOW_FLEXION in queue) Movement.ELBOW_FLEXION else move,
                    session = session,
                    affected = affected,
                    saved = saved,
                    showForm = showForm,
                    sensor = sensor,
                    onChooseSide = ::chooseSide,
                    onConnectSensor = onConnectSensor,
                    onContinue = ::start,
                )
            }

            AssessStage.CALIBRATE -> {
                CalibrateStage(live, sensor, arm, deps.isDemo, onConnectSensor)
            }

            AssessStage.LIVE -> {
                LiveStage(
                    move = move,
                    live = live,
                    session = session,
                    arm = arm,
                    sizes = sizes,
                    isDemo = deps.isDemo,
                    outbox = outbox,
                    finishLabel = finishLabel,
                    onRecord = ::record,
                    onFinish = ::finishTest,
                    onSkip = if (testFlow) ::finishTest else null,
                    onConnectSensor = onConnectSensor,
                )
            }

            AssessStage.SUMMARY -> {
                SummaryStage(
                    movements = queue,
                    title = if (testFlow) "MMT results" else "Session summary",
                    side = session.side,
                    affected = affected,
                    attempts = session.attempts,
                    assessments = assessments,
                    plans = remember(planRows) { patientPlans(planRows, Instant.now()) },
                    repository = repository,
                    patient = patient,
                    onDone = { leave(done = true) },
                    onMeasureAgain = {
                        session.showResult = false
                        session.index = 0
                        arm.resetPeaks()
                        session.stage = if (live.isCalibrated) AssessStage.LIVE else AssessStage.CALIBRATE
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SetupStage(
    heading: String,
    about: String,
    forearmMovement: Movement,
    session: AssessSession,
    affected: Side?,
    saved: Anthropometrics?,
    showForm: Boolean,
    sensor: SensorSnapshot,
    onChooseSide: (Side) -> Unit,
    onConnectSensor: () -> Unit,
    onContinue: () -> Unit,
) {
    KCard {
        SectionHeader(heading, eyebrow = "Step 1 · Set up")
        Spacer(Modifier.height(4.dp))
        Text(about, style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        Spacer(Modifier.height(12.dp))
        Text("Arm being measured", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (side in Side.entries) {
                FilterChip(
                    selected = session.side == side,
                    onClick = { onChooseSide(side) },
                    label = { Text(if (side == affected) "${side.label} (affected)" else side.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Kin.AccentDark, selectedLabelColor = Kin.Accent),
                )
            }
        }
        Text(
            when {
                affected == null -> "The arm you measure becomes the affected arm on your record."
                session.side != affected -> "Baseline on the other arm: the affected side stays ${affected.label}."
                else -> "Your affected arm."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Faint,
        )
    }

    KCard {
        SectionHeader("Arm size", eyebrow = "For the load estimates")
        Spacer(Modifier.height(6.dp))
        if (!showForm && saved != null) {
            Text(
                "Bicep ${formatCm(saved.bicepCm)} cm · forearm ${formatCm(saved.forearmCm)} cm · arm length ${formatCm(saved.armLengthCm)} cm",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Saved with your record.", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
            QuietButton("Edit sizes", { session.editSizes = true })
        } else {
            Text(
                when {
                    affected != null && session.side != affected -> "Sizes of the arm you measure now. The affected arm's saved sizes are kept."
                    saved == null -> "Measure the arm with a tape measure. The sizes are saved with your record."
                    else -> "The affected arm's sizes are saved with your record."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(6.dp))
            SizeField("Bicep circumference (cm)", "Mid-upper arm", session.bicep) { session.bicep = it }
            SizeField("Forearm circumference (cm)", "Widest part, just below the elbow", session.forearm) { session.forearm = it }
            SizeField("Arm length (cm)", "Shoulder tip (acromion) to the wrist bone", session.length) { session.length = it }
            QuietButton("Use typical sizes", { session.showSizes(Anthropometrics()) })
        }
        session.sizeError?.let {
            Spacer(Modifier.height(6.dp))
            Banner(it, tone = Tone.ERROR)
        }
    }

    val status = sensorStatus(sensor.source, sensor.state, sensor.stats)
    SensorStatusCard(
        status,
        footer = {
            if (sensor.state.isLive()) {
                QuietButton("Change sensor", onConnectSensor)
            } else {
                PrimaryButton("Connect sensor", onConnectSensor)
            }
        },
    )
    forearmProblem(forearmMovement, sensor.source, sensor.stats.packets > 0 && !sensor.stats.forearmPresent)?.let { Banner(it, tone = Tone.WARN) }
    Text(
        "Sensor placement: the upper-arm sensor on the outside of the upper arm, the forearm sensor on the back of the forearm near the wrist. Sit upright.",
        style = MaterialTheme.typography.bodySmall,
        color = Kin.Muted,
    )
    PrimaryButton("Continue", onContinue)
}

/** Why elbow flexion cannot be measured with this setup, if it cannot. */
private fun forearmProblem(
    move: Movement,
    source: Source,
    forearmSilent: Boolean,
): String? = when {
    move != Movement.ELBOW_FLEXION -> null
    source == Source.WIFI -> "Elbow flexion needs the forearm sensor of the Bluetooth pair. The Wi-Fi sensor measures the upper arm only."
    source == Source.BLUETOOTH && forearmSilent -> "Elbow flexion needs the forearm (slave) sensor. Check that it is on and synced to the master."
    else -> null
}

@Composable
private fun SizeField(
    label: String,
    hint: String,
    value: String,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter { it.isDigit() || it == '.' || it == ',' }.take(6)) },
        label = { Text(label) },
        supportingText = { Text(hint) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CalibrateStage(
    live: LiveArmState,
    sensor: SensorSnapshot,
    arm: LiveArm,
    isDemo: Boolean,
    onConnectSensor: () -> Unit,
) {
    val stats = sensor.stats
    val linkLive = sensor.state.isLive() && (stats.packets == 0L || stats.upperPresent)
    val firstStep = live.step == CalStep.REST || live.step == CalStep.CAPTURING_REST
    val capturing = live.step == CalStep.CAPTURING_REST || live.step == CalStep.CAPTURING_FORWARD
    KCard {
        SectionHeader("Calibrate the sensors", eyebrow = "Step 2 · Calibrate")
        Spacer(Modifier.height(4.dp))
        Text(
            "${live.side.label} arm. Seat the patient upright. Each step needs about one second of holding still.",
            style = MaterialTheme.typography.bodyMedium,
            color = Kin.Muted,
        )
    }
    live.notice?.let { Banner(it, tone = Tone.WARN, actionLabel = "OK", onAction = arm::clearNotice) }
    if (stats.packets > 0 && !stats.upperPresent && sensor.source != Source.SIMULATOR) {
        Banner(
            "The upper-arm (master) sensor sends no orientation, so calibration cannot start. Its IMU is not reporting.",
            tone = Tone.WARN,
        )
    } else if (!linkLive) {
        Banner("Connect a sensor (Bluetooth, Wi-Fi or the simulator) to calibrate.", tone = Tone.WARN)
        PrimaryButton("Connect sensor", onConnectSensor)
    }
    if (live.simulated) SimulatorBanner(isDemo)
    KCard {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(if (firstStep) "1 · Rest" else "1 · Rest ✓", tone = if (firstStep) Tone.INFO else Tone.GOOD)
            Pill("2 · Forward", tone = if (firstStep) Tone.NEUTRAL else Tone.INFO)
        }
        Spacer(Modifier.height(10.dp))
        CalibrationPose(step = if (firstStep) 1 else 2, active = true)
        Spacer(Modifier.height(10.dp))
        Text(
            if (firstStep) {
                "Step 1: arm relaxed and hanging straight down by the side, elbow straight, palm facing the thigh."
            } else {
                "Step 2: raise the arm straight forward (at least 25°, about 60° is ideal), elbow straight. A helper may support the arm."
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        if (!firstStep) Text("Rest pose captured.", style = MaterialTheme.typography.bodyMedium, color = Kin.Good)
        if (live.simulated) {
            Text(
                "Simulator: place the virtual arm with ${if (firstStep) "Rest pose" else "Forward pose"} in the simulator panel below, then capture.",
                style = MaterialTheme.typography.bodySmall,
                color = Kin.Muted,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (capturing) {
            LinearProgressIndicator(
                progress = { live.captureProgress },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = Kin.Accent,
                trackColor = Kin.SurfaceHi,
            )
            Spacer(Modifier.height(6.dp))
            Text("Hold still…", style = MaterialTheme.typography.titleSmall)
            if (live.movingWarning) {
                Text("Movement detected - restarting. Hold still.", style = MaterialTheme.typography.bodyMedium, color = Kin.Warn)
            }
        } else {
            PrimaryButton(
                if (firstStep) "Capture rest pose" else "Capture forward pose",
                { if (firstStep) arm.startRestCapture() else arm.startForwardCapture() },
                enabled = linkLive,
            )
            if (!firstStep) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Skip (elevation only)", { arm.skipForwardPose() }, Modifier.fillMaxWidth())
                Text(
                    "Uses the sensor's mounting to estimate the heading. Elevation stays accurate; the plane check and the games are less precise.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kin.Faint,
                )
            }
        }
        live.message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = Kin.Warn)
        }
        if (live.step != CalStep.REST) QuietButton("Start calibration again", { arm.recalibrate() })
    }
    if (live.simulated) SimulatorControls(arm, live.sim)
}

@Composable
private fun SimulatorBanner(isDemo: Boolean) {
    Banner(
        if (isDemo) {
            "SIMULATOR: not real sensors. In the demo its attempts are saved to the demo only."
        } else {
            "SIMULATOR: not real sensors, results are practice only and never saved."
        },
        tone = Tone.WARN,
    )
}

@Composable
internal fun LiveStage(
    move: Movement,
    live: LiveArmState,
    session: AssessSession,
    arm: LiveArm,
    sizes: Anthropometrics,
    isDemo: Boolean,
    outbox: List<OutboxItem>,
    finishLabel: String,
    onRecord: () -> Unit,
    onFinish: () -> Unit,
    onSkip: (() -> Unit)?,
    onConnectSensor: () -> Unit,
) {
    val practice = practiceOnly(live.simulated, isDemo)
    val attempts = session.attempts.filter { it.measure.movement == move }
    KCard {
        SectionHeader("${move.label} · ${live.side.label} arm", eyebrow = "Step 3 · Live measurement")
        Spacer(Modifier.height(4.dp))
        Text(movementInstructions(move), style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
        QuietButton("Recalibrate", { arm.recalibrate() })
    }
    if (live.simulated) SimulatorBanner(isDemo)
    live.notice?.let { Banner(it, tone = Tone.WARN, actionLabel = "OK", onAction = arm::clearNotice) }
    if (!live.headingMeasured) {
        Text(
            "Rest-only calibration: elevation is accurate; the plane check uses an estimated heading.",
            style = MaterialTheme.typography.bodySmall,
            color = Kin.Faint,
        )
    }
    if (!live.hasLiveData) {
        Banner("No live sensor data. Connect a sensor or start the simulator.", tone = Tone.WARN, actionLabel = "Connect", onAction = onConnectSensor)
    }
    if (move == Movement.ELBOW_FLEXION && live.forearmMissing) {
        Banner(
            if (live.source == Source.WIFI) {
                "Elbow flexion needs the forearm sensor of the Bluetooth pair. The Wi-Fi sensor measures the upper arm only."
            } else {
                "Elbow flexion needs the forearm (slave) sensor. Check that it is on and synced to the master, then press Recalibrate."
            },
            tone = Tone.WARN,
        )
        if (onSkip != null && attempts.isEmpty()) SecondaryButton("Skip the elbow test", onSkip, Modifier.fillMaxWidth())
    }

    val last = attempts.lastOrNull()
    when {
        session.discomfort -> {
            Banner(
                "Test stopped. Rest, and tell your physiotherapist or caregiver about the discomfort. Nothing was saved.",
                tone = Tone.WARN,
            )
            PrimaryButton(
                "Continue when ready",
                {
                    session.discomfort = false
                    arm.resetPeaks()
                },
            )
        }

        session.showResult && last != null -> {
            ResultCard(
                attempt = last,
                outbox = outbox,
                finishLabel = finishLabel,
                onAgain = {
                    session.showResult = false
                    arm.resetPeaks()
                },
                onFinish = onFinish,
            )
        }

        else -> {
            MeasurePanel(move, live, arm, sizes, practice, session, onRecord)
            AngleDetails(move, live, sizes, session.showAngles) { session.showAngles = !session.showAngles }
        }
    }

    if (attempts.isNotEmpty()) AttemptList(attempts, outbox)
    if (live.simulated) SimulatorControls(arm, live.sim)
    if (attempts.isNotEmpty() && !session.showResult) SecondaryButton(finishLabel, onFinish, Modifier.fillMaxWidth())
}

@Composable
private fun MeasurePanel(
    move: Movement,
    live: LiveArmState,
    arm: LiveArm,
    sizes: Anthropometrics,
    practice: Boolean,
    session: AssessSession,
    onRecord: () -> Unit,
) {
    val canRecord = live.hasLiveData && live.current(move) != null && !(move == Movement.ELBOW_FLEXION && live.forearmMissing)
    val attempt = live.attempt(move, sizes)
    val estimate = remember(attempt) { gradeAttempt(attempt) }
    KCard {
        LiveGrade(estimate)
        val pose = live.pose
        if (move == Movement.SHOULDER_ABDUCTION) {
            for (warning in postureWarnings(pose)) {
                Spacer(Modifier.height(6.dp))
                Banner(warning, tone = Tone.WARN)
            }
        }
        Spacer(Modifier.height(12.dp))
        ArmFigure(
            side = live.side,
            elbow = pose?.elbow,
            hand = pose?.hand,
            elevationDeg = pose?.elevationDeg,
            height = 200.dp,
            showArc = false,
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Record attempt", onRecord, enabled = canRecord)
        if (!live.hasLiveData) {
            Text("No live sensor data", style = MaterialTheme.typography.bodyMedium, color = Kin.Warn)
        }
        if (practice) {
            Text("Simulator: practice only, not saved", style = MaterialTheme.typography.bodyMedium, color = Kin.Warn)
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton("Start again", { arm.resetPeaks() }, Modifier.fillMaxWidth())
        QuietButton(
            "I feel discomfort: stop",
            {
                session.discomfort = true
                arm.resetPeaks()
            },
            color = Kin.Warn,
        )
    }
}

/**
 * The live MMT estimate (desktop "Step 5 · Live measurement", its MMT suggestion): the grade a
 * recorded attempt would get now, judged at the attempt's peak, so lowering the arm never lowers
 * it. In pencil, as every estimate; a screen reader hears it each time the grade changes.
 */
@Composable
private fun LiveGrade(result: MmtResult) {
    val grade = result.grade
    val spoken = "Live MMT estimate: grade $grade of 5, ${gradeMeaning(grade)}. An estimate: your physiotherapist checks it."
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = spoken
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TileHeader("Live MMT", KinIcons.Strength, Kin.Pencil, Modifier.weight(1f))
            Pill("Estimate", tone = Tone.PENCIL)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Reading("$grade", "/5", KinType.hero, Kin.Pencil, unitColor = Kin.Muted)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(result.title, style = MaterialTheme.typography.titleLarge)
                Text(gradeMeaning(grade), style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            }
        }
        Spacer(Modifier.height(10.dp))
        GradeBar(grade, provisional = true)
        Spacer(Modifier.height(6.dp))
        Text("Provisional · your physio checks it", style = MaterialTheme.typography.bodySmall, color = Kin.Pencil)
    }
    Spacer(Modifier.height(8.dp))
    Text(result.rationale, style = MaterialTheme.typography.bodySmall, color = Kin.Muted)
    physioNote(result)?.let {
        Spacer(Modifier.height(8.dp))
        Banner(it, tone = Tone.INFO)
    }
}

/** The degrees behind the estimate, folded away by default: the live angle, the attempt's peak, the load and the trace. */
@Composable
private fun AngleDetails(
    move: Movement,
    live: LiveArmState,
    sizes: Anthropometrics,
    open: Boolean,
    onToggle: () -> Unit,
) {
    KCard {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TileHeader("Angle details", KinIcons.Angle, Kin.Accent, Modifier.weight(1f))
            Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = Kin.Accent, modifier = Modifier.padding(start = 8.dp))
        }
        if (open) {
            val current = live.current(move)
            Spacer(Modifier.height(8.dp))
            TileRow(
                first = { StatTile("Now", current?.let { fmt1(it) } ?: "--", it, unit = "°", accent = Kin.Accent) },
                second = { StatTile("Attempt peak", fmt1(live.peak(move)), it, unit = "°") },
            )
            Spacer(Modifier.height(6.dp))
            Text("Typical range 0–${move.normalRangeDeg.toInt()}°", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
            Spacer(Modifier.height(8.dp))
            val angle = current ?: 0.0
            if (move == Movement.SHOULDER_ABDUCTION) {
                KeyValue("Arm load (estimate)", String.format(Locale.ROOT, "%.1f N", sizes.shoulderLoadNewtons(angle)))
                KeyValue("Shoulder torque (estimate)", String.format(Locale.ROOT, "%.1f N·m", sizes.shoulderTorqueNm(angle)))
            } else {
                KeyValue(
                    "Force, phone model (estimate)",
                    String.format(Locale.ROOT, "%.1f N", sizes.elbowForceNewtons(angle, PHONE_APP_DEFAULT_ACCEL_G)),
                )
            }
            Spacer(Modifier.height(12.dp))
            AngleTrace(move, live)
        }
    }
}

/** Two stat tiles side by side, stacked when large text would not fit. */
@Composable
private fun TileRow(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

@Composable
private fun AngleTrace(
    move: Movement,
    live: LiveArmState,
) {
    val points = live.trace(move).map { (t, v) -> ChartPoint(t, v) }
    Text("Last 15 seconds", style = MaterialTheme.typography.labelMedium, color = Kin.Muted)
    Spacer(Modifier.height(4.dp))
    LineChart(
        series = listOf(Series(points, Kin.Accent, move.label, showDots = false)),
        yMin = 0.0,
        yMax = 180.0,
        description = "${move.label} angle over the last 15 seconds",
        xMin = -15.0,
        xMax = 0.0,
        yTicks = listOf(0.0, 45.0, 90.0, 135.0, 180.0),
        yTickLabel = { "${it.toInt()}°" },
        xLabels = listOf(-15.0 to "-15 s", -10.0 to "-10 s", -5.0 to "-5 s", 0.0 to "now"),
        threshold = if (move == Movement.SHOULDER_ABDUCTION) 90.0 else null,
        thresholdLabel = if (move == Movement.SHOULDER_ABDUCTION) "90° test range" else null,
        showLegend = false,
    )
}

@Composable
private fun ResultCard(
    attempt: SessionAttempt,
    outbox: List<OutboxItem>,
    finishLabel: String,
    onAgain: () -> Unit,
    onFinish: () -> Unit,
) {
    val result = attempt.result
    val measure = attempt.measure
    KCard(highlight = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradeBadge(result.grade, provisional = true, size = 60)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("PROVISIONAL ESTIMATE · ATTEMPT ${attempt.number}", style = MaterialTheme.typography.labelMedium, color = Kin.Muted)
                Text("Grade ${result.grade} / 5 (${result.title})", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(result.rationale, style = MaterialTheme.typography.bodyMedium)
        physioNote(result)?.let {
            Spacer(Modifier.height(8.dp))
            Banner(it, tone = Tone.INFO)
        }
        Spacer(Modifier.height(8.dp))
        Text("Your physiotherapist confirms the final grade.", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        KeyValue("Peak angle", degrees(measure.peakDeg, 1))
        KeyValue("Range of motion", degrees(measure.romDeg))
        measure.torqueNm?.let { KeyValue("Shoulder torque at the peak (estimate)", String.format(Locale.ROOT, "%.1f N·m", it)) }
        if (measure.movement == Movement.ELBOW_FLEXION) {
            KeyValue("Force, phone model (estimate)", String.format(Locale.ROOT, "%.1f N", measure.forceN))
        }
        Spacer(Modifier.height(8.dp))
        SaveLine(attempt, outbox)
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Record again", onAgain)
        Spacer(Modifier.height(8.dp))
        SecondaryButton(finishLabel, onFinish, Modifier.fillMaxWidth())
    }
}

@Composable
private fun SaveLine(
    attempt: SessionAttempt,
    outbox: List<OutboxItem>,
) {
    val item = outbox.firstOrNull { it.rowKey == attempt.clientId }
    val (text, good) = attemptSaveText(attempt, queued = item != null, refusedBecause = item?.takeIf { it.failed }?.let { it.lastError ?: "no reason given" })
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (good) Kin.Good else Kin.Warn)
}

@Composable
private fun AttemptList(
    attempts: List<SessionAttempt>,
    outbox: List<OutboxItem>,
) {
    KCard {
        SectionHeader("This session", eyebrow = "${attempts.size} attempt${if (attempts.size == 1) "" else "s"}")
        for (attempt in attempts.asReversed()) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradeBadge(attempt.result.grade, provisional = true, size = 40)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Attempt ${attempt.number} · estimate grade ${attempt.result.grade} · peak ${degrees(attempt.measure.peakDeg)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    SaveLine(attempt, outbox)
                }
            }
        }
    }
}

/**
 * The end of a check: one card per test with its best estimate and any level up (desktop
 * `results.rs`: the confirmed grade, the estimate and the range are never merged), then the
 * plan suggestion.
 */
@Composable
private fun SummaryStage(
    movements: List<Movement>,
    title: String,
    side: Side,
    affected: Side?,
    attempts: List<SessionAttempt>,
    assessments: List<MmtAssessmentRow>,
    plans: PatientPlans,
    repository: KinetismRepository,
    patient: PatientRow,
    onDone: () -> Unit,
    onMeasureAgain: () -> Unit,
) {
    val recorded = attempts.count { !it.practice && it.saveError == null }
    val practice = attempts.count { it.practice }
    SectionHeader(title, eyebrow = "${side.label} arm")
    var anyLevelUp = false
    for (move in movements) {
        val own = attempts.filter { it.measure.movement == move }
        val saved = own.count { !it.practice && it.saveError == null }
        val best = bestProvisional(own)
        val up = levelUp(assessments, move, side)
        anyLevelUp = anyLevelUp || up != null
        KCard(highlight = up != null) {
            SectionHeader(move.label, eyebrow = if (saved == 1) "1 attempt recorded" else "$saved attempts recorded")
            Spacer(Modifier.height(10.dp))
            if (best != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradeBadge(best, provisional = true, size = 52)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Best estimate", style = MaterialTheme.typography.labelMedium, color = Kin.Muted)
                        Text("Grade $best / 5 (${mmtTitle(best)})", style = MaterialTheme.typography.titleMedium)
                        Text("Provisional · your physio checks it", style = MaterialTheme.typography.bodySmall, color = Kin.Pencil)
                    }
                }
            } else {
                Text("Not tested this time.", style = MaterialTheme.typography.bodyMedium, color = Kin.Muted)
            }
            if (up != null) {
                Spacer(Modifier.height(10.dp))
                Pill("LEVEL UP!", tone = Tone.GOOD)
                Spacer(Modifier.height(6.dp))
                Text("Confirmed grade rose from ${up.from} to ${up.to}.", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    if (practice > 0) KeyValue("Simulator practice (not saved)", practice.toString())
    Text(
        "A grade counts once your physiotherapist confirms it. The automatic estimate is provisional.",
        style = MaterialTheme.typography.bodySmall,
        color = Kin.Faint,
    )
    if (!anyLevelUp) {
        Text(
            "No confirmed improvement yet. Keep going; your physiotherapist decides when you level up.",
            style = MaterialTheme.typography.bodyMedium,
            color = Kin.Muted,
        )
    }
    if (canProposePlan(plans)) {
        if (recorded == 0 && practice > 0) {
            Text("Simulator practice does not count towards a plan.", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        }
        ProposePlanCard(repository, patient.id, suggestionLevel(assessments, affected ?: side))
    } else if (plans.current == null && plans.pending.isNotEmpty()) {
        Banner("Your plan is waiting for your physiotherapist's approval.", tone = Tone.INFO)
    }
    PrimaryButton("Done", onDone)
    SecondaryButton("Measure again", onMeasureAgain, Modifier.fillMaxWidth())
}

private fun fmt1(value: Double): String = String.format(Locale.ROOT, "%.1f", value)
