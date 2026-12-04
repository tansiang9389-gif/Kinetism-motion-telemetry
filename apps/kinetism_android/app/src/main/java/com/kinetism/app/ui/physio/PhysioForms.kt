package com.kinetism.app.ui.physio

import com.kinetism.data.backend.PatientChanges
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NewPatientRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.GradingInput
import com.kinetism.domain.clinical.MmtResult
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.PHONE_APP_DEFAULT_ACCEL_G
import com.kinetism.domain.clinical.RuleBasedGrader
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.allowsModifier
import com.kinetism.domain.clinical.exerciseLevel
import com.kinetism.domain.clinical.suggestItems
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.random.Random

// Validation and row building for the physiotherapist's forms (database limits included).

const val PATIENT_CODE_MAX = 40
const val NAME_MAX = 200
const val NOTES_MAX = 5000
const val REMINDER_MAX = 1000
const val INSTRUCTIONS_MAX = 5000
val REPS_RANGE: IntRange = 1..50
val EXERCISE_LEVELS: IntRange = 1..4

/** Approval periods offered when approving a plan. */
val APPROVAL_DAYS: List<Int> = listOf(30, 60, 90)
const val DEFAULT_APPROVAL_DAYS = 90

/** `grading_method` of a grade tested in clinic: there is no automatic estimate to tell apart. */
const val CLINIC_GRADING_METHOD = "clinician"
const val CLINIC_GRADING_VERSION = "clinic"

/** `PT-` and six random digits; the physiotherapist may change it. */
fun suggestPatientCode(random: Random = Random.Default): String = "PT-" + (1..6).joinToString("") { random.nextInt(10).toString() }

/** A centimetre value typed with a dot or a comma. */
sealed interface CmInput {
    data object Blank : CmInput

    data object Invalid : CmInput

    data class Value(
        val cm: Double,
    ) : CmInput
}

/** Parses [text]; values keep one decimal, as the database stores them. */
fun parseCm(text: String): CmInput {
    val t = text.trim()
    if (t.isEmpty()) return CmInput.Blank
    val value = t.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() } ?: return CmInput.Invalid
    return CmInput.Value(Math.round(value * 10) / 10.0)
}

/** Text for an arm field: "28.5", "28" or blank. */
fun cmText(value: Double?): String = value?.let(::formatNumber).orEmpty()

/** Optional arm measurements; [error] is the first problem (domain `Anthropometrics.validate`). */
data class ArmEntry(
    val bicepCm: Double?,
    val forearmCm: Double?,
    val armLengthCm: Double?,
    val error: String?,
)

fun armEntry(
    bicep: String,
    forearm: String,
    armLength: String,
): ArmEntry {
    val inputs = listOf(parseCm(bicep), parseCm(forearm), parseCm(armLength))
    val values = inputs.map { (it as? CmInput.Value)?.cm }
    if (inputs.any { it is CmInput.Invalid }) {
        return ArmEntry(values[0], values[1], values[2], "Enter arm measurements as numbers in cm, for example 28.5.")
    }
    // Blank fields take the model's defaults, which are in range: only typed values are judged.
    val defaults = Anthropometrics()
    val error =
        Anthropometrics(
            bicepCm = values[0] ?: defaults.bicepCm,
            forearmCm = values[1] ?: defaults.forearmCm,
            armLengthCm = values[2] ?: defaults.armLengthCm,
        ).validate()
    return ArmEntry(values[0], values[1], values[2], error)
}

/** The patient's arm for the load model; missing measurements take the defaults. */
fun armOf(patient: PatientRow?): Anthropometrics {
    val d = Anthropometrics()
    return Anthropometrics(
        bicepCm = patient?.bicepCm ?: d.bicepCm,
        forearmCm = patient?.forearmCm ?: d.forearmCm,
        armLengthCm = patient?.armLengthCm ?: d.armLengthCm,
    )
}

private fun nameError(name: String): String? = when {
    name.isBlank() -> "Enter the patient's full name."
    name.trim().length > NAME_MAX -> "Use at most $NAME_MAX characters."
    else -> null
}

private fun notesError(notes: String): String? = if (notes.trim().length > NOTES_MAX) "Clinical notes can have at most $NOTES_MAX characters." else null

// ------------------------------------------------------------------- new patient

data class NewPatientForm(
    val code: String,
    val fullName: String,
    val side: Side?,
    val bicep: String = "",
    val forearm: String = "",
    val armLength: String = "",
    val notes: String = "",
)

data class NewPatientErrors(
    val code: String? = null,
    val fullName: String? = null,
    val side: String? = null,
    val arm: String? = null,
    val notes: String? = null,
) {
    val any: Boolean get() = listOf(code, fullName, side, arm, notes).any { it != null }
}

fun NewPatientForm.errors(): NewPatientErrors {
    val c = code.trim()
    return NewPatientErrors(
        code =
        when {
            c.isEmpty() -> "Enter a patient code."
            c.length > PATIENT_CODE_MAX -> "Use at most $PATIENT_CODE_MAX characters."
            else -> null
        },
        fullName = nameError(fullName),
        side = if (side == null) "Choose the affected side." else null,
        arm = armEntry(bicep, forearm, armLength).error,
        notes = notesError(notes),
    )
}

