package com.kinetism.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kinetism.data.backend.AuthState
import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.ClaimStatus
import com.kinetism.data.backend.KinetismBackend
import com.kinetism.data.backend.NewInvite
import com.kinetism.data.backend.PatientChanges
import com.kinetism.data.backend.SignUpResult
import com.kinetism.data.local.KinetismDatabase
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
import com.kinetism.data.repo.KinetismRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A scripted server: each call either succeeds or throws the queued failure. */
private class FakeBackend : KinetismBackend {
    override val isDemo = false
    override val authState = MutableStateFlow<AuthState>(AuthState.SignedIn("u1", null, ProfileRow("u1")))
    val failures = ArrayDeque<BackendException>()
    val assessments = mutableListOf<MmtAssessmentRow>()
    val measurements = mutableListOf<MeasurementRow>()
    val games = mutableListOf<GameSessionRow>()
    var patients = listOf<PatientRow>()

    private fun maybeFail() {
        failures.removeFirstOrNull()?.let { throw it }
    }

    override suspend fun signIn(
        email: String,
        password: String,
    ) = Unit

    override suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
    ) = SignUpResult.SignedIn

    override suspend fun signOut() = Unit

    override suspend fun fetchProfile(): ProfileRow {
        maybeFail()
        return ProfileRow("u1")
    }

    override suspend fun fetchPatients() = patients

    override suspend fun fetchAssessments() = assessments.toList()

    override suspend fun fetchMeasurements() = measurements.toList()

    override suspend fun fetchPlans() = emptyList<PlanRow>()

    override suspend fun fetchGameSessions() = games.toList()

    override suspend fun fetchNotifications() = emptyList<NotificationRow>()

    override suspend fun fetchInvites() = emptyList<InviteRow>()

    override suspend fun upsertAssessment(row: MmtAssessmentRow): MmtAssessmentRow {
        maybeFail()
        return assessments.firstOrNull { it.clientId == row.clientId }
            ?: row.copy(id = "server-${row.clientId}").also { assessments += it }
    }

    override suspend fun insertMeasurement(row: MeasurementRow) {
        maybeFail()
        if (measurements.none { it.clientId == row.clientId }) measurements += row
    }

    override suspend fun insertGameSession(row: GameSessionRow) {
        maybeFail()
        if (games.none { it.clientId == row.clientId }) games += row
    }

    override suspend fun confirmAssessment(
        clientId: String,
        grade: Int,
        modifier: String?,
        notes: String?,
    ) = throw UnsupportedOperationException()

    override suspend fun proposePlan(
        patientId: String,
        rationale: String?,
        items: List<PlanItemRow>,
    ) = throw UnsupportedOperationException()

    override suspend fun decidePlan(
        planId: String,
        status: String,
        notes: String?,
        validUntil: Instant?,
    ) = throw UnsupportedOperationException()

    override suspend fun createPatient(row: NewPatientRow) = throw UnsupportedOperationException()

    override suspend fun updatePatient(
        patientId: String,
        changes: PatientChanges,
    ) = throw UnsupportedOperationException()

    override suspend fun createInvite(patientId: String): NewInvite = throw UnsupportedOperationException()

    override suspend fun revokeInvite(patientId: String) = 0

    override suspend fun claimInvite(code: String) = ClaimStatus.Invalid

    override suspend fun sendReminder(
        recipientId: String,
        patientId: String,
        body: String,
    ) = Unit

    override suspend fun markNotificationRead(id: String) = Unit

    override suspend fun registerPushToken(token: String) = Unit

    override fun notificationInserts(userId: String) = emptyFlow<NotificationRow>()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OutboxTest {
    private lateinit var db: KinetismDatabase
    private val backend = FakeBackend()
    private var syncRequests = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, KinetismDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    private fun repository(scope: TestScope) = KinetismRepository(backend, db, scope, { syncRequests++ })

    private fun attempt(id: String): Pair<MmtAssessmentRow, MeasurementRow> = MmtAssessmentRow(clientId = id, patientId = "p1", side = "right", movement = "shoulder_abduction", assessedAt = "2026-12-0${id.last()}T10:00:00Z", provisionalGrade = 2) to
        MeasurementRow(clientId = id, patientId = "p1", movement = "shoulder_abduction", side = "right", peakAngleDeg = 50.0, recordedAt = "2026-12-0${id.last()}T10:00:00Z")

    @Test
    fun anAttemptIsSavedAtOnceAndUploadedWithTheServerAssessmentId() = runTest {
        val repo = repository(this)
        val (a, m) = attempt("a1")
        repo.recordAttempt(a, m)
        assertEquals(1, syncRequests, "an upload is requested")
        assertEquals(listOf("a1"), repo.assessments("p1").first().map { it.clientId }, "visible before any upload")

        val result = repo.flushOutbox()
        assertEquals(1, result.uploaded)
        assertNull(result.stoppedBy)
        assertEquals("server-a1", backend.measurements.single().assessmentId, "the measurement links the stored assessment")
        assertEquals(0, repo.pendingUploads())
    }

    @Test
    fun offlineKeepsTheItemQueuedAndStopsInOrder() = runTest {
        val repo = repository(this)
        attempt("a1").let { repo.recordAttempt(it.first, it.second) }
        attempt("a2").let { repo.recordAttempt(it.first, it.second) }
        backend.failures += BackendException.Offline()

        val result = repo.flushOutbox()
        assertEquals(0, result.uploaded)
        assertTrue(result.stoppedBy is BackendException.Offline)
        val queued = repo.outboxItems.first()
        assertEquals(listOf("a1", "a2"), queued.map { it.rowKey }, "nothing is skipped or reordered")
        assertEquals(1, queued.first().attempts)
        assertFalse(queued.first().failed, "offline is retried, not parked")

        assertEquals(2, repo.flushOutbox().uploaded, "both upload once the connection is back")
        assertEquals(listOf("a1", "a2"), backend.assessments.map { it.clientId })
    }

    @Test
    fun aRejectedItemIsParkedAndDoesNotBlockLaterOnes() = runTest {
        val repo = repository(this)
        attempt("a1").let { repo.recordAttempt(it.first, it.second) }
        attempt("a2").let { repo.recordAttempt(it.first, it.second) }
        backend.failures += BackendException.Rejected("constraint")

        val result = repo.flushOutbox()
        assertEquals(1, result.uploaded, "the second item still uploads")
        val parked = repo.outboxItems.first().single()
        assertEquals("a1", parked.rowKey)
        assertTrue(parked.failed)
        assertEquals("constraint", parked.lastError)

        repo.retryFailedUploads()
        assertEquals(1, repo.flushOutbox().uploaded, "a person can retry a parked item")
    }

    @Test
    fun aRetriedUploadNeverDuplicates() = runTest {
        val repo = repository(this)
        val (a, m) = attempt("a1")
        repo.recordAttempt(a, m)
        // The assessment reached the server, then the connection dropped before the measurement.
        backend.upsertAssessment(a)
        backend.failures += BackendException.Offline()
        repo.flushOutbox()
        repo.flushOutbox()
        assertEquals(1, backend.assessments.size)
        assertEquals(1, backend.measurements.size)
    }

    @Test
    fun refreshReplacesSyncedRowsButKeepsUnsentRecordings() = runTest {
        val repo = repository(this)
        backend.assessments += attempt("a9").first.copy(id = "s9")
        assertTrue(repo.refresh())
        assertEquals(listOf("a9"), repo.assessments("p1").first().map { it.clientId })

        // Offline: the refresh's own upload fails and so does the read.
        backend.failures += BackendException.Offline()
        backend.failures += BackendException.Offline()
        attempt("a1").let { repo.recordAttempt(it.first, it.second) }
        backend.assessments.clear()
        assertFalse(repo.refresh())
        assertEquals(setOf("a1", "a9"), repo.assessments("p1").first().map { it.clientId }.toSet(), "an offline refresh changes nothing")

        assertTrue(repo.refresh())
        assertEquals(listOf("a1"), repo.assessments("p1").first().map { it.clientId }, "a row deleted on the server disappears; the uploaded one stays")
        assertEquals(0, repo.pendingUploads())
    }
}
