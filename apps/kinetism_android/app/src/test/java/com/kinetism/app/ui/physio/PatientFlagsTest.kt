package com.kinetism.app.ui.physio

import com.kinetism.data.demo.DemoBackend
import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoRole
import com.kinetism.data.demo.DemoSeed
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Movement
import kotlinx.coroutines.test.runTest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PatientFlagsTest {
    private val now = Instant.parse("2026-12-05T08:00:00Z")
    private val utc: ZoneId = ZoneOffset.UTC

    private fun daysAgo(days: Long): String = now.minus(Duration.ofDays(days)).toString()

    private fun patient(
        id: String = "p1",
        linked: Boolean = true,
        side: String? = "right",
        createdDaysAgo: Long = 60,
    ) = PatientRow(
        id = id,
        userId = if (linked) "user-$id" else null,
        patientCode = "PT-$id",
        fullName = "Patient $id",
        affectedSide = side,
        createdAt = daysAgo(createdDaysAgo),
    )

    private fun assessment(
        daysAgo: Long,
        confirmed: Int? = null,
        modifier: String? = null,
        movement: Movement = Movement.SHOULDER_ABDUCTION,
        side: String = "right",
        patientId: String = "p1",
    ) = MmtAssessmentRow(
        id = "a-$movement-$side-$daysAgo",
        clientId = "c-$movement-$side-$daysAgo",
        patientId = patientId,
        side = side,
        movement = movement.key,
        assessedAt = daysAgo(daysAgo),
        provisionalGrade = confirmed ?: 2,
        status = if (confirmed != null) MmtAssessmentRow.STATUS_CONFIRMED else MmtAssessmentRow.STATUS_PROVISIONAL,
        clinicalGrade = confirmed,
        clinicalModifier = modifier,
        confirmedAt = if (confirmed != null) daysAgo(daysAgo) else null,
    )

    private fun game(
        daysAgo: Long,
        score: Double? = 80.0,
        source: String = MeasurementRow.DATA_SOURCE_LIVE,
        patientId: String = "p1",
    ) = GameSessionRow(
        clientId = "g-$daysAgo-$score-$source",
        patientId = patientId,
        planItemId = "item",
        gameName = "PNF D1 slice",
        exerciseKey = "pnf_d1",
        assistanceMode = "active",
        gameScore = score,
        dataSource = source,
        recordedAt = daysAgo(daysAgo),
    )

    private fun compute(
        patient: PatientRow = patient(),
        assessments: List<MmtAssessmentRow> = emptyList(),
        measurements: List<MeasurementRow> = emptyList(),
        plans: List<PlanRow> = emptyList(),
        games: List<GameSessionRow> = emptyList(),
    ) = PatientFlags.compute(patient, assessments, measurements, plans, games, now, utc)

    @Test
    fun theDemoWorldShowsTheExpectedFlagsInUrgencyOrder() {
        val world = DemoSeed.build(now)
        val overviews =
            PatientFlags.byUrgency(
                PatientFlags.computeAll(world.patients, world.assessments, world.measurements, world.plans, world.games, now, utc),
            )
        val byCode = overviews.associateBy { it.patient.patientCode }

        assertEquals(
            setOf(PatientFlag.PLAN_TO_REVIEW, PatientFlag.GRADES_TO_CONFIRM, PatientFlag.INACTIVE),
            byCode.getValue("SYN-002").flags,
        )
        assertEquals(2, byCode.getValue("SYN-002").provisional.size)
        assertEquals(5L, byCode.getValue("SYN-002").idleDays, "last recorded 5 calendar days ago")

        assertEquals(setOf(PatientFlag.GRADE_DROPPED, PatientFlag.NOT_LINKED), byCode.getValue("SYN-003").flags)
        assertEquals(listOf(Movement.SHOULDER_ABDUCTION), byCode.getValue("SYN-003").droppedMovements)

        val improving = byCode.getValue("SYN-001")
        assertEquals(setOf(PatientFlag.GRADES_TO_CONFIRM), improving.flags, "one new estimate, played today")
        assertTrue(improving.onTrack, "grades to confirm have their own count; the patient stays on track")
        assertEquals("3-", improving.shoulder.latestConfirmed?.let(::confirmedGradeText))
        assertEquals("2+", improving.shoulder.previousConfirmed?.let(::confirmedGradeText))
        assertFalse(improving.shoulder.dropped)
        assertEquals(3, improving.elbow.latestConfirmed?.clinicalGrade)

        assertEquals(listOf("SYN-002", "SYN-003", "SYN-001"), overviews.map { it.patient.patientCode })
        assertEquals(PhysioSummary(patients = 3, needAttention = 2, pendingPlans = 1, unconfirmedGrades = 3), PatientFlags.summary(overviews))
    }

    @Test
    fun confirmingGradesAndApprovingThePlanClearsThoseFlags() = runTest {
        val demo = DemoBackend(DemoRole.PHYSIO) { now }

        suspend fun syn002(): PatientOverview {
            val all = PatientFlags.computeAll(demo.fetchPatients(), demo.fetchAssessments(), demo.fetchMeasurements(), demo.fetchPlans(), demo.fetchGameSessions(), now, utc)
            return all.first { it.patient.id == DemoIds.PATIENT_B }
        }
        val before = syn002()
        before.provisional.forEach { demo.confirmAssessment(it.clientId, 2, "plus", null) }
        demo.decidePlan(before.pendingPlans.single().id, "approved", null, approvalValidUntil(now, 30))

        val after = syn002()
        assertEquals(setOf(PatientFlag.INACTIVE), after.flags, "confirming is not patient activity")
        assertEquals("2+", after.shoulder.latestConfirmed?.let(::confirmedGradeText))
        assertNull(after.shoulder.latestProvisional)
    }

    @Test
    fun inactivityStartsAtThreeCalendarDaysAndOnlyForLinkedPatients() {
        assertFalse(PatientFlag.INACTIVE in compute(games = listOf(game(2))).flags)
        val idle = compute(games = listOf(game(3)))
        assertTrue(PatientFlag.INACTIVE in idle.flags)
        assertEquals("Inactive 3 days", flagLabel(PatientFlag.INACTIVE, idle))

        val unlinked = compute(patient = patient(linked = false), games = listOf(game(10)))
        assertEquals(setOf(PatientFlag.NOT_LINKED), unlinked.flags, "an unlinked patient cannot record anything yet")
    }

    @Test
    fun activeDaysCountTheDaysOfTheLastSevenWithLiveActivity() {
        val o =
            compute(
                assessments = listOf(assessment(1, confirmed = 3)),
                games = listOf(game(0), game(0, score = 60.0), game(2), game(6), game(7), game(3, source = MeasurementRow.DATA_SOURCE_SIMULATOR)),
            )
        // Today (two rounds count once), the assessment yesterday, 2 and 6 days ago. Seven days ago is
        // outside the week; simulator practice is not activity.
        assertEquals(4, o.activeDays7)
    }

    @Test
    fun gradesToConfirmAloneKeepAPatientOnTrack() {
        val waiting = compute(assessments = listOf(assessment(1)), games = listOf(game(0)))
        assertEquals(setOf(PatientFlag.GRADES_TO_CONFIRM), waiting.flags)
        assertTrue(waiting.onTrack)
        assertTrue(waiting.needsAttention, "the patient's page still lists the grade to confirm")
        assertFalse(compute(assessments = listOf(assessment(5))).onTrack, "inactive as well: needs attention")
    }

    @Test
    fun simulatorPracticeIsNotActivityButAnyAssessmentIs() {
        val practice = compute(games = listOf(game(0, source = MeasurementRow.DATA_SOURCE_SIMULATOR), game(6)))
        assertEquals(now.minus(Duration.ofDays(6)), practice.lastActivity)
        assertTrue(PatientFlag.INACTIVE in practice.flags)

        val measured = compute(assessments = listOf(assessment(1, confirmed = 3)), games = listOf(game(6)))
        assertEquals(now.minus(Duration.ofDays(1)), measured.lastActivity)
        assertFalse(PatientFlag.INACTIVE in measured.flags)
    }

    @Test
    fun aLinkedPatientWithNothingRecordedIsFlaggedOnceTheRecordIsThreeDaysOld() {
        val fresh = compute(patient = patient(createdDaysAgo = 1))
        assertTrue(fresh.flags.isEmpty())
        val quiet = compute(patient = patient(createdDaysAgo = 4))
        assertEquals(setOf(PatientFlag.INACTIVE), quiet.flags)
        assertEquals("No activity yet", flagLabel(PatientFlag.INACTIVE, quiet))
        assertEquals("no activity yet", activityLabel(quiet.lastActivity, now, utc))
    }

    @Test
    fun aDropComparesTheTwoLatestConfirmedWholeGradesOnTheAffectedSide() {
        val dropped = compute(assessments = listOf(assessment(10, confirmed = 3), assessment(2, confirmed = 2, modifier = "plus")))
        assertEquals(setOf(PatientFlag.GRADE_DROPPED), dropped.flags)

        val modifierOnly = compute(assessments = listOf(assessment(10, confirmed = 3, modifier = "plus"), assessment(2, confirmed = 3, modifier = "minus")))
        assertFalse(modifierOnly.shoulder.dropped, "modifiers are shown, not compared")

        val otherSide = compute(assessments = listOf(assessment(10, confirmed = 3), assessment(2, confirmed = 1, side = "left")))
        assertFalse(otherSide.shoulder.dropped, "the unaffected side does not count")
        assertEquals(3, otherSide.shoulder.latestConfirmed?.clinicalGrade)

        val noSide = compute(patient = patient(side = null), assessments = listOf(assessment(10, confirmed = 3), assessment(2, confirmed = 1, side = "left")))
        assertTrue(noSide.shoulder.dropped, "any side counts while the affected side is not recorded")

        val provisionalIgnored = compute(assessments = listOf(assessment(10, confirmed = 3), assessment(2)))
        assertFalse(provisionalIgnored.shoulder.dropped, "a provisional estimate is not a clinical grade")
        assertEquals(setOf(PatientFlag.GRADES_TO_CONFIRM), provisionalIgnored.flags)
    }

    @Test
    fun pendingPlansAndUnconfirmedGradesAreCountedForTheLabels() {
        val plans =
            listOf(
                PlanRow(id = "v1", patientId = "p1", version = 1, status = "pending"),
                PlanRow(id = "v2", patientId = "p1", version = 2, status = "pending"),
                PlanRow(id = "v0", patientId = "p1", version = 0, status = "approved"),
                PlanRow(id = "x", patientId = "someone-else", version = 1, status = "pending"),
            )
        val o = compute(plans = plans, assessments = listOf(assessment(1), assessment(1, movement = Movement.ELBOW_FLEXION, side = "left")))
        assertEquals(listOf(2, 1), o.pendingPlans.map { it.version }, "newest first, other patients ignored")
        assertEquals("2 plans to review", flagLabel(PatientFlag.PLAN_TO_REVIEW, o))
        assertEquals("2 grades to confirm", flagLabel(PatientFlag.GRADES_TO_CONFIRM, o), "every side counts")
        assertEquals("1 grade to confirm", flagLabel(PatientFlag.GRADES_TO_CONFIRM, compute(assessments = listOf(assessment(1)))))
    }

    @Test
    fun urgencyOrdersByFlagsThenIdleDaysThenName() {
        val calm = compute(patient = patient(id = "a"), games = listOf(game(0, patientId = "a")))
        val idleLong = compute(patient = patient(id = "b"), games = listOf(game(9, patientId = "b")))
        val idleShort = compute(patient = patient(id = "c"), games = listOf(game(4, patientId = "c")))
        val unlinked = compute(patient = patient(id = "d", linked = false))
        assertEquals(listOf("b", "c", "d", "a"), PatientFlags.byUrgency(listOf(calm, unlinked, idleShort, idleLong)).map { it.patient.id })
    }

    @Test
    fun searchMatchesNameOrCodeIgnoringCase() {
        val p = patient(id = "42").copy(fullName = "Siti Aminah")
        assertTrue(PatientFlags.matches(p, "  "))
        assertTrue(PatientFlags.matches(p, "aminah"))
        assertTrue(PatientFlags.matches(p, "pt-4"))
        assertFalse(PatientFlags.matches(p, "lim"))
    }

    @Test
    fun activityCountsLiveSessionsInRollingWindows() {
        val stats =
            PatientFlags.activity(
                listOf(
                    game(1, score = 90.0),
                    game(6, score = 70.0),
                    game(10, score = null),
                    game(20, score = 10.0),
                    game(0, score = 0.0, source = MeasurementRow.DATA_SOURCE_SIMULATOR),
                ),
                now,
            )
        assertEquals(2, stats.sessionsLast7Days)
        assertEquals(3, stats.sessionsLast14Days)
        assertEquals(80.0, stats.averageScore14Days, "unscored and simulator sessions are left out")
        assertEquals(now.minus(Duration.ofDays(1)), stats.lastSessionAt)

        val none = PatientFlags.activity(emptyList(), now)
        assertNull(none.averageScore14Days)
        assertNull(none.lastSession)
    }
}
