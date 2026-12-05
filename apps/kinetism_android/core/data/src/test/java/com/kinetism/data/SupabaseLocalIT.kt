package com.kinetism.data

import com.kinetism.data.backend.AuthState
import com.kinetism.data.backend.BackendConfig
import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.ClaimStatus
import com.kinetism.data.backend.ProfileCache
import com.kinetism.data.backend.SignUpResult
import com.kinetism.data.backend.SupabaseBackend
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NewPatientRow
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.ProfileRow
import io.github.jan.supabase.auth.MemorySessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * End-to-end check of [SupabaseBackend] against a LOCAL Supabase stack (`supabase start`
 * with `supabase/seed.sql`). Skipped unless `KINETISM_IT_KEY` (the local anon key) is set:
 *
 *     $env:KINETISM_IT_KEY = "<anon key from supabase status>"
 *     .\gradlew.bat :core:data:testDebugUnitTest --tests "com.kinetism.data.SupabaseLocalIT"
 *
 * It creates synthetic rows with unique codes; `supabase db reset` removes them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SupabaseLocalIT {
    private val url = System.getenv("KINETISM_IT_URL") ?: "http://127.0.0.1:54321"
    private val key = System.getenv("KINETISM_IT_KEY") ?: ""
    private val physioEmail = System.getenv("KINETISM_IT_PHYSIO_EMAIL") ?: "physio@kinetism.local"
    private val password = System.getenv("KINETISM_IT_PASSWORD") ?: "kinetism-local-demo"
    private val scopes = mutableListOf<CoroutineScope>()

    private object NoCache : ProfileCache {
        override fun load(userId: String): ProfileRow? = null

        override fun save(profile: ProfileRow) = Unit

        override fun clear() = Unit
    }

    private fun backend(): SupabaseBackend {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return SupabaseBackend(BackendConfig(url, key), scope, NoCache) { MemorySessionManager() }
    }

    private suspend fun SupabaseBackend.awaitSignedIn(): AuthState.SignedIn = withTimeout(10_000) { authState.first { it is AuthState.SignedIn } as AuthState.SignedIn }

    @After
    fun tearDown() = scopes.forEach { it.cancel() }

    @Test
    fun theWholeClinicalLoopWorksAgainstTheLocalStack() = runBlocking {
        assumeTrue("set KINETISM_IT_KEY to run against a local Supabase stack", key.isNotBlank())
        val stamp = System.currentTimeMillis().toString()

        // Physiotherapist signs in and registers a new patient.
        val physio = backend()
        physio.signIn(physioEmail, password)
        val physioId = physio.awaitSignedIn().userId
        assertTrue(physio.fetchProfile().isPhysio, "the seeded physio has the physiotherapist role")
        assertTrue(physio.fetchPatients().isNotEmpty(), "the seeded patients are assigned to the physio")
        val code = "IT-$stamp"
        val patient = physio.createPatient(NewPatientRow(patientCode = code, fullName = "Integration Test $stamp", affectedSide = "right", createdBy = physioId))
        assertEquals(code, patient.patientCode)
        assertFailsWith<BackendException.Rejected> { physio.createPatient(NewPatientRow(patientCode = code, fullName = "Duplicate", createdBy = physioId)) }

        // Invitation: a new login claims it and becomes linked.
        val invite = physio.createInvite(patient.id)
        assertEquals(24, invite.code.length)
        val newPatient = backend()
        assertEquals(SignUpResult.SignedIn, newPatient.signUp("it-$stamp@example.test", "it-password-$stamp", "Integration Test $stamp"))
        val newPatientId = newPatient.awaitSignedIn().userId
        assertEquals(ClaimStatus.Invalid, newPatient.claimInvite("0".repeat(24)), "a wrong code is invalid")
        assertEquals(ClaimStatus.Linked(patient.id), newPatient.claimInvite(invite.code))
        assertEquals(ClaimStatus.AlreadyLinked, newPatient.claimInvite(invite.code))
        assertEquals(listOf(patient.id), newPatient.fetchPatients().map { it.id }, "a patient sees only their own record")

        // The physio proposes and approves a plan; the patient sees it.
        val items = listOf(PlanItemRow(exerciseKey = "pnf_d1", exerciseLevel = 2, assistanceMode = "active_assisted", prescribedReps = 8, caregiverRequired = true, caregiverInstructions = "Support the arm."))
        val proposed = physio.proposePlan(patient.id, "Integration test plan", items)
        assertEquals("pending", proposed.status)
        val approved = physio.decidePlan(proposed.id, "approved", "ok", null)
        assertEquals("approved", approved.status)
        assertNotNull(approved.validUntil, "approval sets a validity end")
        val plan = newPatient.fetchPlans().single { it.id == proposed.id }
        val item = plan.items.single()

        // The patient records an attempt (twice: idempotent) and plays the approved item.
        val clientId = UUID.randomUUID().toString()
        val now = Instant.now().toString()
        val assessment = MmtAssessmentRow(clientId = clientId, patientId = patient.id, side = "right", movement = "shoulder_abduction", assessedAt = now, testPosition = "against_gravity", provisionalGrade = 3)
        val stored = newPatient.upsertAssessment(assessment)
        assertEquals(stored.id, newPatient.upsertAssessment(assessment).id, "a retried upload never duplicates")
        val measurement = MeasurementRow(clientId = clientId, patientId = patient.id, assessmentId = stored.id, movement = "shoulder_abduction", side = "right", peakAngleDeg = 86.0, recordedAt = now)
        newPatient.insertMeasurement(measurement)
        newPatient.insertMeasurement(measurement)
        assertEquals(1, newPatient.fetchMeasurements().count { it.clientId == clientId })
        val game = GameSessionRow(clientId = UUID.randomUUID().toString(), patientId = patient.id, planItemId = item.id!!, gameName = "PNF D1 slice", exerciseKey = "pnf_d1", assistanceMode = "active_assisted", reps = 8, cleanReps = 6, durationS = 90.0, gameScore = 81.0, recordedAt = now)
        newPatient.insertGameSession(game)
        assertTrue(newPatient.fetchGameSessions().any { it.clientId == game.clientId })
        assertFailsWith<BackendException> { newPatient.insertGameSession(game.copy(clientId = UUID.randomUUID().toString(), exerciseKey = "pnf_d2")) }

        // Only the physio confirms grades; confirmation sets the exercise level.
        assertFailsWith<BackendException> { newPatient.confirmAssessment(clientId, 4, null, null) }
        val confirmed = physio.confirmAssessment(clientId, 3, "plus", "Full range against gravity")
        assertEquals(MmtAssessmentRow.STATUS_CONFIRMED, confirmed.status)
        assertEquals(3, confirmed.exerciseLevel)
        assertEquals(physioId, confirmed.confirmedBy)

        // Reminder and plan decision reach the patient's inbox.
        physio.sendReminder(newPatientId, patient.id, "Integration test reminder")
        val inbox = newPatient.fetchNotifications().map { it.type }
        assertTrue(NotificationRow.TYPE_REMINDER in inbox && NotificationRow.TYPE_APPROVAL_DECISION in inbox, "inbox: $inbox")
        newPatient.registerPushToken("it-token-$stamp")
    }
}
