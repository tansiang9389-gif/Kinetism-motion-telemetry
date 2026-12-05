package com.kinetism.domain.clinical

import com.kinetism.domain.math.toRadians
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Desktop `game::APPLES_PER_ROUND`, which belongs to the games port. */
private const val APPLES_PER_ROUND = 3

/** Port of the `clinical.rs` unit tests. */
class ClinicalTest {
    @Test
    fun shoulderGradesFollowRangeAgainstGravity() {
        assertEquals(0, gradeShoulderAbduction(2.0, null, null).grade)
        assertEquals(1, gradeShoulderAbduction(10.0, null, null).grade)
        assertEquals(2, gradeShoulderAbduction(45.0, null, null).grade)
        assertEquals(2, gradeShoulderAbduction(79.9, null, null).grade)
        val full = gradeShoulderAbduction(95.0, null, null)
        assertEquals(3, full.grade)
        assertTrue(full.needsPhysioConfirmation)
        assertEquals(0, gradeShoulderAbduction(Double.NaN, null, null).grade)
    }

    @Test
    fun shoulderRationaleFlagsCompensation() {
        val r = gradeShoulderAbduction(60.0, 50.0, 55.0)
        assertTrue(r.rationale.contains("Elbow was bent 50"))
        assertTrue(r.rationale.contains("drifted forward"))
    }

    @Test
    fun elbowModelMatchesPhoneAppReferenceValues() {
        // Seeded patient "Ahmad Razak" in the phone app: 30.5 / 25.0 / 56.0 cm at 122 deg.
        val arm = Anthropometrics(bicepCm = 30.5, forearmCm = 25.0, armLengthCm = 56.0)
        val force = arm.elbowForceNewtons(122.0, 0.18)
        val mass = arm.effectiveMovingMassKg()
        val rad = 122.0.toRadians()
        val g =
            mass *
                STANDARD_GRAVITY *
                (0.55 + 0.45 * sin(rad)) *
                (1.0 + 0.38 * 122.0 / 145.0) *
                (56.0 / 55.0)
        val d = mass * 0.18 * STANDARD_GRAVITY * (56.0 / 55.0) * (30.5 / 28.0)
        assertEquals(round1(g + d), force)
        assertTrue(gradeElbowFlexion(122.0, force, arm).grade >= 3)
        assertEquals(0, gradeElbowFlexion(5.0, 1.0, arm).grade)
    }

    @Test
    fun shoulderLoadPeaksAtHorizontal() {
        val arm = Anthropometrics()
        assertTrue(arm.shoulderLoadNewtons(90.0) > arm.shoulderLoadNewtons(45.0))
        assertEquals(0.0, arm.shoulderLoadNewtons(0.0))
        assertTrue(arm.shoulderTorqueNm(90.0) > 0.0)
    }

    @Test
    fun infersMovementForPhoneRecords() {
        assertEquals(Movement.ELBOW_FLEXION, Movement.infer(null, "Arm"))
        assertEquals(Movement.SHOULDER_ABDUCTION, Movement.infer(null, "Shoulder"))
        assertEquals(Movement.SHOULDER_ABDUCTION, Movement.infer("shoulder_abduction", "Arm"))
    }

    @Test
    fun musclesMapToGradingMovements() {
        assertEquals(Movement.ELBOW_FLEXION, Muscle.BICEPS_BRACHII.gradedBy())
        assertEquals(Movement.SHOULDER_ABDUCTION, Muscle.SUPRASPINATUS.gradedBy())
        assertNull(Muscle.PECTORALIS_MAJOR.gradedBy())
        assertEquals("infraspinatus", Muscle.INFRASPINATUS.key)
    }

    @Test
    fun validatesAnthropometrics() {
        assertNull(Anthropometrics().validate())
        assertNotNull(Anthropometrics(bicepCm = 5.0).validate())
    }

