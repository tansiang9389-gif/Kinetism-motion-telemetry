package com.kinetism.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * Wire shapes of the Supabase tables (supabase/migrations/20261130000001_kinetism_schema.sql).
 * Field names match the columns exactly. Optional server-filled columns are nullable
 * with defaults so the same class can be read back and written (nulls are not sent).
 */

@Serializable
data class ProfileRow(
    val id: String,
    val role: String = ROLE_PATIENT,
    @SerialName("full_name") val fullName: String = "",
) {
    val isPhysio: Boolean get() = role == ROLE_PHYSIO

    companion object {
        const val ROLE_PATIENT = "patient"
        const val ROLE_PHYSIO = "physiotherapist"
    }
}

@Serializable
data class PatientRow(
    val id: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("patient_code") val patientCode: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("affected_side") val affectedSide: String? = null,
    @SerialName("bicep_circumference_cm") val bicepCm: Double? = null,
    @SerialName("forearm_circumference_cm") val forearmCm: Double? = null,
    @SerialName("arm_length_cm") val armLengthCm: Double? = null,
    @SerialName("clinical_notes") val clinicalNotes: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    val linked: Boolean get() = userId != null
}

/** Insert payload for a physiotherapist registering a patient (`patients_insert` policy). */
@Serializable
data class NewPatientRow(
    @SerialName("patient_code") val patientCode: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("affected_side") val affectedSide: String? = null,
    @SerialName("bicep_circumference_cm") val bicepCm: Double? = null,
    @SerialName("forearm_circumference_cm") val forearmCm: Double? = null,
    @SerialName("arm_length_cm") val armLengthCm: Double? = null,
    @SerialName("clinical_notes") val clinicalNotes: String? = null,
    @SerialName("created_by") val createdBy: String,
)

@Serializable
data class AssignmentRow(
    val id: String,
    @SerialName("physio_id") val physioId: String,
    @SerialName("patient_id") val patientId: String,
    val active: Boolean = true,
)

@Serializable
data class MmtAssessmentRow(
    val id: String? = null,
    @SerialName("client_id") val clientId: String,
    @SerialName("patient_id") val patientId: String,
    val side: String,
    val movement: String,
    @SerialName("assessed_at") val assessedAt: String,
    @SerialName("test_position") val testPosition: String = TEST_POSITION_UNSPECIFIED,
    @SerialName("provisional_grade") val provisionalGrade: Int? = null,
    @SerialName("grading_method") val gradingMethod: String = "rule_based",
    @SerialName("grading_version") val gradingVersion: String = "rule-v1",
    val status: String = STATUS_PROVISIONAL,
    @SerialName("clinical_grade") val clinicalGrade: Int? = null,
    @SerialName("clinical_modifier") val clinicalModifier: String? = null,
    @SerialName("confirmed_by") val confirmedBy: String? = null,
    @SerialName("confirmed_at") val confirmedAt: String? = null,
    @SerialName("clinician_notes") val clinicianNotes: String? = null,
    @SerialName("exercise_level") val exerciseLevel: Int? = null,
    @SerialName("recorded_by") val recordedBy: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    val isConfirmed: Boolean get() = status == STATUS_CONFIRMED

    /** The grade to show: the clinician's when confirmed, otherwise the provisional estimate. */
    val displayGrade: Int? get() = if (isConfirmed) clinicalGrade else provisionalGrade

    companion object {
        const val STATUS_PROVISIONAL = "provisional"
        const val STATUS_CONFIRMED = "confirmed"
        const val TEST_POSITION_UNSPECIFIED = "unspecified"
        const val TEST_POSITION_AGAINST_GRAVITY = "against_gravity"
    }
}

