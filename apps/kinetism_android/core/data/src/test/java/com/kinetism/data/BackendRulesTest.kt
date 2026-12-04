package com.kinetism.data

import com.kinetism.data.backend.AuthState
import com.kinetism.data.backend.BackendConfig
import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.ClaimStatus
import com.kinetism.data.backend.InviteCodes
import com.kinetism.data.backend.InviteStatus
import com.kinetism.data.backend.Timestamps
import com.kinetism.data.demo.DemoBackend
import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoRole
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.model.PlanItemRow
import kotlinx.coroutines.test.runTest
import java.time.Instant
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackendRulesTest {
    @Test
    fun inviteCodesIgnoreDashesSpacesAndCaseButNeedTwentyFourHexDigits() {
        assertEquals("ABCDEF0123456789ABCDEF01", InviteCodes.normalize("abcd-ef01 2345-6789-abcd-ef01"))
        assertNull(InviteCodes.normalize("abcd"), "too short is never sent")
        assertNull(InviteCodes.normalize("GHIJKL0123456789ABCDEF01"), "not hex")
        assertEquals("ABCD-EF01-2345-6789-ABCD-EF01", InviteCodes.format("ABCDEF0123456789ABCDEF01"))
    }

    @Test
    fun claimRepliesMapToStatusesAndUnknownRepliesAreErrors() {
        assertEquals(ClaimStatus.Linked("p1"), ClaimStatus.parse("ok", "p1"))
        assertEquals(ClaimStatus.Locked, ClaimStatus.parse("locked", null))
        assertEquals(ClaimStatus.NotAllowed, ClaimStatus.parse("not_allowed", null))
        assertTrue(ClaimStatus.Invalid.message!!.startsWith("That code did not work"))
        assertFailsWith<BackendException.Server> { ClaimStatus.parse("ok", null) }
        assertFailsWith<BackendException.Server> { ClaimStatus.parse("mystery", null) }
    }

    @Test
    fun anActiveInvitationPastItsEndIsExpired() {
        val now = Instant.parse("2026-12-05T00:00:00Z")
        assertEquals(InviteStatus.ACTIVE, InviteStatus.of("active", now.plusSeconds(60), now))
        assertEquals(InviteStatus.EXPIRED, InviteStatus.of("active", now, now))
        assertEquals(InviteStatus.CLAIMED, InviteStatus.of("claimed", now.minusSeconds(60), now))
    }

    @Test
    fun secretAndServiceRoleKeysAreRefused() {
        fun jwt(role: String) = "eyJhbGciOiJIUzI1NiJ9." + Base64.getUrlEncoder().withoutPadding().encodeToString("""{"role":"$role"}""".toByteArray()) + ".sig"
        assertTrue(BackendConfig.isSecretKey("sb_secret_abc"))
        assertTrue(BackendConfig.isSecretKey(jwt("service_role")))
        assertTrue(!BackendConfig.isSecretKey(jwt("anon")))
        assertTrue(BackendConfig("https://x.supabase.co", "sb_publishable_abc").isConfigured)
        assertTrue(!BackendConfig("https://x.supabase.co", "sb_secret_abc").isConfigured)
        assertTrue(!BackendConfig("", "sb_publishable_abc").isConfigured)
    }

    @Test
    fun postgrestTimestampsWithOffsetsParse() {
        assertEquals(Instant.parse("2026-12-04T15:24:23.123456Z"), Timestamps.parse("2026-12-04T15:24:23.123456+00:00"))
        assertEquals(Instant.parse("2026-12-04T07:24:23Z"), Timestamps.parse("2026-12-04T15:24:23+08:00"))
        assertNull(Timestamps.parse("yesterday"))
    }
}

class DemoBackendTest {
    private val now = Instant.parse("2026-12-05T08:00:00Z")

    @Test
    fun aPatientSeesOnlyTheirOwnRecordAndCannotConfirmGrades() = runTest {
        val demo = DemoBackend(DemoRole.PATIENT) { now }
        assertEquals(listOf(DemoIds.PATIENT_A), demo.fetchPatients().map { it.id })
        assertTrue(demo.fetchAssessments().all { it.patientId == DemoIds.PATIENT_A })
        val unconfirmed = demo.fetchAssessments().first { !it.isConfirmed }
        assertFailsWith<BackendException.Forbidden> { demo.confirmAssessment(unconfirmed.clientId, 3, null, null) }
        assertTrue((demo.authState.value as AuthState.SignedIn).demo)
    }