    @Test
    fun shoulderGradeBoundariesClampingAndBackwardDrift() {
        val g = { peak: Double -> gradeShoulderAbduction(peak, null, null) }
        assertEquals(0, g(-20.0).grade, "negative peaks clamp to zero")
        assertEquals(0, g(4.9).grade)
        assertTrue(g(0.0).needsPhysioConfirmation, "0 vs 1 needs palpation")
        assertEquals(1, g(5.0).grade, "5 deg starts grade 1")
        assertEquals(1, g(14.9).grade)
        assertEquals(2, g(15.0).grade, "15 deg starts grade 2")
        assertTrue(
            !g(10.0).needsPhysioConfirmation && !g(45.0).needsPhysioConfirmation,
            "grades 1-2 are decided by range alone",
        )
        val full = g(ABDUCTION_FULL_TEST_RANGE_DEG)
        assertEquals(3, full.grade, "80 deg counts as the full 90 deg test range")
        assertTrue(full.needsPhysioConfirmation, "grades 4-5 need resistance")
        assertEquals("Grade 3 / 5 (Fair)", full.badge())
        val over = g(250.0)
        assertEquals(3, over.grade)
        assertTrue(over.rationale.contains("(180 deg)"), "peaks clamp to 180 deg: ${over.rationale}")

        val behind = gradeShoulderAbduction(60.0, 10.0, -45.0)
        assertTrue(behind.rationale.endsWith(" Arm drifted behind the body (45 deg)."), behind.rationale)
        assertFalse(behind.rationale.contains("Elbow was bent"))
        val base = g(60.0).rationale
        for ((elbow, plane) in listOf(30.0 to 40.0, null to -30.0)) {
            assertEquals(
                base,
                gradeShoulderAbduction(60.0, elbow, plane).rationale,
                "elbow $elbow and plane $plane are within tolerance",
            )
        }
    }

    @Test
    fun elbowGradingCoversEveryGradeAndRejectsBadInputs() {
        val arm = Anthropometrics()
        val baseline = arm.effectiveMovingMassKg() * STANDARD_GRAVITY
        val strong = baseline * 2.0
        val cases =
            listOf(
                Triple(5.0, 1.0, 0),
                Triple(20.0, strong, 1),
                Triple(140.0, baseline * 0.3, 1),
                Triple(50.0, strong, 2),
                Triple(140.0, baseline * 0.5, 2),
                Triple(90.0, strong, 3),
                Triple(120.0, strong, 4),
                Triple(140.0, baseline * 1.2, 4),
                Triple(140.0, strong, 5),
            )
        for ((angle, force, grade) in cases) {
            val r = gradeElbowFlexion(angle, force, arm)
            assertEquals(grade, r.grade, "$angle deg, $force N: ${r.rationale}")
            assertEquals(mmtTitle(grade), r.title)
            assertEquals(grade == 0, r.needsPhysioConfirmation, "only grade 0 asks for palpation")
        }
        assertEquals(
            0,
            gradeElbowFlexion(Double.NaN, -5.0, arm).grade,
            "NaN angle and negative force grade as no movement",
        )
        val atRest = arm.elbowForceNewtons(0.0, 0.0)
        assertTrue(atRest.isFinite() && atRest > 0.0)
        assertEquals(atRest, arm.elbowForceNewtons(Double.NaN, -1.0), "bad angle and acceleration fall back to rest")
        assertEquals(
            arm.elbowForceNewtons(180.0, 0.0),
            arm.elbowForceNewtons(400.0, Double.POSITIVE_INFINITY),
            "angle clamps to 180 deg and infinite acceleration is ignored",
        )

        val check = { bicepCm: Double, forearmCm: Double, armLengthCm: Double ->
            Anthropometrics(bicepCm, forearmCm, armLengthCm).validate()
        }
        assertNull(check(65.0, 55.0, 95.0), "upper limits are inclusive")
        assertNull(check(10.0, 10.0, 15.0), "lower limits are inclusive")
        assertEquals("Enter a forearm circumference between 10 and 55 cm.", check(29.0, 60.0, 55.0))
        assertEquals(
            "Enter an arm length between 15 and 95 cm.",
            check(29.0, 24.5, Double.NaN),
            "NaN arm length is rejected",
        )

        assertEquals("Normal", mmtTitle(9), "grades above 5 clamp to Normal")
        assertEquals(guideline(5).nextGoal, guideline(9).nextGoal)
        assertEquals("Elicit a first contraction", guideline(0).focus)
    }

