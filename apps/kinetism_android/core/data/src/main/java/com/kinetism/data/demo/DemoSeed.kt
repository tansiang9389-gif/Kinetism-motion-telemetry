package com.kinetism.data.demo

import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.data.model.ProfileRow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Random
import java.util.UUID

/** Fixed identities of the synthetic demo world. Nothing here is a real person. */
object DemoIds {
    val PHYSIO: String = uuid("physio")
    val PATIENT_USER_A: String = uuid("user-a")
    val PATIENT_USER_B: String = uuid("user-b")
    val PATIENT_A: String = uuid("patient-a")
    val PATIENT_B: String = uuid("patient-b")
    val PATIENT_C: String = uuid("patient-c")

    fun uuid(name: String): String = UUID.nameUUIDFromBytes("kinetism-demo-$name".toByteArray()).toString()
}

/** Everything the demo server holds. */
class DemoWorld(
    val profiles: MutableList<ProfileRow>,
    val patients: MutableList<PatientRow>,
    val assignments: MutableList<Pair<String, String>>,
    val assessments: MutableList<MmtAssessmentRow>,
    val measurements: MutableList<MeasurementRow>,
    val plans: MutableList<PlanRow>,
    val games: MutableList<GameSessionRow>,
    val notifications: MutableList<NotificationRow>,
)

/**
 * Builds a few weeks of synthetic, clearly-labelled history relative to [now] so the
 * demo always looks current: one improving patient, one needing attention (unconfirmed
 * grades, pending plan, inactive) and one whose confirmed grade dropped (not linked yet).
 */
object DemoSeed {
    private const val CAREGIVER_PASSIVE = "The caregiver moves the arm slowly through the pattern. Stop if the patient reports pain."
    private const val CAREGIVER_ASSISTED = "The caregiver supports the arm and lets the patient do as much as they can. Stop if the patient reports pain."
    private const val CAREGIVER_TABLETOP = "The arm rests on a table. The caregiver helps the hand slide only as much as needed. Stop if the patient reports pain."
    private const val CAREGIVER_SUPINE = "The patient lies on their back. The caregiver supports the arm and lets the patient lift as much as they can. Stop if the patient reports pain."