@Serializable
data class MeasurementRow(
    val id: String? = null,
    @SerialName("client_id") val clientId: String,
    @SerialName("patient_id") val patientId: String,
    @SerialName("assessment_id") val assessmentId: String? = null,
    val movement: String,
    val side: String,
    @SerialName("peak_angle_deg") val peakAngleDeg: Double? = null,
    @SerialName("rom_deg") val romDeg: Double? = null,
    @SerialName("duration_s") val durationS: Double? = null,
    @SerialName("sensor_quality") val sensorQuality: String = "unknown",
    @SerialName("data_source") val dataSource: String = DATA_SOURCE_LIVE,
    @SerialName("test_position") val testPosition: String = MmtAssessmentRow.TEST_POSITION_UNSPECIFIED,
    @SerialName("torque_estimate_nm") val torqueEstimateNm: Double? = null,
    @SerialName("torque_method") val torqueMethod: String? = null,
    @SerialName("recorded_at") val recordedAt: String,
) {
    companion object {
        const val DATA_SOURCE_LIVE = "live"
        const val DATA_SOURCE_SIMULATOR = "simulator"
        const val TORQUE_METHOD = "arm-model-estimate"
    }
}

@Serializable
data class PlanItemRow(
    val id: String? = null,
    @SerialName("plan_id") val planId: String? = null,
    @SerialName("exercise_key") val exerciseKey: String,
    @SerialName("exercise_level") val exerciseLevel: Int,
    @SerialName("assistance_mode") val assistanceMode: String,
    @SerialName("prescribed_sets") val prescribedSets: Int? = null,
    @SerialName("prescribed_reps") val prescribedReps: Int? = null,
    @SerialName("prescribed_duration_s") val prescribedDurationS: Int? = null,
    @SerialName("rom_min_deg") val romMinDeg: Double? = null,
    @SerialName("rom_max_deg") val romMaxDeg: Double? = null,
    @SerialName("resistance_note") val resistanceNote: String? = null,
    @SerialName("caregiver_required") val caregiverRequired: Boolean = false,
    @SerialName("caregiver_instructions") val caregiverInstructions: String? = null,
    val rationale: String? = null,
)

@Serializable
data class PlanRow(
    val id: String,
    @SerialName("patient_id") val patientId: String,
    val version: Int = 0,
    val status: String,
    val rationale: String? = null,
    @SerialName("proposed_by") val proposedBy: String? = null,
    @SerialName("decided_by") val decidedBy: String? = null,
    @SerialName("decided_at") val decidedAt: String? = null,
    @SerialName("decision_notes") val decisionNotes: String? = null,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("exercise_plan_items") val items: List<PlanItemRow> = emptyList(),
)

@Serializable
data class NewPlanRow(
    @SerialName("patient_id") val patientId: String,
    val rationale: String? = null,
)

@Serializable
data class GameSessionRow(
    val id: String? = null,
    @SerialName("client_id") val clientId: String,
    @SerialName("patient_id") val patientId: String,
    @SerialName("plan_item_id") val planItemId: String,
    @SerialName("game_name") val gameName: String,
    @SerialName("exercise_key") val exerciseKey: String,
    @SerialName("assistance_mode") val assistanceMode: String,
    val reps: Int = 0,
    @SerialName("clean_reps") val cleanReps: Int = 0,
    @SerialName("duration_s") val durationS: Double = 0.0,
    @SerialName("max_angle_deg") val maxAngleDeg: Double? = null,
    @SerialName("rom_deg") val romDeg: Double? = null,
    @SerialName("spatial_score") val spatialScore: Double? = null,
    @SerialName("rotation_score") val rotationScore: Double? = null,
    @SerialName("game_score") val gameScore: Double? = null,
    val results: JsonObject = JsonObject(emptyMap()),
    @SerialName("data_source") val dataSource: String = MeasurementRow.DATA_SOURCE_LIVE,
    @SerialName("recorded_at") val recordedAt: String,
)

@Serializable
data class NotificationRow(
    val id: String? = null,
    @SerialName("recipient_id") val recipientId: String,
    @SerialName("patient_id") val patientId: String? = null,
    val type: String,
    @SerialName("related_table") val relatedTable: String? = null,
    @SerialName("related_id") val relatedId: String? = null,
    val body: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("read_at") val readAt: String? = null,
) {
    companion object {
        const val TYPE_PLAN_PENDING = "plan_pending"
        const val TYPE_APPROVAL_DECISION = "approval_decision"
        const val TYPE_PLAN_CHANGE = "plan_change"
        const val TYPE_REMINDER = "reminder"
        const val TYPE_MESSAGE = "message"
    }
}

/** What a physiotherapist may see of an invitation (never the code or its hash). */
@Serializable
data class InviteRow(
    val id: String,
    @SerialName("patient_id") val patientId: String,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String,
    val status: String,
)
