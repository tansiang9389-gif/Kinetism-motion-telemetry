package com.kinetism.app.ui.physio

import com.kinetism.data.demo.DemoBackend
import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoRole
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.PHONE_APP_DEFAULT_ACCEL_G
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.gradeElbowFlexion
import kotlinx.coroutines.test.runTest
import java.time.Duration
import java.time.Instant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhysioFormsTest {
    private val now = Instant.parse("2026-12-05T08:00:00Z")

    @Test
    fun centimetresAcceptACommaAndKeepOneDecimal() {
        assertEquals(CmInput.Blank, parseCm("  "))
        assertEquals(CmInput.Value(28.5), parseCm("28,5"))
        assertEquals(CmInput.Value(24.3), parseCm(" 24.26 "))
        assertEquals(CmInput.Invalid, parseCm("2.8.5"))
        assertEquals(CmInput.Invalid, parseCm("NaN"))
    }

    @Test
    fun armMeasurementsAreOptionalButCheckedWithTheArmModelRanges() {
        assertEquals(ArmEntry(null, null, null, null), armEntry("", "", ""))
        assertEquals(ArmEntry(30.0, null, null, null), armEntry("30", "", ""))
        assertEquals("Enter a bicep circumference between 10 and 65 cm.", armEntry("80", "", "").error)
        assertEquals("Enter an arm length between 15 and 95 cm.", armEntry("", "", "120").error)
        assertEquals("Enter arm measurements as numbers in cm, for example 28.5.", armEntry("abc", "", "").error)
    }

    @Test
    fun aNewPatientNeedsACodeANameAndTheAffectedSide() {
        val empty = NewPatientForm(code = " ", fullName = "", side = null)
        val errors = empty.errors()
        assertEquals("Enter a patient code.", errors.code)
        assertEquals("Enter the patient's full name.", errors.fullName)
        assertEquals("Choose the affected side.", errors.side)
        assertNull(empty.toRow("physio"))

        assertEquals("Use at most 40 characters.", NewPatientForm("X".repeat(41), "A", Side.LEFT).errors().code)
        assertNotNull(NewPatientForm("X".repeat(40), "A", Side.LEFT).toRow("physio"))

        val row = NewPatientForm(" PT-123456 ", " Siti Aminah ", Side.RIGHT, bicep = "28,5", notes = "  ").toRow("physio-id")
        assertNotNull(row)
        assertEquals("PT-123456", row.patientCode)
        assertEquals("Siti Aminah", row.fullName)
        assertEquals("right", row.affectedSide)
        assertEquals(28.5, row.bicepCm)
        assertNull(row.forearmCm)
        assertNull(row.clinicalNotes, "blank notes are not stored")
        assertEquals("physio-id", row.createdBy)
    }

    @Test
    fun suggestedPatientCodesArePtWithSixDigits() {
        val code = suggestPatientCode(Random(7))
        assertTrue(Regex("PT-\\d{6}").matches(code), code)
        assertEquals(code, suggestPatientCode(Random(7)))
    }

    @Test
    fun editingAProfileKeepsRecordedMeasurementsThatWereCleared() {
        val patient = PatientRow(id = "p", patientCode = "X", fullName = "Old Name", affectedSide = "left", bicepCm = 28.0, clinicalNotes = "notes")
        val form = ProfileForm.of(patient)
        assertEquals("28", form.bicep)
        assertEquals(Side.LEFT, form.side)

        val changed = form.copy(fullName = " New Name ", side = Side.RIGHT, bicep = "", forearm = "24.5", notes = "")
        val check = changed.check(patient)
        val changes = assertNotNull(check.changes)
        assertEquals("New Name", changes.fullName)
        assertEquals("right", changes.affectedSide)
        assertNull(changes.bicepCm, "null leaves the stored value unchanged")
        assertEquals(24.5, changes.forearmCm)
        assertEquals("", changes.clinicalNotes, "notes can be cleared")
        assertEquals("A recorded bicep measurement cannot be removed; the previous value is kept.", check.keptNote)

        val bad = form.copy(fullName = " ", armLength = "5").check(patient)
        assertNull(bad.changes)
        assertNotNull(bad.nameError)
        assertEquals("Enter an arm length between 15 and 95 cm.", bad.armError)
    }

    @Test
    fun planDraftsFollowTheDomainSuggestionAndNeverAddResistance() {
        val level1 = planDrafts(1)
        assertEquals(listOf("pnf_d1"), level1.map { it.exerciseKey })
        assertTrue(level1.single().isPassive && level1.single().needsCaregiver)
        assertEquals(planDrafts(1), planDrafts(0), "level 0 is not a plan level: grades 0 and 1 share level 1")
        assertEquals(4, planDrafts(2).size)
        assertTrue(planDrafts(2).all { it.assistanceMode == ASSISTANCE_ACTIVE_ASSISTED && it.caregiverRequired })
        assertEquals(5, planDrafts(9).size)
        assertTrue(planDrafts(4).all { it.exerciseLevel == 4 && it.assistanceMode == ASSISTANCE_ACTIVE && !it.caregiverRequired })
        for (level in EXERCISE_LEVELS) {
            assertTrue(planItemRows(planDrafts(level)).all { it.assistanceMode != ASSISTANCE_SUPERVISED_RESISTANCE && it.resistanceNote == null })
        }
    }

    @Test
    fun aPassiveItemAlwaysKeepsItsCaregiver() {
        val drafts = planDrafts(1).map { it.copy(caregiverRequired = false, reps = 12) } + planDrafts(3).take(2).mapIndexed { i, d -> d.copy(included = i == 0) }
        val rows = planItemRows(drafts)
        assertEquals(listOf("pnf_d1", "pnf_d1"), rows.map { it.exerciseKey }, "unticked items are left out")
        assertTrue(rows[0].caregiverRequired)
        assertEquals(12, rows[0].prescribedReps)
        assertEquals("The caregiver moves the arm slowly through the pattern. Stop if the patient reports pain.", rows[0].caregiverInstructions)
        assertFalse(rows[1].caregiverRequired)
        assertNull(rows[1].caregiverInstructions)
        assertEquals(3, rows[1].exerciseLevel)
    }

    @Test
    fun draftsAreCheckedBeforeTheyAreProposed() {
        val drafts = planDrafts(2)
        assertNull(planDraftProblem(drafts))
        assertEquals("Choose at least one exercise.", planDraftProblem(drafts.map { it.copy(included = false) }))
        assertEquals("PNF D1 Slice: repetitions must be between 1 and 50.", planDraftProblem(listOf(drafts[0].copy(reps = 0))))
        assertEquals("PNF D2 Slice: add instructions for the caregiver.", planDraftProblem(listOf(drafts[0], drafts[1].copy(caregiverInstructions = " "))))
        assertNull(planDraftProblem(listOf(drafts[0].copy(caregiverRequired = false, caregiverInstructions = ""))), "no caregiver, no instructions needed")
    }

    @Test
    fun theDemoServerAcceptsProposedItemsIncludingAPassiveOne() = runTest {
        val demo = DemoBackend(DemoRole.PHYSIO) { now }
        val drafts = planDrafts(1).map { it.copy(caregiverRequired = false) }
        val plan = demo.proposePlan(DemoIds.PATIENT_C, defaultRationale(1, null), planItemRows(drafts))
        assertEquals("pending", plan.status)
        assertTrue(plan.items.single().caregiverRequired)
    }

    @Test
    fun theSuggestedLevelComesFromTheLowerLatestConfirmedGrade() {
        fun confirmed(
            movement: Movement,
            grade: Int,
            daysAgo: Long,
        ) = MmtAssessmentRow(
            clientId = "$movement-$daysAgo",
            patientId = "p",
            side = "right",
            movement = movement.key,
            assessedAt = now.minus(Duration.ofDays(daysAgo)).toString(),
            status = MmtAssessmentRow.STATUS_CONFIRMED,
            clinicalGrade = grade,
        )
        val rows = listOf(confirmed(Movement.SHOULDER_ABDUCTION, 1, 20), confirmed(Movement.SHOULDER_ABDUCTION, 2, 3), confirmed(Movement.ELBOW_FLEXION, 4, 2))
        val grades = Movement.entries.map { PatientFlags.movementGrades(it, rows, "right") }
        assertEquals(LevelSuggestion(level = 2, grade = 2, movement = Movement.SHOULDER_ABDUCTION), suggestedLevel(grades))
        assertEquals("Exercise level 2 from the latest confirmed shoulder abduction grade 2. Grade 2: active-assisted movement with the caregiver.", defaultRationale(2, suggestedLevel(grades)))
        assertEquals("Exercise level 3. Grade 3: active movement against gravity.", defaultRationale(3, suggestedLevel(grades)))

        val strong = Movement.entries.map { PatientFlags.movementGrades(it, listOf(confirmed(it, 5, 1)), "right") }
        assertEquals(4, suggestedLevel(strong)?.level, "grades 4 and 5 share level 4")
        assertNull(suggestedLevel(Movement.entries.map { PatientFlags.movementGrades(it, emptyList(), "right") }))
    }

    @Test
    fun rejectingOrRequestingChangesNeedsANote() {
        assertNull(decisionProblem(PlanDecision.APPROVE, ""))
        assertEquals("Add a note explaining what should change.", decisionProblem(PlanDecision.REJECT, "  "))
        assertEquals("Add a note explaining what should change.", decisionProblem(PlanDecision.REQUEST_CHANGES, ""))
        assertNull(decisionProblem(PlanDecision.REQUEST_CHANGES, "Fewer reps, please."))
        assertEquals(now.plus(Duration.ofDays(90)), approvalValidUntil(now, DEFAULT_APPROVAL_DAYS))
        assertEquals(listOf(30, 60, 90), APPROVAL_DAYS)
    }

    @Test
    fun modifiersAreStoredOnlyForGradesTwoToFour() {
        assertNull(modifierKey(1, GradeModifier.PLUS))
        assertNull(modifierKey(5, GradeModifier.MINUS))
        assertEquals("minus", modifierKey(3, GradeModifier.MINUS))
        assertNull(modifierKey(3, null))
    }

    @Test
    fun aClinicGradeIsStoredWithoutAnEstimateAndConfirmedByThePhysio() = runTest {
        val row = clinicAssessment(DemoIds.PATIENT_C, Side.RIGHT, Movement.ELBOW_FLEXION, now, clientId = "clinic-1")
        assertNull(row.provisionalGrade)
        assertEquals(MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY, row.testPosition)
        assertEquals(now.toString(), row.assessedAt)
        assertEquals(CLINIC_GRADING_METHOD, row.gradingMethod)

        val demo = DemoBackend(DemoRole.PHYSIO) { now }
        demo.upsertAssessment(row)
        val confirmed = demo.confirmAssessment(row.clientId, 4, modifierKey(4, GradeModifier.PLUS), "Tested in clinic")
        assertEquals(MmtAssessmentRow.STATUS_CONFIRMED, confirmed.status)
        assertEquals("4+", confirmedGradeText(confirmed))
        assertEquals(4, confirmed.exerciseLevel)
    }

    @Test
    fun theProvisionalRationaleIsRecomputedFromThePeakAngle() {
        fun attempt(
            movement: Movement,
            stored: Int?,
        ) = MmtAssessmentRow(clientId = "c", patientId = "p", side = "right", movement = movement.key, assessedAt = now.toString(), provisionalGrade = stored)

        fun measured(
            movement: Movement,
            peak: Double?,
        ) = MeasurementRow(clientId = "c", patientId = "p", movement = movement.key, side = "right", peakAngleDeg = peak, recordedAt = now.toString())

        val fullRange = explainProvisional(attempt(Movement.SHOULDER_ABDUCTION, 3), measured(Movement.SHOULDER_ABDUCTION, 92.0), null)
        assertEquals(3, fullRange.recomputed?.grade)
        assertFalse(fullRange.differs)
        assertTrue(fullRange.needsPhysioConfirmation, "grades 4-5 need manual resistance")
        assertTrue(fullRange.recomputed?.rationale.orEmpty().contains("manual resistance"))

        val still = explainProvisional(attempt(Movement.SHOULDER_ABDUCTION, 0), measured(Movement.SHOULDER_ABDUCTION, 2.0), null)
        assertTrue(still.needsPhysioConfirmation, "0 versus 1 needs palpation")
        assertTrue(still.recomputed?.rationale.orEmpty().contains("Palpate"))

        val partial = explainProvisional(attempt(Movement.SHOULDER_ABDUCTION, 2), measured(Movement.SHOULDER_ABDUCTION, 41.0), null)
        assertFalse(partial.needsPhysioConfirmation)

        val drift = explainProvisional(attempt(Movement.SHOULDER_ABDUCTION, 2), measured(Movement.SHOULDER_ABDUCTION, 95.0), null)
        assertTrue(drift.differs, "the stored estimate stays what the patient's app said")
        assertEquals(2, drift.provisionalGrade)

        val elbow = explainProvisional(attempt(Movement.ELBOW_FLEXION, null), measured(Movement.ELBOW_FLEXION, 118.0), null)
        val arm = armOf(null)
        assertEquals(gradeElbowFlexion(118.0, arm.elbowForceNewtons(118.0, PHONE_APP_DEFAULT_ACCEL_G), arm).grade, elbow.recomputed?.grade, "the elbow uses the arm model's force")

        val noAngle = explainProvisional(attempt(Movement.SHOULDER_ABDUCTION, 0), null, null)
        assertNull(noAngle.recomputed)
        assertTrue(noAngle.needsPhysioConfirmation, "falls back on the stored grade")
        assertFalse(explainProvisional(attempt(Movement.SHOULDER_ABDUCTION, 2), measured(Movement.SHOULDER_ABDUCTION, null), null).needsPhysioConfirmation)
    }
}