    /** [zone] is the phone's: today's MMT test of the demo patient falls on its today. */
    fun build(
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): DemoWorld {
        val rng = Random(20261205)
        val day = { daysAgo: Long, hour: Int -> now.truncatedTo(ChronoUnit.DAYS).minus(Duration.ofDays(daysAgo)).plus(Duration.ofHours(hour.toLong())) }
        val earlierToday = maxOf(now.minus(Duration.ofMinutes(90)), now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant())
        val ts = { i: Instant -> i.toString() }

        val profiles =
            mutableListOf(
                ProfileRow(DemoIds.PHYSIO, ProfileRow.ROLE_PHYSIO, "Aina Hassan (demo physiotherapist)"),
                ProfileRow(DemoIds.PATIENT_USER_A, ProfileRow.ROLE_PATIENT, "Siti Aminah (demo)"),
                ProfileRow(DemoIds.PATIENT_USER_B, ProfileRow.ROLE_PATIENT, "Lim Wei Jie (demo)"),
            )
        val patients =
            mutableListOf(
                PatientRow(DemoIds.PATIENT_A, DemoIds.PATIENT_USER_A, "SYN-001", "Siti Aminah (demo)", "right", 28.0, 24.0, 58.0, "Synthetic demo patient. Left-hemisphere stroke, 2 months post discharge.", DemoIds.PHYSIO, ts(day(30, 9)), ts(day(6, 9))),
                PatientRow(DemoIds.PATIENT_B, DemoIds.PATIENT_USER_B, "SYN-002", "Lim Wei Jie (demo)", "left", 30.0, 25.0, 60.0, "Synthetic demo patient.", DemoIds.PHYSIO, ts(day(25, 9)), ts(day(10, 9))),
                PatientRow(DemoIds.PATIENT_C, null, "SYN-003", "Rajesh Kumar (demo)", "right", 27.0, 23.0, 57.0, "Synthetic demo patient. Not linked to a login yet.", DemoIds.PHYSIO, ts(day(20, 9)), ts(day(4, 9))),
            )
        val assignments = patients.map { DemoIds.PHYSIO to it.id }.toMutableList()

        val assessments = mutableListOf<MmtAssessmentRow>()
        val measurements = mutableListOf<MeasurementRow>()

        fun attempt(
            patient: PatientRow,
            movement: String,
            daysAgo: Long,
            provisional: Int,
            peak: Double,
            confirmed: Int? = null,
            modifier: String? = null,
            time: Instant? = null,
        ) {
            val hour = 10 + rng.nextInt(6)
            val at = time ?: day(daysAgo, hour)
            val clientId = DemoIds.uuid("attempt-${patient.patientCode}-$movement-$daysAgo")
            val side = patient.affectedSide ?: "right"
            assessments +=
                MmtAssessmentRow(
                    id = DemoIds.uuid("assessment-$clientId"),
                    clientId = clientId,
                    patientId = patient.id,
                    side = side,
                    movement = movement,
                    assessedAt = ts(at),
                    testPosition = MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY,
                    provisionalGrade = provisional,
                    status = if (confirmed != null) MmtAssessmentRow.STATUS_CONFIRMED else MmtAssessmentRow.STATUS_PROVISIONAL,
                    clinicalGrade = confirmed,
                    clinicalModifier = modifier,
                    confirmedBy = confirmed?.let { DemoIds.PHYSIO },
                    confirmedAt = confirmed?.let { ts(at.plus(Duration.ofHours(20))) },
                    exerciseLevel = confirmed?.let { exerciseLevel(it) },
                    recordedBy = patient.userId ?: DemoIds.PHYSIO,
                    createdAt = ts(at),
                )
            measurements +=
                MeasurementRow(
                    id = DemoIds.uuid("measurement-$clientId"),
                    clientId = clientId,
                    patientId = patient.id,
                    assessmentId = DemoIds.uuid("assessment-$clientId"),
                    movement = movement,
                    side = side,
                    peakAngleDeg = peak,
                    romDeg = peak,
                    durationS = 6.0 + rng.nextInt(5),
                    sensorQuality = "good",
                    testPosition = MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY,
                    torqueEstimateNm = if (movement == "shoulder_abduction") Math.round(3.4 * kotlin.math.sin(Math.toRadians(peak)) * 100) / 100.0 else null,
                    torqueMethod = if (movement == "shoulder_abduction") MeasurementRow.TORQUE_METHOD else null,
                    recordedAt = ts(at),
                )
        }

        val (a, b, c) = Triple(patients[0], patients[1], patients[2])
        attempt(a, "shoulder_abduction", 21, 2, 41.0, 2)
        attempt(a, "elbow_flexion", 21, 3, 96.0, 3)
        attempt(a, "shoulder_abduction", 14, 2, 63.0, 2, "plus")
        attempt(a, "shoulder_abduction", 7, 3, 84.0, 3, "minus")
        attempt(a, "elbow_flexion", 7, 3, 118.0, 3)
        // Today's MMT test, earlier today: the first step of the demo patient's day is done.
        attempt(a, "shoulder_abduction", 0, 3, 92.0, time = earlierToday)
        attempt(b, "shoulder_abduction", 18, 1, 11.0, 1)
        attempt(b, "shoulder_abduction", 10, 2, 22.0)
        attempt(b, "shoulder_abduction", 5, 2, 27.0)
        attempt(c, "shoulder_abduction", 15, 3, 86.0, 3)
        attempt(c, "shoulder_abduction", 4, 2, 58.0, 2)

        val plans = mutableListOf<PlanRow>()
        fun plan(
            patient: PatientRow,
            version: Int,
            status: String,
            daysAgo: Long,
            items: List<PlanItemRow>,
            proposedBy: String,
            rationale: String,
        ): PlanRow {
            val id = DemoIds.uuid("plan-${patient.patientCode}-$version")
            val created = day(daysAgo, 11)
            val approved = status == "approved"
            val row =
                PlanRow(
                    id = id,
                    patientId = patient.id,
                    version = version,
                    status = status,
                    rationale = rationale,
                    proposedBy = proposedBy,
                    decidedBy = if (approved) DemoIds.PHYSIO else null,
                    decidedAt = if (approved) ts(created.plus(Duration.ofHours(5))) else null,
                    decisionNotes = if (approved) "Approved. Keep each session pain-free." else null,
                    validFrom = if (approved) ts(created.plus(Duration.ofHours(5))) else null,
                    validUntil = if (approved) ts(created.plus(Duration.ofDays(90))) else null,
                    createdAt = ts(created),
                    updatedAt = ts(created),
                    items = items.mapIndexed { i, item -> item.copy(id = DemoIds.uuid("item-$id-$i"), planId = id) },
                )
            plans += row
            return row
        }

        val level2 =
            listOf(
                PlanItemRow(exerciseKey = "pnf_d1", exerciseLevel = 2, assistanceMode = "active_assisted", prescribedReps = 8, caregiverRequired = true, caregiverInstructions = CAREGIVER_ASSISTED),
                PlanItemRow(exerciseKey = "pnf_d2", exerciseLevel = 2, assistanceMode = "active_assisted", prescribedReps = 8, caregiverRequired = true, caregiverInstructions = CAREGIVER_ASSISTED),
                PlanItemRow(exerciseKey = "tabletop_slide", exerciseLevel = 2, assistanceMode = "active_assisted", prescribedReps = 8, caregiverRequired = true, caregiverInstructions = CAREGIVER_TABLETOP),
                PlanItemRow(exerciseKey = "supine_lift", exerciseLevel = 2, assistanceMode = "active_assisted", prescribedReps = 8, caregiverRequired = true, caregiverInstructions = CAREGIVER_SUPINE),
            )
        val level1 = listOf(PlanItemRow(exerciseKey = "pnf_d1", exerciseLevel = 1, assistanceMode = "passive", prescribedReps = 8, caregiverRequired = true, caregiverInstructions = CAREGIVER_PASSIVE))
        val level3 =
            listOf("pnf_d1", "pnf_d2", "isometric_hold", "antigravity_raise", "functional_reach").map {
                PlanItemRow(exerciseKey = it, exerciseLevel = 3, assistanceMode = "active", prescribedReps = 8)
            }
        val planA = plan(a, 1, "approved", 20, level2, a.userId!!, "Level 2 (grade 2): assisted PNF diagonals and reach games.")
        plan(b, 1, "pending", 5, level1, b.userId!!, "Level 1 (grade 1): passive PNF D1 with the caregiver.")
        plan(c, 1, "approved", 15, level3, DemoIds.PHYSIO, "Level 3 (grade 3): active diagonals and strength games.")

        val games = mutableListOf<GameSessionRow>()
        val names = mapOf("pnf_d1" to "PNF D1 slice", "pnf_d2" to "PNF D2 slice", "tabletop_slide" to "Tabletop sliding", "supine_lift" to "Supine lift")
        for (daysAgo in 19L downTo 0L) {
            if (daysAgo == 9L || daysAgo == 3L) continue
            val sessionsToday = if (daysAgo % 4 == 0L) 2 else 1
            repeat(sessionsToday) { s ->
                val item = planA.items[((19 - daysAgo).toInt() + s) % planA.items.size]
                val progress = (19 - daysAgo) / 19.0
                val score = (55 + 33 * progress + rng.nextInt(9) - 4).coerceIn(40.0, 97.0)
                val at = day(daysAgo, 17 + s)
                val clientId = DemoIds.uuid("game-$daysAgo-$s")
                games +=
                    GameSessionRow(
                        id = DemoIds.uuid("game-row-$daysAgo-$s"),
                        clientId = clientId,
                        patientId = a.id,
                        planItemId = item.id!!,
                        gameName = names.getValue(item.exerciseKey),
                        exerciseKey = item.exerciseKey,
                        assistanceMode = item.assistanceMode,
                        reps = 8,
                        cleanReps = (8 * score / 100).toInt(),
                        durationS = 80.0 + rng.nextInt(40),
                        maxAngleDeg = 55.0 + 40 * progress + rng.nextInt(6),
                        spatialScore = (score - 3).coerceIn(0.0, 100.0),
                        gameScore = Math.round(score * 10) / 10.0,
                        results =
                        JsonObject(
                            mapOf(
                                "side" to JsonPrimitive("right"),
                                "stars" to JsonPrimitive(starsFor(score)),
                                "points" to JsonPrimitive((score * 12).toInt()),
                            ),
                        ),
                        recordedAt = ts(at),
                    )
            }
        }

        val notifications =
            mutableListOf(
                NotificationRow(DemoIds.uuid("n1"), DemoIds.PHYSIO, b.id, NotificationRow.TYPE_PLAN_PENDING, "exercise_plans", DemoIds.uuid("plan-SYN-002-1"), null, ts(day(5, 11)), null),
                NotificationRow(DemoIds.uuid("n2"), DemoIds.PATIENT_USER_A, a.id, NotificationRow.TYPE_APPROVAL_DECISION, "exercise_plans", planA.id, null, ts(day(20, 16)), ts(day(20, 18))),
                NotificationRow(DemoIds.uuid("n3"), DemoIds.PATIENT_USER_A, a.id, NotificationRow.TYPE_REMINDER, null, null, "Great progress this week! Remember your PNF D2 practice today.", ts(day(1, 9)), null),
            )
        return DemoWorld(profiles, patients, assignments, assessments, measurements, plans, games, notifications)
    }

    fun exerciseLevel(grade: Int): Int = when {
        grade <= 1 -> 1
        grade == 2 -> 2
        grade == 3 -> 3
        else -> 4
    }

    private fun starsFor(score: Double): Int = when {
        score >= 90 -> 3
        score >= 80 -> 2
        score >= 60 -> 1
        else -> 0
    }
}
