package com.kinetism.app.ui.physio

import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.InviteStatus
import com.kinetism.data.model.InviteRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.plans.PlanStatus
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhysioTextTest {
    private val now = Instant.parse("2026-12-05T08:00:00Z")
    private val utc: ZoneId = ZoneOffset.UTC

    @Test
    fun activityIsCountedInCalendarDaysOfTheLocalZone() {
        assertEquals("today", activityLabel(Instant.parse("2026-12-05T00:30:00Z"), now, utc))
        assertEquals("yesterday", activityLabel(Instant.parse("2026-12-04T23:59:00Z"), now, utc))
        assertEquals("3 d ago", activityLabel(Instant.parse("2026-12-02T10:00:00Z"), now, utc))
        assertEquals("today", activityLabel(now.plusSeconds(3600), now, utc), "a clock slightly ahead is not in the future")
        val kualaLumpur = ZoneId.of("Asia/Kuala_Lumpur")
        assertEquals("yesterday", activityLabel(Instant.parse("2026-12-04T15:00:00Z"), now, kualaLumpur), "23:00 local the day before")
        assertEquals("no activity yet", activityLabel(null, now, utc))
    }

    @Test
    fun exerciseTitlesComeFromTheGameLevelsWithoutTheirOwnLevelNumber() {
        assertEquals("PNF D1 Slice", exerciseTitle("pnf_d1"))
        assertEquals("Tabletop Sliding", exerciseTitle("tabletop_slide"))
        assertEquals("Anti-Gravity Raise", exerciseTitle("antigravity_raise"))
        assertEquals("Wall push", exerciseTitle("wall_push"), "unknown keys are humanised")
        assertEquals("Active-assisted", assistanceLabel("active_assisted"))
        assertEquals("Mystery mode", assistanceLabel("mystery_mode"))
    }

    @Test
    fun namesAndGreetingsReadNaturally() {
        assertEquals("Aina Hassan", displayName("Aina Hassan (demo physiotherapist)"))
        assertEquals("Good morning", greeting(Instant.parse("2026-12-05T01:00:00Z"), ZoneId.of("Asia/Kuala_Lumpur")))
        assertEquals("Good afternoon", greeting(Instant.parse("2026-12-05T13:00:00Z"), utc))
        assertEquals("Good evening", greeting(Instant.parse("2026-12-05T22:00:00Z"), utc))
        val patient = PatientRow(id = "p", patientCode = "SYN-002", fullName = "Lim Wei Jie (demo)")
        assertEquals("Hello Lim, this is a reminder from your physiotherapist to do today's arm exercises in Kinetism.", defaultReminder(patient))
        assertEquals("Right side affected", affectedSideText("right"))
        assertEquals("Affected side not set", affectedSideText(null))
    }

    @Test
    fun gradesAreWrittenAndSpokenWithTheirModifier() {
        assertEquals("3 plus", spokenGrade(3, GradeModifier.PLUS))
        assertEquals("2 minus", spokenGrade(2, GradeModifier.MINUS))
        assertEquals("1", spokenGrade(1, GradeModifier.PLUS), "grade 1 has no modifier")
        assertEquals("28.5", formatNumber(28.46))
        assertEquals("90", formatNumber(90.0))
    }

    @Test
    fun physiotherapistActionsExplainThatTheyNeedAConnection() {
        assertEquals(NEEDS_CONNECTION, actionErrorMessage(BackendException.Offline()))
        assertEquals("That is already used. Choose another.", actionErrorMessage(BackendException.Rejected("That is already used. Choose another.")))
        assertEquals("Something went wrong. Try again.", actionErrorMessage(IllegalStateException("internal detail")))
    }

    @Test
    fun anApprovedPlanPastItsEndIsShownAsExpired() {
        val lapsed = PlanRow(id = "1", patientId = "p", version = 1, status = "approved", validUntil = "2026-12-01T00:00:00+00:00")
        val current = PlanRow(id = "2", patientId = "p", version = 2, status = "approved", validUntil = "2027-03-01T00:00:00Z")
        val pending = PlanRow(id = "3", patientId = "p", version = 3, status = "pending")
        assertEquals(PlanStatus.EXPIRED, lapsed.effectiveStatus(now))
        assertEquals(PlanStatus.APPROVED, current.effectiveStatus(now))
        assertEquals("2", currentPlan(listOf(lapsed, current, pending), now)?.id)
        assertNull(currentPlan(listOf(lapsed, pending), now))
        assertEquals("1", lastExpiredPlan(listOf(lapsed, pending), now)?.id)
        assertNull(PlanRow(id = "4", patientId = "p", status = "archived").effectiveStatus(now))
        assertEquals("Archived", planStatusLabel(null, "archived"))
        assertEquals("Waiting for review", planStatusLabel(PlanStatus.PENDING, "pending"))
    }

    @Test
    fun theProposerIsNamedByRole() {
        val patient = PatientRow(id = "p", userId = "patient-login", patientCode = "X", fullName = "X")

        fun plan(by: String?) = PlanRow(id = "1", patientId = "p", status = "pending", proposedBy = by)
        assertEquals("You", proposerLabel(plan("me"), patient, "me"))
        assertEquals("The patient's app (rule-based suggestion)", proposerLabel(plan("patient-login"), patient, "me"))
        assertEquals("Another physiotherapist", proposerLabel(plan("colleague"), patient, "me"))
        assertEquals("Not recorded", proposerLabel(plan(null), patient, "me"))
    }

    @Test
    fun theNewestInvitationDecidesTheStatus() {
        val old = InviteRow(id = "1", patientId = "p", createdAt = "2026-11-20T10:00:00Z", expiresAt = "2026-11-27T10:00:00Z", status = "revoked")
        val fresh = InviteRow(id = "2", patientId = "p", createdAt = "2026-12-04T10:00:00Z", expiresAt = "2026-12-11T10:00:00Z", status = "active")
        val other = InviteRow(id = "3", patientId = "q", createdAt = "2026-12-05T07:00:00Z", expiresAt = "2026-12-12T07:00:00Z", status = "active")
        val latest = latestInvite(listOf(old, fresh, other), "p")
        assertEquals("2", latest?.id)
        assertEquals(InviteStatus.ACTIVE, latest?.let { inviteStatus(it, now) })
        assertEquals(InviteStatus.EXPIRED, inviteStatus(fresh, Instant.parse("2026-12-12T00:00:00Z")))
        assertEquals("Invitation active until 11 Dec 2026, 10:00.", inviteStatusText(latest, InviteStatus.ACTIVE, utc, Locale.ENGLISH))
        assertEquals(
            "No invitation yet. The patient cannot use the app until you give them a code.",
            inviteStatusText(null, null, utc, Locale.ENGLISH),
        )
        assertEquals(
            "Share it in person or by phone, not in a group chat. It works once and expires on 12 Dec 2026, 08:00.",
            inviteGuidance(now.plus(Duration.ofDays(7)), utc, Locale.ENGLISH),
        )
    }
}
