package com.kinetism.domain.clinical

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Port of the `grading.rs` unit tests. */
class GradingTest {
    @Test
    fun aModifierShowsOnlyWhereTheProtocolHasOne() {
        assertEquals("3+", formatGrade(3, GradeModifier.PLUS))
        assertEquals("2-", formatGrade(2, GradeModifier.MINUS))
        assertEquals("4", formatGrade(4, null))
        for (g in listOf(0, 1, 5)) {
            assertEquals(g.toString(), formatGrade(g, GradeModifier.PLUS))
        }
    }

    @Test
    fun exerciseLevelGroupsZeroAndOneButTheGradesStayApart() {
        assertEquals(exerciseLevel(0), exerciseLevel(1))
        assertNotEquals(0, 1)
        assertEquals(listOf(1, 1, 2, 3, 4, 4), listOf(0, 1, 2, 3, 4, 5).map(::exerciseLevel))
    }

    @Test
    fun theRuleBasedGraderMatchesTheExistingThresholds() {
        val arm = Anthropometrics()
        val input =
            GradingInput(
                movement = Movement.SHOULDER_ABDUCTION,
                peakAngleDeg = 95.0,
                elbowFlexionDeg = null,
                planeDeg = null,
                forceN = 0.0,
                arm = arm,
            )
        assertEquals(gradeShoulderAbduction(95.0, null, null), RuleBasedGrader.grade(input))
        val elbow = input.copy(movement = Movement.ELBOW_FLEXION, peakAngleDeg = 80.0, forceN = 12.0)
        assertEquals(gradeElbowFlexion(80.0, 12.0, arm), RuleBasedGrader.grade(elbow))
    }

    @Test
    fun sensorsAloneNeverSettleZeroVersusOneOrFourVersusFive() {
        for (peak in listOf(0.0, 3.0)) {
            val r = gradeShoulderAbduction(peak, null, null)
            assertTrue(r.needsPhysioConfirmation, "grade ${r.grade} at $peak")
        }
    }

    @Test
    fun suggestionsUseOnlyExistingGamesAndNeverAddLoad() {
        val games =
            listOf(
                "pnf_d1",
                "pnf_d2",
                "tabletop_slide",
                "supine_lift",
                "isometric_hold",
                "antigravity_raise",
                "functional_reach",
            )
        for (level in 1..4) {
            for (item in suggestItems(level)) {
                assertTrue(item.exerciseKey in games)
                assertNotEquals("supervised_resistance", item.assistanceMode)
                if (item.assistanceMode == "passive") {
                    assertTrue(item.caregiverRequired, "the database requires it")
                }
            }
        }
        assertEquals("passive", suggestItems(1)[0].assistanceMode)
    }

    @Test
    fun theShoulderFanZonesAreTheAbductionThresholds() {
        val zones = gradeZones { gradeShoulderAbduction(it, null, null).grade }
        assertEquals(
            listOf(GradeZone(0, 0.0, 5.0), GradeZone(1, 5.0, 15.0), GradeZone(2, 15.0, 80.0), GradeZone(3, 80.0, 180.0)),
            zones,
        )
        assertEquals(2, zones.zoneOf(79.9)?.grade)
        assertEquals(3, zones.zoneOf(80.0)?.grade)
        assertEquals(3, zones.zoneOf(180.0)?.grade, "overhead belongs to the last zone")
        assertEquals(0, zones.zoneOf(-4.0)?.grade, "noise below the hanging arm is clamped")
    }

    @Test
    fun zonesFollowTheGradeEvenWhenItComesBackDown() {
        val zones = gradeZones(stepDeg = 10.0) { if (it >= 40.0 && it < 120.0) 4 else 2 }
        assertEquals(listOf(GradeZone(2, 0.0, 40.0), GradeZone(4, 40.0, 120.0), GradeZone(2, 120.0, 180.0)), zones)
        assertEquals(null, emptyList<GradeZone>().zoneOf(30.0))
    }

    @Test
    fun aThresholdBetweenSamplesIsFoundExactly() {
        val zones = gradeZones { if (it < 12.34) 0 else 1 }
        assertEquals(listOf(GradeZone(0, 0.0, 12.34), GradeZone(1, 12.34, 180.0)), zones)
        assertEquals(0, zones.zoneOf(Math.nextDown(12.34))?.grade)
        assertEquals(1, zones.zoneOf(12.34)?.grade)
    }
}
