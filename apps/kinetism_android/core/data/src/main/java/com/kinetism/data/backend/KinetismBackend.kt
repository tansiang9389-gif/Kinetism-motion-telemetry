package com.kinetism.data.backend

import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.InviteRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NewPatientRow
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.data.model.ProfileRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

/**
 * Everything the app asks of the server. Row Level Security on the server decides what
 * each login can see and change; fetches return everything visible to the caller.
 *
 * Two implementations: [SupabaseBackend] (real server) and the in-memory demo backend,
 * which emulates the database triggers so the demo runs the same app code.
 */
interface KinetismBackend {
    val isDemo: Boolean
    val authState: StateFlow<AuthState>

    suspend fun signIn(
        email: String,
        password: String,
    )

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
    ): SignUpResult

    suspend fun signOut()

    suspend fun fetchProfile(): ProfileRow

    suspend fun fetchPatients(): List<PatientRow>

    suspend fun fetchAssessments(): List<MmtAssessmentRow>

    suspend fun fetchMeasurements(): List<MeasurementRow>

    suspend fun fetchPlans(): List<PlanRow>

    suspend fun fetchGameSessions(): List<GameSessionRow>

    suspend fun fetchNotifications(): List<NotificationRow>

    suspend fun fetchInvites(): List<InviteRow>

    /** Idempotent on `client_id`: a retried upload never duplicates. Returns the stored row. */
    suspend fun upsertAssessment(row: MmtAssessmentRow): MmtAssessmentRow

    /** Idempotent on `client_id`. Only the patient's own login may insert measurements. */
    suspend fun insertMeasurement(row: MeasurementRow)

    /** Idempotent on `client_id`. Accepted only against an item of a currently approved plan. */
    suspend fun insertGameSession(row: GameSessionRow)

    /** Physiotherapist confirms or overrides a grade; the server stamps who and when. */
    suspend fun confirmAssessment(
        clientId: String,
        grade: Int,
        modifier: String?,
        notes: String?,
    ): MmtAssessmentRow

    suspend fun proposePlan(
        patientId: String,
        rationale: String?,
        items: List<PlanItemRow>,
    ): PlanRow

    /** `status` is `approved`, `rejected` or `changes_requested`. */
    suspend fun decidePlan(
        planId: String,
        status: String,
        notes: String?,
        validUntil: Instant?,
    ): PlanRow

    suspend fun createPatient(row: NewPatientRow): PatientRow

    suspend fun updatePatient(
        patientId: String,
        changes: PatientChanges,
    ): PatientRow

    suspend fun createInvite(patientId: String): NewInvite

    suspend fun revokeInvite(patientId: String): Int

    suspend fun claimInvite(code: String): ClaimStatus

    suspend fun sendReminder(
        recipientId: String,
        patientId: String,
        body: String,
    )

    suspend fun markNotificationRead(id: String)

    suspend fun registerPushToken(token: String)

    /** New notifications for the signed-in user while the app is open (Realtime, or nothing). */
    fun notificationInserts(userId: String): Flow<NotificationRow>
}

/** Editable patient fields. Only non-null values are changed. */
data class PatientChanges(
    val fullName: String? = null,
    val affectedSide: String? = null,
    val bicepCm: Double? = null,
    val forearmCm: Double? = null,
    val armLengthCm: Double? = null,
    val clinicalNotes: String? = null,
)