    @Test
    fun theDemoPhysioSeesAllAssignedPatientsAndConfirmationSetsTheExerciseLevel() = runTest {
        val demo = DemoBackend(DemoRole.PHYSIO) { now }
        assertEquals(3, demo.fetchPatients().size)
        val pending = demo.fetchAssessments().first { !it.isConfirmed }
        val confirmed = demo.confirmAssessment(pending.clientId, 1, "plus", "palpable contraction")
        assertEquals(MmtAssessmentRow.STATUS_CONFIRMED, confirmed.status)
        assertNull(confirmed.clinicalModifier, "grade 1 cannot carry a modifier")
        assertEquals(1, confirmed.exerciseLevel, "grades 0 and 1 share exercise level 1")
        assertEquals(DemoIds.PHYSIO, confirmed.confirmedBy)
    }

    @Test
    fun approvingAPlanExpiresTheOldOneAndNotifiesThePatient() = runTest {
        val demo = DemoBackend(DemoRole.PHYSIO) { now }
        val items = listOf(PlanItemRow(exerciseKey = "pnf_d1", exerciseLevel = 3, assistanceMode = "active", prescribedReps = 10))
        val proposed = demo.proposePlan(DemoIds.PATIENT_A, "Progress to level 3", items)
        assertEquals("pending", proposed.status)
        assertEquals(2, proposed.version, "versions count up per patient")

        val approved = demo.decidePlan(proposed.id, "approved", null, null)
        assertEquals("approved", approved.status)
        assertEquals(now.plusSeconds(90L * 24 * 3600).toString(), approved.validUntil, "90 days by default")
        val plans = demo.fetchPlans().filter { it.patientId == DemoIds.PATIENT_A }
        assertEquals(listOf("approved", "expired"), plans.sortedByDescending { it.version }.map { it.status })
        assertFailsWith<BackendException.Rejected> { demo.decidePlan(proposed.id, "rejected", null, null) }
    }

    @Test
    fun gameSessionsAreAcceptedOnlyAgainstAnApprovedMatchingItem() = runTest {
        val demo = DemoBackend(DemoRole.PATIENT) { now }
        val item = demo.fetchPlans().first { it.status == "approved" }.items.first()
        fun session(
            id: String,
            key: String = item.exerciseKey,
            planItem: String = item.id!!,
        ) = GameSessionRow(clientId = id, patientId = DemoIds.PATIENT_A, planItemId = planItem, gameName = "x", exerciseKey = key, assistanceMode = item.assistanceMode, recordedAt = now.toString())
        demo.insertGameSession(session("g1"))
        demo.insertGameSession(session("g1"))
        assertEquals(1, demo.fetchGameSessions().count { it.clientId == "g1" }, "idempotent")
        assertFailsWith<BackendException.Rejected> { demo.insertGameSession(session("g2", key = "supine_lift_wrong")) }
        assertFailsWith<BackendException.Rejected> { demo.insertGameSession(session("g3", planItem = "not-a-plan-item")) }
    }

    @Test
    fun onlyThePatientsOwnLoginRecordsMeasurementsAndOnlyAPhysioSendsReminders() = runTest {
        val physio = DemoBackend(DemoRole.PHYSIO) { now }
        assertFailsWith<BackendException.Forbidden> {
            physio.insertMeasurement(MeasurementRow(clientId = "m1", patientId = DemoIds.PATIENT_A, movement = "shoulder_abduction", side = "right", recordedAt = now.toString()))
        }
        physio.sendReminder(DemoIds.PATIENT_USER_A, DemoIds.PATIENT_A, "Practise today")
        val patient = DemoBackend(DemoRole.PATIENT) { now }
        assertFailsWith<BackendException.Forbidden> { patient.sendReminder(DemoIds.PHYSIO, DemoIds.PATIENT_A, "hi") }
        assertEquals(NotificationRow.TYPE_REMINDER, patient.fetchNotifications().first().type, "the seeded reminder is the newest")

        val invite = physio.createInvite(DemoIds.PATIENT_C)
        assertEquals(24, invite.code.length)
        assertTrue(!invite.toString().contains(invite.code), "the code never appears in logs")
        assertEquals(1, physio.revokeInvite(DemoIds.PATIENT_C))
        assertFailsWith<BackendException.Rejected> { physio.createInvite(DemoIds.PATIENT_A) }
    }
}