/** The insert row, or null while the form has a problem. */
fun NewPatientForm.toRow(createdBy: String): NewPatientRow? {
    if (errors().any) return null
    val arm = armEntry(bicep, forearm, armLength)
    return NewPatientRow(
        patientCode = code.trim(),
        fullName = fullName.trim(),
        affectedSide = side?.key,
        bicepCm = arm.bicepCm,
        forearmCm = arm.forearmCm,
        armLengthCm = arm.armLengthCm,
        clinicalNotes = notes.trim().ifEmpty { null },
        createdBy = createdBy,
    )
}

// -------------------------------------------------------------------- profile edit

data class ProfileForm(
    val fullName: String,
    val side: Side?,
    val bicep: String,
    val forearm: String,
    val armLength: String,
    val notes: String,
) {
    companion object {
        fun of(patient: PatientRow): ProfileForm = ProfileForm(
            fullName = patient.fullName,
            side = patient.affectedSide?.let(Side::fromKey),
            bicep = cmText(patient.bicepCm),
            forearm = cmText(patient.forearmCm),
            armLength = cmText(patient.armLengthCm),
            notes = patient.clinicalNotes.orEmpty(),
        )
    }
}

data class ProfileCheck(
    val changes: PatientChanges?,
    val nameError: String?,
    val armError: String?,
    val notesError: String?,
    /** Measurements that were cleared: the server keeps a value once recorded. */
    val keptNote: String?,
)

fun ProfileForm.check(current: PatientRow): ProfileCheck {
    val arm = armEntry(bicep, forearm, armLength)
    val nameError = nameError(fullName)
    val notesError = notesError(notes)
    val cleared =
        listOfNotNull(
            "bicep".takeIf { current.bicepCm != null && arm.bicepCm == null },
            "forearm".takeIf { current.forearmCm != null && arm.forearmCm == null },
            "arm length".takeIf { current.armLengthCm != null && arm.armLengthCm == null },
        )
    val changes =
        if (nameError == null && arm.error == null && notesError == null) {
            PatientChanges(
                fullName = fullName.trim(),
                affectedSide = side?.key,
                bicepCm = arm.bicepCm,
                forearmCm = arm.forearmCm,
                armLengthCm = arm.armLengthCm,
                clinicalNotes = notes.trim(),
            )
        } else {
            null
        }
    return ProfileCheck(
        changes = changes,
        nameError = nameError,
        armError = arm.error,
        notesError = notesError,
        keptNote = cleared.takeIf { it.isNotEmpty() }?.let { "A recorded ${it.joinToString(", ")} measurement cannot be removed; the previous value is kept." },
    )
}

// -------------------------------------------------------------------------- plans

/** One exercise of a plan being written. */
data class PlanItemDraft(
    val exerciseKey: String,
    val exerciseLevel: Int,
    val assistanceMode: String,
    val included: Boolean,
    val reps: Int,
    val caregiverRequired: Boolean,
    val caregiverInstructions: String,
) {
    val isPassive: Boolean get() = assistanceMode == ASSISTANCE_PASSIVE

    /** A passive exercise always needs a caregiver (database rule). */
    val needsCaregiver: Boolean get() = caregiverRequired || isPassive
}

/** The rule-based suggestion for [level] (1..4), ready to edit. Never includes resistance. */
fun planDrafts(level: Int): List<PlanItemDraft> = suggestItems(level.coerceIn(EXERCISE_LEVELS))
    .filter { it.assistanceMode != ASSISTANCE_SUPERVISED_RESISTANCE }
    .map {
        PlanItemDraft(
            exerciseKey = it.exerciseKey,
            exerciseLevel = it.exerciseLevel.coerceIn(EXERCISE_LEVELS),
            assistanceMode = it.assistanceMode,
            included = true,
            reps = it.reps.coerceIn(REPS_RANGE),
            caregiverRequired = it.caregiverRequired || it.assistanceMode == ASSISTANCE_PASSIVE,
            caregiverInstructions = it.caregiverInstructions,
        )
    }

/** Why the drafts cannot be proposed yet, or null. */
fun planDraftProblem(drafts: List<PlanItemDraft>): String? {
    val chosen = drafts.filter { it.included }
    if (chosen.isEmpty()) return "Choose at least one exercise."
    chosen.firstOrNull { it.reps !in REPS_RANGE }?.let {
        return "${exerciseTitle(it.exerciseKey)}: repetitions must be between ${REPS_RANGE.first} and ${REPS_RANGE.last}."
    }
    chosen.firstOrNull { it.needsCaregiver && it.caregiverInstructions.isBlank() }?.let {
        return "${exerciseTitle(it.exerciseKey)}: add instructions for the caregiver."
    }
    chosen.firstOrNull { it.caregiverInstructions.trim().length > INSTRUCTIONS_MAX }?.let {
        return "${exerciseTitle(it.exerciseKey)}: caregiver instructions can have at most $INSTRUCTIONS_MAX characters."
    }
    return null
}