    @Test
    fun aZeroSizeArmStillGetsFiniteLoadEstimates() {
        // `validate` blocks this in the form, but a synced phone record can carry zeros.
        val zero = Anthropometrics(bicepCm = 0.0, forearmCm = 0.0, armLengthCm = 55.0)
        assertEquals(0.0, zero.totalArmMassKg())
        assertEquals(1.2, zero.effectiveMovingMassKg(), "falls back to a typical forearm-and-hand mass")
        val rad = 90.0.toRadians()
        assertEquals(
            round1(1.2 * STANDARD_GRAVITY * (0.55 + 0.45 * sin(rad)) * (1.0 + 0.38 * (90.0 / 145.0))),
            zero.elbowForceNewtons(90.0, 0.0),
            "the elbow model runs on the fallback mass",
        )
        val withMotion = zero.elbowForceNewtons(120.0, PHONE_APP_DEFAULT_ACCEL_G)
        assertTrue(withMotion.isFinite() && withMotion > 0.0, "$withMotion")
        val baseline = 1.2 * STANDARD_GRAVITY
        assertEquals(2, gradeElbowFlexion(140.0, baseline * 0.5, zero).grade)
        assertEquals(5, gradeElbowFlexion(140.0, baseline * 2.0, zero).grade)
        assertEquals(0.0, zero.shoulderLoadNewtons(90.0), "no arm volume, no shoulder load")
        assertEquals(0.0, zero.shoulderTorqueNm(90.0))

        val tiny = Anthropometrics(bicepCm = 1.0, forearmCm = 1.0, armLengthCm = 15.0)
        assertEquals(0.25, tiny.effectiveMovingMassKg(), "lower clamp")
        val huge = Anthropometrics(bicepCm = 200.0, forearmCm = 200.0, armLengthCm = 200.0)
        assertEquals(8.0, huge.effectiveMovingMassKg(), "upper clamp")
    }

    @Test
    fun guidelinesForGradesOneToFourAimAtTheNextGrade() {
        val cases =
            listOf(
                Triple(1, "Gravity-minimised slides", "Slide your arm"),
                Triple(2, "Game Level 0 - draw the apple", "Draw apples"),
                Triple(3, "Game Levels 1-2 - PNF D1 and D2", "Slice the fruit"),
                Triple(4, "Light resistance band", "daily practice"),
            )
        for ((grade, activity, message) in cases) {
            val g = guideline(grade)
            assertTrue(g.focus.isNotEmpty(), "grade $grade")
            assertTrue(g.activities.isNotEmpty() && g.activities.all { it.isNotEmpty() }, "grade $grade")
            assertTrue(
                g.activities.any { it.contains(activity) },
                "grade $grade should suggest \"$activity\": ${g.activities}",
            )
            assertTrue(g.patientMessage.contains(message), "grade $grade: ${g.patientMessage}")
            assertTrue(
                g.nextGoal.startsWith("Grade ${grade + 1}:"),
                "grade $grade aims at the next grade: ${g.nextGoal}",
            )
        }
        assertTrue(
            guideline(2).activities.any { it.contains("$APPLES_PER_ROUND apples") },
            "the grade-2 plan matches the apples in one Level 0 round",
        )
        for (grade in listOf(6, 255)) {
            assertEquals(guideline(5).focus, guideline(grade).focus, "grade $grade")
            assertEquals("Normal", mmtTitle(grade), "grade $grade")
        }
    }

    @Test
    fun rationaleNumbersRoundTiesToEvenLikeRust() {
        // Rust's `{:.0}` / `{:.1}` round exact ties to even; `String.format` would round up.
        assertTrue(gradeShoulderAbduction(60.5, null, null).rationale.contains(": 60 deg"))
        assertTrue(gradeShoulderAbduction(61.5, null, null).rationale.contains(": 62 deg"))
        val r = gradeElbowFlexion(20.25, 0.25, Anthropometrics())
        assertTrue(r.rationale.contains("(20.2 deg, 0.2 N)"), r.rationale)
    }
}
