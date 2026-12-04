package com.kinetism.data.repo

import androidx.room.withTransaction
import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.ClaimStatus
import com.kinetism.data.backend.KinetismBackend
import com.kinetism.data.backend.NewInvite
import com.kinetism.data.backend.PatientChanges
import com.kinetism.data.local.CachedRow
import com.kinetism.data.local.KinetismDatabase
import com.kinetism.data.local.OutboxItem
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.InviteRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NewPatientRow
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.data.quietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

sealed interface SyncState {
    data object Idle : SyncState

    data object Syncing : SyncState

    data class Synced(
        val at: Instant,
    ) : SyncState

    data class Failed(
        val message: String,
        val offline: Boolean,
    ) : SyncState
}

data class FlushResult(
    val uploaded: Int,
    val stoppedBy: BackendException?,
)

/** A measurement attempt: the provisional grade and the measured angles, uploaded together. */
@Serializable
data class AttemptUpload(
    val assessment: MmtAssessmentRow,
    val measurement: MeasurementRow,
)

/**
 * Single source of truth for the UI. Reads come from the local cache (so every screen
 * works offline); patient recordings are written to the cache and the outbox in one
 * transaction and uploaded later; physiotherapist decisions go straight to the server.
 */
class KinetismRepository(
    val backend: KinetismBackend,
    private val db: KinetismDatabase,
    private val scope: CoroutineScope,
    private val requestSync: () -> Unit,
    private val clock: () -> Instant = Instant::now,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }
    private val cache = db.cache()
    private val outbox = db.outbox()
    private val flushLock = Mutex()
    private val refreshLock = Mutex()
    private var realtimeJob: Job? = null

    private val sync = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = sync.asStateFlow()

    val outboxItems: Flow<List<OutboxItem>> = outbox.observeAll()

    private fun <T> Flow<List<CachedRow>>.decode(serializer: KSerializer<T>): Flow<List<T>> = map { rows -> rows.mapNotNull { runCatching { json.decodeFromString(serializer, it.json) }.getOrNull() } }

    fun patients(): Flow<List<PatientRow>> = cache.observe(PATIENTS).decode(PatientRow.serializer()).map { list -> list.sortedBy { it.fullName.lowercase() } }

    fun patient(id: String): Flow<PatientRow?> = patients().map { list -> list.firstOrNull { it.id == id } }

    /** The signed-in patient's own record (null until a physiotherapist invitation links it). */
    fun ownPatient(userId: String): Flow<PatientRow?> = patients().map { list -> list.firstOrNull { it.userId == userId } }

    fun assessments(patientId: String): Flow<List<MmtAssessmentRow>> = cache.observeForPatient(ASSESSMENTS, patientId).decode(MmtAssessmentRow.serializer())

    fun allAssessments(): Flow<List<MmtAssessmentRow>> = cache.observe(ASSESSMENTS).decode(MmtAssessmentRow.serializer())

    fun measurements(patientId: String): Flow<List<MeasurementRow>> = cache.observeForPatient(MEASUREMENTS, patientId).decode(MeasurementRow.serializer())

    fun plans(patientId: String): Flow<List<PlanRow>> = cache.observeForPatient(PLANS, patientId).decode(PlanRow.serializer())

    fun allPlans(): Flow<List<PlanRow>> = cache.observe(PLANS).decode(PlanRow.serializer())

    fun gameSessions(patientId: String): Flow<List<GameSessionRow>> = cache.observeForPatient(GAMES, patientId).decode(GameSessionRow.serializer())

    fun allGameSessions(): Flow<List<GameSessionRow>> = cache.observe(GAMES).decode(GameSessionRow.serializer())

    fun notifications(): Flow<List<NotificationRow>> = cache.observe(NOTIFICATIONS).decode(NotificationRow.serializer())

    fun invites(): Flow<List<InviteRow>> = cache.observe(INVITES).decode(InviteRow.serializer())

    /** Upload queued work, then replace the cache with what the server says. */
    suspend fun refresh(): Boolean = refreshLock.withLock {
        sync.value = SyncState.Syncing
        try {
            flushOutbox()
            coroutineScope {
                val profile = async { backend.fetchProfile() }
                val patients = async { backend.fetchPatients() }
                val assessments = async { backend.fetchAssessments() }
                val measurements = async { backend.fetchMeasurements() }
                val plans = async { backend.fetchPlans() }
                val games = async { backend.fetchGameSessions() }
                val notifications = async { backend.fetchNotifications() }
                val invites = async { runCatching { backend.fetchInvites() }.getOrDefault(emptyList()) }
                profile.await()
                replace(PATIENTS, patients.await().map(::patientRow))
                replace(ASSESSMENTS, assessments.await().map { assessmentRow(it, pending = false) })
                replace(MEASUREMENTS, measurements.await().map { measurementRow(it, pending = false) })
                replace(PLANS, plans.await().map(::planRow))
                replace(GAMES, games.await().map { gameRow(it, pending = false) })
                replace(NOTIFICATIONS, notifications.await().map(::notificationRow))
                replace(INVITES, invites.await().map(::inviteRow))
            }
            sync.value = SyncState.Synced(clock())
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            sync.value = SyncState.Failed(e.message ?: "Sync failed", offline = e is BackendException.Offline)
            false
        }
    }

    private suspend fun replace(
        kind: String,
        rows: List<CachedRow>,
    ) = cache.replace(kind, rows)

    /** Uploads queued items in order. Stops at the first retryable failure; rejected items are parked. */
    suspend fun flushOutbox(): FlushResult = flushLock.withLock {
        var uploaded = 0
        while (true) {
            val item = outbox.next() ?: break
            try {
                upload(item)
                outbox.delete(item.id)
                kindsOf(item.type).forEach { cache.markSynced(it, item.rowKey) }
                uploaded++
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendException) {
                val parked = !(e.retryable || e is BackendException.Unauthorized || e is BackendException.NotConfigured)
                outbox.update(item.copy(attempts = item.attempts + 1, lastError = e.message, failed = parked))
                if (!parked) return@withLock FlushResult(uploaded, e)
            }
        }
        FlushResult(uploaded, null)
    }

    private suspend fun upload(item: OutboxItem) {
        when (item.type) {
            TYPE_ATTEMPT -> {
                val attempt = json.decodeFromString(AttemptUpload.serializer(), item.payload)
                val stored = backend.upsertAssessment(attempt.assessment)
                backend.insertMeasurement(attempt.measurement.copy(assessmentId = stored.id))
                cache.upsert(listOf(assessmentRow(stored, pending = false)))
            }
            TYPE_GAME -> backend.insertGameSession(json.decodeFromString(GameSessionRow.serializer(), item.payload))
            else -> throw BackendException.Rejected("Unknown upload type ${item.type}")
        }
    }

    suspend fun retryFailedUploads() {
        outbox.retryFailed()
        requestSync()
    }

    /** Saves a measurement attempt on the phone at once; it uploads when there is a connection. */
    suspend fun recordAttempt(
        assessment: MmtAssessmentRow,
        measurement: MeasurementRow,
    ) {
        require(assessment.clientId == measurement.clientId) { "attempt rows share one client_id" }
        db.withTransaction {
            cache.upsert(listOf(assessmentRow(assessment, pending = true), measurementRow(measurement, pending = true)))
            outbox.insert(
                OutboxItem(
                    type = TYPE_ATTEMPT,
                    rowKey = assessment.clientId,
                    payload = json.encodeToString(AttemptUpload.serializer(), AttemptUpload(assessment, measurement)),
                    createdAtMillis = clock().toEpochMilli(),
                ),
            )
        }
        requestSync()
    }

    /** Saves a finished game round played against an approved plan item. */
    suspend fun saveGameSession(row: GameSessionRow) {
        db.withTransaction {
            cache.upsert(listOf(gameRow(row, pending = true)))
            outbox.insert(
                OutboxItem(
                    type = TYPE_GAME,
                    rowKey = row.clientId,
                    payload = json.encodeToString(GameSessionRow.serializer(), row),
                    createdAtMillis = clock().toEpochMilli(),
                ),
            )
        }
        requestSync()
    }

    suspend fun confirmAssessment(
        clientId: String,
        grade: Int,
        modifier: String?,
        notes: String?,
    ): MmtAssessmentRow {
        val row = backend.confirmAssessment(clientId, grade, modifier, notes)
        cache.upsert(listOf(assessmentRow(row, pending = false)))
        return row
    }

    /** A grade the physiotherapist tested in clinic (no sensor data): stored, then confirmed. */
    suspend fun addClinicGrade(
        assessment: MmtAssessmentRow,
        grade: Int,
        modifier: String?,
        notes: String?,
    ): MmtAssessmentRow {
        backend.upsertAssessment(assessment)
        return confirmAssessment(assessment.clientId, grade, modifier, notes)
    }

    suspend fun proposePlan(
        patientId: String,
        rationale: String?,
        items: List<PlanItemRow>,
    ): PlanRow {
        val plan = backend.proposePlan(patientId, rationale, items)
        cache.upsert(listOf(planRow(plan)))
        return plan
    }

    suspend fun decidePlan(
        planId: String,
        status: String,
        notes: String?,
        validUntil: Instant?,
    ): PlanRow {
        val plan = backend.decidePlan(planId, status, notes, validUntil)
        // Approving expires the previous approved plan on the server: read all plans again.
        try {
            replace(PLANS, backend.fetchPlans().map(::planRow))
        } catch (_: BackendException) {
            cache.upsert(listOf(planRow(plan)))
        }
        return plan
    }

    suspend fun createPatient(row: NewPatientRow): PatientRow {
        val patient = backend.createPatient(row)
        cache.upsert(listOf(patientRow(patient)))
        return patient
    }

    suspend fun updatePatient(
        patientId: String,
        changes: PatientChanges,
    ): PatientRow {
        val patient = backend.updatePatient(patientId, changes)
        cache.upsert(listOf(patientRow(patient)))
        return patient
    }

    suspend fun createInvite(patientId: String): NewInvite {
        val invite = backend.createInvite(patientId)
        refreshInvites()
        return invite
    }

    suspend fun revokeInvite(patientId: String): Int {
        val count = backend.revokeInvite(patientId)
        refreshInvites()
        return count
    }

    private suspend fun refreshInvites() {
        quietly { replace(INVITES, backend.fetchInvites().map(::inviteRow)) }
    }

    suspend fun claimInvite(code: String): ClaimStatus {
        val status = backend.claimInvite(code)
        if (status is ClaimStatus.Linked) refresh()
        return status
    }

    suspend fun sendReminder(
        recipientId: String,
        patientId: String,
        body: String,
    ) = backend.sendReminder(recipientId, patientId, body)

    suspend fun markNotificationRead(notification: NotificationRow) {
        val id = notification.id ?: return
        if (notification.readAt != null) return
        cache.upsert(listOf(notificationRow(notification.copy(readAt = clock().toString()))))
        quietly { backend.markNotificationRead(id) }
    }

    /** Live notifications while the app is in the foreground. */
    fun startRealtime(userId: String) {
        if (realtimeJob?.isActive == true) return
        realtimeJob =
            scope.launch {
                quietly { backend.notificationInserts(userId).collect { cache.upsert(listOf(notificationRow(it))) } }
            }
    }

    fun stopRealtime() {
        realtimeJob?.cancel()
        realtimeJob = null
    }

    /** On sign-out: forget synced data, keep queued uploads for when this person signs in again. */
    suspend fun clearSyncedCache() {
        stopRealtime()
        cache.clearSynced()
    }

    suspend fun pendingUploads(): Int = outbox.count()

    private fun cached(
        kind: String,
        key: String,
        patientId: String?,
        sortKey: String?,
        payload: String,
        pending: Boolean,
    ) = CachedRow(kind, key, patientId, sortKey ?: "", payload, pending)

    private fun patientRow(p: PatientRow) = cached(PATIENTS, p.id, p.id, p.fullName, json.encodeToString(PatientRow.serializer(), p), false)

    private fun assessmentRow(
        a: MmtAssessmentRow,
        pending: Boolean,
    ) = cached(ASSESSMENTS, a.clientId, a.patientId, a.assessedAt, json.encodeToString(MmtAssessmentRow.serializer(), a), pending)

    private fun measurementRow(
        m: MeasurementRow,
        pending: Boolean,
    ) = cached(MEASUREMENTS, m.clientId, m.patientId, m.recordedAt, json.encodeToString(MeasurementRow.serializer(), m), pending)

    private fun planRow(p: PlanRow) = cached(PLANS, p.id, p.patientId, p.createdAt, json.encodeToString(PlanRow.serializer(), p), false)

    private fun gameRow(
        g: GameSessionRow,
        pending: Boolean,
    ) = cached(GAMES, g.clientId, g.patientId, g.recordedAt, json.encodeToString(GameSessionRow.serializer(), g), pending)

    private fun notificationRow(n: NotificationRow) = cached(NOTIFICATIONS, n.id ?: n.hashCode().toString(), n.patientId, n.createdAt, json.encodeToString(NotificationRow.serializer(), n), false)

    private fun inviteRow(i: InviteRow) = cached(INVITES, i.id, i.patientId, i.createdAt, json.encodeToString(InviteRow.serializer(), i), false)

    companion object {
        const val PATIENTS = "patients"
        const val ASSESSMENTS = "mmt_assessments"
        const val MEASUREMENTS = "movement_measurements"
        const val PLANS = "exercise_plans"
        const val GAMES = "game_sessions"
        const val NOTIFICATIONS = "notifications"
        const val INVITES = "patient_invites"

        const val TYPE_ATTEMPT = "attempt"
        const val TYPE_GAME = "game"

        internal fun kindsOf(type: String): List<String> = when (type) {
            TYPE_ATTEMPT -> listOf(ASSESSMENTS, MEASUREMENTS)
            TYPE_GAME -> listOf(GAMES)
            else -> emptyList()
        }
    }
}