/** The included drafts as plan items. A passive item always keeps its caregiver. */
fun planItemRows(drafts: List<PlanItemDraft>): List<PlanItemRow> = drafts.filter { it.included }.map {
    PlanItemRow(
        exerciseKey = it.exerciseKey,
        exerciseLevel = it.exerciseLevel,
        assistanceMode = it.assistanceMode,
        prescribedReps = it.reps.coerceIn(REPS_RANGE),
        caregiverRequired = it.needsCaregiver,
        caregiverInstructions = it.caregiverInstructions.trim().takeIf { text -> it.needsCaregiver && text.isNotEmpty() },
    )
}

/** Exercise level suggested from the lowest of the latest confirmed grades (the more limited movement). */
data class LevelSuggestion(
    val level: Int,
    val grade: Int,
    val movement: Movement,
)

fun suggestedLevel(grades: List<MovementGrades>): LevelSuggestion? = grades
    .mapNotNull { g -> g.latestConfirmed?.clinicalGrade?.let { g.movement to it } }
    .minByOrNull { it.second }
    ?.let { (movement, grade) -> LevelSuggestion(exerciseLevel(grade), grade, movement) }

fun defaultRationale(
    level: Int,
    suggestion: LevelSuggestion?,
): String {
    val basis =
        if (suggestion != null && suggestion.level == level) {
            " from the latest confirmed ${suggestion.movement.label.lowercase()} grade ${suggestion.grade}"
        } else {
            ""
        }
    return "Exercise level $level$basis. ${levelMeaning(level)}."
}

enum class PlanDecision(
    val statusKey: String,
    val label: String,
    val needsNotes: Boolean,
) {
    APPROVE("approved", "Approve", false),
    REQUEST_CHANGES("changes_requested", "Request changes", true),
    REJECT("rejected", "Reject", true),
}

/** Rejecting or asking for changes needs a note for the patient. */
fun decisionProblem(
    decision: PlanDecision,
    notes: String,
): String? = when {
    decision.needsNotes && notes.isBlank() -> "Add a note explaining what should change."
    notes.trim().length > NOTES_MAX -> "The note can have at most $NOTES_MAX characters."
    else -> null
}

fun approvalValidUntil(
    now: Instant,
    days: Int,
): Instant = now.plus(Duration.ofDays(days.coerceIn(1, 365).toLong()))

// ---------------------------------------------------------------------- grading

/** The modifier to store: only grades 2 to 4 carry one. */
fun modifierKey(
    grade: Int,
    modifier: GradeModifier?,
): String? = modifier?.takeIf { allowsModifier(grade) }?.key

/** A grade the physiotherapist tested in clinic: no sensor data and no automatic estimate. */
fun clinicAssessment(
    patientId: String,
    side: Side,
    movement: Movement,
    now: Instant,
    clientId: String = UUID.randomUUID().toString(),
): MmtAssessmentRow = MmtAssessmentRow(
    clientId = clientId,
    patientId = patientId,
    side = side.key,
    movement = movement.key,
    assessedAt = now.toString(),
    testPosition = MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY,
    provisionalGrade = null,
    gradingMethod = CLINIC_GRADING_METHOD,
    gradingVersion = CLINIC_GRADING_VERSION,
)

/** The stored automatic estimate and the rule-based reasoning behind it. */
data class GradeExplanation(
    /** What the app suggested when the attempt was recorded. */
    val provisionalGrade: Int?,
    /** The rule-based grader run again on the stored peak angle; null without one. */
    val recomputed: MmtResult?,
) {
    /** The recomputed grade differs from the stored one (posture details are not stored). */
    val differs: Boolean get() = recomputed != null && provisionalGrade != null && recomputed.grade != provisionalGrade

    /** Sensors cannot separate 0 from 1 (palpation) or 4 from 5 (manual resistance). */
    val needsPhysioConfirmation: Boolean
        get() = recomputed?.takeIf { !differs }?.needsPhysioConfirmation ?: provisionalGrade?.let { it == 0 || it >= 3 } ?: false
}

fun explainProvisional(
    assessment: MmtAssessmentRow,
    measurement: MeasurementRow?,
    patient: PatientRow?,
): GradeExplanation {
    val movement = Movement.fromKey(assessment.movement)
    val peak = measurement?.peakAngleDeg?.takeIf { it.isFinite() }
    val recomputed =
        if (movement != null && peak != null) {
            val arm = armOf(patient)
            val force = if (movement == Movement.ELBOW_FLEXION) arm.elbowForceNewtons(peak, PHONE_APP_DEFAULT_ACCEL_G) else 0.0
            RuleBasedGrader.grade(GradingInput(movement, peak, elbowFlexionDeg = null, planeDeg = null, forceN = force, arm = arm))
        } else {
            null
        }
    return GradeExplanation(assessment.provisionalGrade, recomputed)
}
