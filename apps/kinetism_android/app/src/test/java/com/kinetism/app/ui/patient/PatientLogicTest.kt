package com.kinetism.app.ui.patient

import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.plans.PlanStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PatientLogicTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val now: Instant = Instant.parse("2026-12-05T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 5)

    private fun item(
        id: String,
        key: String,
        mode: String = "active",
    ) = PlanItemRow(id = id, exerciseKey = key, exerciseLevel = 3, assistanceMode = mode, prescribedReps = 8)

    private fun plan(
        id: String,
        version: Int,
        status: String,
        createdDaysAgo: Long,
        validUntil: Instant? = null,
        notes: String? = null,
        items: List<PlanItemRow> = listOf(item("$id-i", "pnf_d1")),
    ) = PlanRow(
        id = id,
        patientId = "p1",
        version = version,
        status = status,
        decisionNotes = notes,
        validUntil = validUntil?.toString(),
        createdAt = now.minus(Duration.ofDays(createdDaysAgo)).toString(),
        items = items,
    )

    private fun game(
        key: String,
        score: Double,
        at: Instant,
    ) = GameSessionRow(
        clientId = "g-$key-$score-$at",
        patientId = "p1",
        planItemId = "item",
        gameName = key,
        exerciseKey = key,
        assistanceMode = "active",
        gameScore = score,
        recordedAt = at.toString(),
    )

    private fun assessment(
        movement: Movement,
        daysAgo: Long,
        provisional: Int,
        confirmed: Int? = null,
        modifier: String? = null,
        side: Side = Side.RIGHT,
    ) = MmtAssessmentRow(
        clientId = "a-${movement.key}-$daysAgo-$provisional-$confirmed-$modifier-${side.key}",
        patientId = "p1",
        side = side.key,
        movement = movement.key,
        assessedAt = now.minus(Duration.ofDays(daysAgo)).toString(),
        provisionalGrade = provisional,
        status = if (confirmed != null) MmtAssessmentRow.STATUS_CONFIRMED else MmtAssessmentRow.STATUS_PROVISIONAL,
        clinicalGrade = confirmed,
        clinicalModifier = modifier,
    )

    @Test
    fun exerciseLinesShowOnlyThePlanWithBestScoresAndTodaysRounds() {
        val approved =
            assertNotNull(
                plan("a", 1, "approved", 3, items = listOf(item("i1", "pnf_d1"), item("i2", "antigravity_raise", "supervised_resistance"))).toPlan(),
            )
        val sessions =
            listOf(
                game("pnf_d1", 70.0, now),
                game("pnf_d1", 85.0, now.minus(Duration.ofDays(3))),
                game("pnf_d2", 99.0, now),
            )
        val lines = exerciseLines(approved, sessions, today, utc)
        assertEquals(2, lines.size, "PNF D2 is not in the plan")
        assertEquals(exerciseTitle("pnf_d1"), lines[0].title)
        assertEquals(85.0, lines[0].bestScore)
        assertTrue(lines[0].doneToday && lines[0].hasGame)
        assertEquals("Therapist-supervised resistance", lines[1].modeLabel)
        assertNull(lines[1].bestScore, "not played yet")
        assertFalse(lines[1].doneToday)
    }

    @Test
    fun aRowShowsDoneNextNoGameOrToDoAndAWaitingPlansRowsAreLocked() {
        val approved =
            assertNotNull(
                plan(
                    "a",
                    1,
                    "approved",
                    3,
                    items = listOf(item("i1", "pnf_d1"), item("i2", "breathing_drill"), item("i3", "pnf_d2"), item("i4", "supine_lift")),
                ).toPlan(),
            )
        val lines = exerciseLines(approved, listOf(game("pnf_d1", 70.0, now)), today, utc)
        val next = nextToPlay(lines)
        assertEquals("pnf_d2", next?.item?.exerciseKey, "done today and no game are skipped")
        assertEquals(listOf(RowState.DONE, RowState.NO_GAME, RowState.NEXT, RowState.TO_DO), lines.map { rowState(it, next) })
        assertEquals(List(4) { RowState.WAITING }, lines.map { rowState(it, null, locked = true) })
        val allDone = exerciseLines(approved, listOf("pnf_d1", "pnf_d2", "supine_lift").map { game(it, 60.0, now) }, today, utc)
        assertNull(nextToPlay(allDone), "nothing left to play: no outline, no Continue")
        assertEquals("PNF D2 Slice, 8 reps, not played yet, next", exerciseRowDescription(lines[2], RowState.NEXT))
        assertTrue(exerciseRowDescription(lines[2], RowState.WAITING).endsWith("locked until your physiotherapist approves the plan"))
    }

    @Test
    fun aRowNeverMarksTheCaregiver() {
        val passive = PlanItemRow(id = "i1", exerciseKey = "pnf_d1", exerciseLevel = 1, assistanceMode = "passive", prescribedReps = 8, caregiverRequired = true)
        val line = exerciseLines(assertNotNull(plan("a", 1, "approved", 3, items = listOf(passive)).toPlan()), emptyList(), today, utc).single()
        for (state in RowState.entries) {
            val said = exerciseRowDescription(line, state)
            assertFalse("helper" in said || "caregiver" in said.lowercase(), said)
        }
    }

    @Test
    fun upNextSaysAllDoneOnlyOnceTheGamesAreDone() {
        val games = assertNotNull(plan("a", 1, "approved", 3, items = listOf(item("i1", "pnf_d1"), item("i2", "breathing_drill"))).toPlan())
        assertEquals(
            "All done today" to "Follow your physio's steps for the rest",
            nothingToPlayLines(exerciseLines(games, listOf(game("pnf_d1", 70.0, now)), today, utc)),
        )
        val noGames = assertNotNull(plan("b", 1, "approved", 3, items = listOf(item("i1", "breathing_drill"), item("i2", "wrist_circles"))).toPlan())
        assertEquals(
            "Follow your physio's steps" to "Open an exercise below for its steps",
            nothingToPlayLines(exerciseLines(noGames, emptyList(), today, utc)),
            "a fresh day with no game is not \"all done\"",
        )
    }

    @Test
    fun anEndedPlanWithAnotherWaitingSaysSoAndTodayNamesNoPlanVersion() {
        val rows = listOf(plan("old", 1, "pending", 30), plan("new", 2, "approved", 20, validUntil = now.minus(Duration.ofDays(1))))
        val plans = patientPlans(rows, now)
        val state = assertIs<PlanState.Ended>(planState(plans, now))
        assertEquals("Plan ended" to "A new plan is waiting for approval", planStatusLines(state, canAsk = canProposePlan(plans), zone = utc, waiting = plans.pending.isNotEmpty()))
        val declined = assertNotNull(plan("v3", 3, "changes_requested", 1, notes = "Fewer reps").toPlan())
        assertEquals("Your physiotherapist asked for changes to your new plan: Fewer reps", declinedPlanLine(declined))
    }

    @Test
    fun onlyAnApprovedUnexpiredPlanIsPlayableAndPlansWithoutItemsAreHidden() {
        val rows =
            listOf(
                plan("v1", 1, "expired", 40),
                plan("v2", 2, "approved", 20, validUntil = now.plus(Duration.ofDays(70))),
                plan("v3", 3, "pending", 2),
                plan("broken", 4, "pending", 1, items = emptyList()),
            )
        val plans = patientPlans(rows, now)
        assertEquals("v2", plans.current?.id)
        assertEquals(listOf("v3"), plans.pending.map { it.id }, "a plan whose items did not upload is not shown")
        assertEquals(listOf("v1"), plans.history.map { it.id })
        assertNull(plans.declined)
        assertFalse(canProposePlan(plans), "a pending and an approved plan both block a new proposal")
        assertIs<PlanState.Playable>(planState(plans, now))
    }

    @Test
    fun anApprovedPlanPastItsEndIsExpiredAndANewOneMayBeAskedFor() {
        val plans = patientPlans(listOf(plan("v1", 1, "approved", 100, validUntil = now.minus(Duration.ofDays(1)))), now)
        assertNull(plans.current)
        assertEquals(PlanStatus.EXPIRED, plans.history.single().effectiveStatus(now))
        assertTrue(canProposePlan(plans))
        val state = assertIs<PlanState.Ended>(planState(plans, now))
        val (heading, body) = planStateText(state)
        assertEquals("Your exercise plan has ended", heading)
        assertFalse("valid until" in body.lowercase() || "Dec" in body, "no end date on the patient's screens: $body")
        assertEquals("Plan ended" to "Check your arm first", planStatusLines(state, canAsk = false, zone = utc))
    }

    @Test
    fun aDeclinedLatestPlanShowsThePhysiotherapistsNote() {
        val rows =
            listOf(
                plan("v1", 1, "rejected", 30, notes = "old"),
                plan("v2", 2, "changes_requested", 2, notes = "Fewer reps, please"),
            )
        val plans = patientPlans(rows, now)
        assertEquals("v2", plans.declined?.id)
        assertEquals(listOf("v1"), plans.history.map { it.id })
        assertTrue(canProposePlan(plans))
        val state = assertIs<PlanState.Declined>(planState(plans, now))
        val (heading, body) = planStateText(state)
        assertEquals("Your physiotherapist asked for changes", heading)
        assertTrue(body.contains("Physiotherapist note: Fewer reps, please"), body)
        assertEquals("Changes asked for" to "“Fewer reps, please”", planStatusLines(state, canAsk = true, zone = utc))
    }

    @Test
    fun withoutAPlanThePatientIsAskedToCheckTheArmFirstAndAPendingPlanWaits() {
        val none = patientPlans(emptyList(), now)
        assertEquals(PlanState.NoPlan, planState(none, now))
        assertEquals("Do an assessment first", planStateText(PlanState.NoPlan).first)
        assertEquals("No plan yet" to "Check your arm first", planStatusLines(PlanState.NoPlan, canAsk = false, zone = utc))
        assertEquals("No plan yet" to "Ask your physiotherapist for one", planStatusLines(PlanState.NoPlan, canAsk = true, zone = utc))
        assertTrue(canProposePlan(none))
        val pending = patientPlans(listOf(plan("v1", 1, "pending", 1)), now)
        val waiting = assertIs<PlanState.Pending>(planState(pending, now))
        assertEquals("Waiting for approval" to "Sent 4 Dec", planStatusLines(waiting, canAsk = false, zone = utc))
        assertFalse(canProposePlan(pending))
        assertNull(patientPlans(listOf(plan("odd", 1, "mystery", 1)), now).latest, "an unknown status is not shown")
    }

    @Test
    fun suggestedItemsBecomePlanRowsWithoutEmptyInstructions() {
        val active = suggestedPlanItems(3)
        assertEquals(listOf("pnf_d1", "pnf_d2", "isometric_hold", "antigravity_raise", "functional_reach"), active.map { it.exerciseKey })
        assertTrue(active.all { it.exerciseLevel == 3 && it.prescribedReps == 8 && it.caregiverInstructions == null && !it.caregiverRequired })
        val passive = suggestedPlanItems(1).single()
        assertEquals("passive", passive.assistanceMode)
        assertTrue(passive.caregiverRequired && !passive.caregiverInstructions.isNullOrBlank(), "a passive exercise needs a caregiver")
        assertEquals("Rule-based suggestion for exercise level 2", planRationale(2))
    }

    @Test
    fun exerciseTitlesUseTheGameTitleOrTheKeyInWords() {
        assertEquals(GameLevel.PNF_D1.title.substringAfter(" - "), exerciseTitle("pnf_d1"))
        assertTrue(!exerciseTitle("pnf_d1").startsWith("Level"), "the game's level prefix is not shown in a plan")
        assertEquals("Shoulder shrug", exerciseTitle("shoulder_shrug"))
        assertEquals("Exercise", humanize("__"))
        assertEquals("Passive (caregiver moves the arm)", modeLabel("passive"))
        assertEquals("Unspecified", modeLabel("mystery"))
    }

    @Test
    fun everyAssistanceModeTellsTheCaregiverWhenToStopAndNeverToAddLoad() {
        val modes = listOf("passive", "active_assisted", "active", "supervised_resistance")
        assertEquals(
            listOf("PASSIVE", "ACTIVE-ASSISTED", "ACTIVE", "THERAPIST-SUPERVISED RESISTANCE"),
            modes.map { caregiverGuidance(it).heading },
        )
        for (mode in modes) {
            val steps = caregiverGuidance(mode).steps
            assertTrue(steps.any { "pain" in it }, "$mode says when to stop")
            assertTrue(steps.none { "add weight" in it.lowercase() || "kg" in it.lowercase() }, mode)
        }
        assertTrue(caregiverGuidance("supervised_resistance").steps.any { "physiotherapist present" in it })
        assertEquals("UNSPECIFIED", caregiverGuidance("mystery").heading)
    }

    @Test
    fun confirmedGradesAndProvisionalEstimatesStayApart() {
        val rows =
            listOf(
                assessment(Movement.ELBOW_FLEXION, 7, provisional = 3, confirmed = 3),
                assessment(Movement.ELBOW_FLEXION, 1, provisional = 2),
            )
        val elbow = movementGrades(rows, Movement.ELBOW_FLEXION, Side.RIGHT)
        assertEquals(3, elbow.confirmed?.clinicalGrade)
        assertEquals(2, elbow.provisional?.provisionalGrade, "the newer attempt still waits for the physiotherapist")
        val shoulder = movementGrades(rows, Movement.SHOULDER_ABDUCTION, Side.RIGHT)
        assertNull(shoulder.confirmed)
        assertNull(shoulder.provisional)
        val reviewed = movementGrades(rows.take(1), Movement.ELBOW_FLEXION, Side.RIGHT)
        assertNull(reviewed.provisional, "once the newest attempt is confirmed there is no separate estimate")
        assertNull(movementGrades(rows, Movement.ELBOW_FLEXION, Side.LEFT).confirmed, "the other arm is not the affected arm")
    }

    @Test
    fun levelUpNeedsAHigherConfirmedGradeThanThePreviousConfirmedOne() {
        val m = Movement.ELBOW_FLEXION
        val up = levelUp(listOf(assessment(m, 1, 3, 3), assessment(m, 8, 2, 2)), m, Side.RIGHT)
        assertEquals(LevelUp("2", "3"), up)
        assertNull(levelUp(listOf(assessment(m, 1, 4), assessment(m, 8, 2, 2)), m, Side.RIGHT), "an automatic estimate never levels up")
        assertNull(levelUp(listOf(assessment(m, 1, 4, 4)), m, Side.RIGHT), "one confirmed grade alone cannot level up")
        assertNull(levelUp(listOf(assessment(m, 1, 3, 3), assessment(m, 8, 3, 3)), m, Side.RIGHT), "same grade")
        assertNull(levelUp(listOf(assessment(m, 1, 2, 2), assessment(m, 8, 3, 3)), m, Side.RIGHT), "lower grade")
        val plus = listOf(assessment(m, 1, 3, 3, "plus"), assessment(m, 8, 3, 3))
        assertEquals(LevelUp("3", "3+"), levelUp(plus, m, Side.RIGHT), "a plus modifier counts")
        assertNull(levelUp(plus, Movement.SHOULDER_ABDUCTION, Side.RIGHT), "the other movement is ignored")
        val odd = listOf(assessment(m, 1, 5, 5, "plus"), assessment(m, 8, 5, 5))
        assertNull(levelUp(odd, m, Side.RIGHT), "a modifier on grade 5 adds nothing")
    }

    @Test
    fun theSuggestionFollowsTheWeakerMovementAndPrefersAConfirmedGrade() {
        assertNull(suggestionLevel(emptyList(), Side.RIGHT), "nothing measured, no suggestion")
        val shoulderAuto = assessment(Movement.SHOULDER_ABDUCTION, 2, provisional = 3)
        val elbowAuto = assessment(Movement.ELBOW_FLEXION, 2, provisional = 2)
        assertEquals(2, suggestionLevel(listOf(shoulderAuto, elbowAuto), Side.RIGHT))
        val elbowConfirmed = assessment(Movement.ELBOW_FLEXION, 1, provisional = 2, confirmed = 4)
        assertEquals(3, suggestionLevel(listOf(elbowConfirmed, shoulderAuto, elbowAuto), Side.RIGHT), "the physiotherapist's grade replaces the estimate")
        val zero = assessment(Movement.SHOULDER_ABDUCTION, 1, provisional = 0)
        val one = assessment(Movement.SHOULDER_ABDUCTION, 1, provisional = 1)
        assertEquals(suggestionLevel(listOf(zero), Side.RIGHT), suggestionLevel(listOf(one), Side.RIGHT), "grades 0 and 1 share level 1")
        val healthyArm = assessment(Movement.SHOULDER_ABDUCTION, 1, provisional = 3, side = Side.LEFT)
        assertNull(suggestionLevel(listOf(healthyArm), Side.RIGHT), "a baseline on the healthy arm suggests nothing")
    }

    @Test
    fun confirmedGradeLabelsCarryModifiersOnlyForGradesTwoToFour() {
        assertEquals("2-", confirmedGradeLabel(assessment(Movement.ELBOW_FLEXION, 1, 2, 2, "minus")))
        assertEquals("1", confirmedGradeLabel(assessment(Movement.ELBOW_FLEXION, 1, 1, 1, "plus")))
        assertEquals("–", confirmedGradeLabel(assessment(Movement.ELBOW_FLEXION, 1, 1)))
        assertEquals("Siti", firstName("  Siti Aminah (demo)"))
    }

    @Test
    fun everyGradeHasPlainWords() {
        assertEquals("Against gravity", gradeMeaning(3))
        assertEquals("No movement yet", gradeMeaning(-1), "out of range grades are clamped")
        assertEquals("Against full resistance", gradeMeaning(7))
    }
}
