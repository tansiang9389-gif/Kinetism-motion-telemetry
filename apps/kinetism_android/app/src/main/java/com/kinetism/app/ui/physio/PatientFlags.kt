package com.kinetism.app.ui.physio

import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.plans.PlanStatus
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * What the physiotherapist's patient list shows about each patient. Mirrors the server
 * view `physio_patient_overview` (migration 20261205000001) so the phone, the desktop
 * and the database agree: activity counts live game sessions and measurements and any
 * assessment; grades use the affected side when it is recorded; a drop compares the two
 * latest confirmed whole grades (modifiers are shown, not compared).
 */

/** Calendar days without recorded activity after which a linked patient is flagged. */
const val INACTIVE_AFTER_DAYS: Long = 3

/** Why a patient needs the physiotherapist. [weight] orders the list (most urgent first). */
enum class PatientFlag(
    val weight: Int,
) {
    PLAN_TO_REVIEW(8),
    GRADE_DROPPED(8),
    GRADES_TO_CONFIRM(4),
    INACTIVE(4),
    NOT_LINKED(2),
}

/** Confirmed and provisional grades of one movement. */
data class MovementGrades(
    val movement: Movement,
    /** Confirmed assessments, newest first. */
    val confirmed: List<MmtAssessmentRow>,
    /** The newest assessment still waiting for a physiotherapist. */
    val latestProvisional: MmtAssessmentRow?,
) {
    val latestConfirmed: MmtAssessmentRow? get() = confirmed.firstOrNull()

    val previousConfirmed: MmtAssessmentRow? get() = confirmed.getOrNull(1)

    /** The latest confirmed whole grade is below the one before it. */
    val dropped: Boolean
        get() {
            val latest = latestConfirmed?.clinicalGrade ?: return false
            val previous = previousConfirmed?.clinicalGrade ?: return false
            return latest < previous
        }
}

data class PatientOverview(
    val patient: PatientRow,
    val shoulder: MovementGrades,
    val elbow: MovementGrades,
    val pendingPlans: List<PlanRow>,
    /** Every assessment waiting for confirmation (any side), newest first. */
    val provisional: List<MmtAssessmentRow>,
    /** Newest live game session, live measurement or assessment. */
    val lastActivity: Instant?,
    /** Calendar days since [lastActivity], or since the record was made when nothing was recorded yet. */
    val idleDays: Long?,
    val flags: Set<PatientFlag>,
    /** Calendar days of the last seven, today included, with a live game, live measurement or assessment. */
    val activeDays7: Int = 0,
) {
    val grades: List<MovementGrades> get() = listOf(shoulder, elbow)

    val urgency: Int get() = flags.sumOf { it.weight }

    val needsAttention: Boolean get() = flags.isNotEmpty()

    /**
     * The patient list's "On track": nothing to act on but grades to confirm, which the list
     * counts on their own (in ink, as grades, not in the attention colour).
     */
    val onTrack: Boolean get() = flags.all { it == PatientFlag.GRADES_TO_CONFIRM }

    val droppedMovements: List<Movement> get() = grades.filter { it.dropped }.map { it.movement }
}

/** Totals for the summary tiles. */
data class PhysioSummary(
    val patients: Int,
    /** Patients not [PatientOverview.onTrack]: the list's "Needs attention" group. */
    val needAttention: Int,
    val pendingPlans: Int,
    val unconfirmedGrades: Int,
)

/** Game activity of one patient (live sessions only; simulator rounds are practice). */
data class ActivityStats(
    val sessionsLast7Days: Int,
    val sessionsLast14Days: Int,
    /** Mean game score (0..100) of the last 14 days, null without scored sessions. */
    val averageScore14Days: Double?,
    val lastSession: GameSessionRow?,
    val lastSessionAt: Instant?,
)

object PatientFlags {
    /** Newest first; ties broken like the server (confirmation time, then id). */
    val NEWEST_FIRST: Comparator<MmtAssessmentRow> =
        compareByDescending<MmtAssessmentRow> { Timestamps.parse(it.assessedAt) }
            .thenByDescending { Timestamps.parse(it.confirmedAt) }
            .thenByDescending { it.id ?: it.clientId }

    /** Most urgent first, then the longest idle, then by name. */
    val BY_URGENCY: Comparator<PatientOverview> =
        compareByDescending<PatientOverview> { it.urgency }
            .thenByDescending { it.idleDays ?: 0L }
            .thenBy { it.patient.fullName.lowercase() }

    /**
     * Flags, grades and activity of [patient]. Rows of other patients in the lists are
     * ignored, so whole-cache lists can be passed.
     */
    fun compute(
        patient: PatientRow,
        assessments: List<MmtAssessmentRow>,
        measurements: List<MeasurementRow>,
        plans: List<PlanRow>,
        games: List<GameSessionRow>,
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): PatientOverview {
        val own = assessments.filter { it.patientId == patient.id }.sortedWith(NEWEST_FIRST)
        val provisional = own.filter { !it.isConfirmed }
        val pending = plans.filter { it.patientId == patient.id && it.status == PlanStatus.PENDING.key }
        val gameTimes =
            games
                .filter { it.patientId == patient.id && it.dataSource == MeasurementRow.DATA_SOURCE_LIVE }
                .mapNotNull { Timestamps.parse(it.recordedAt) }
        val measurementTimes =
            measurements
                .filter { it.patientId == patient.id && it.dataSource == MeasurementRow.DATA_SOURCE_LIVE }
                .mapNotNull { Timestamps.parse(it.recordedAt) }
        val assessmentTimes = own.mapNotNull { Timestamps.parse(it.assessedAt) }
        val lastActivity = listOfNotNull(gameTimes.maxOrNull(), measurementTimes.maxOrNull(), assessmentTimes.maxOrNull()).maxOrNull()
        val today = now.atZone(zone).toLocalDate()
        val activeDays7 =
            (gameTimes + measurementTimes + assessmentTimes)
                .map { it.atZone(zone).toLocalDate() }
                .filter { !it.isAfter(today) && !it.isBefore(today.minusDays(6)) }
                .toSet()
                .size
        val idleDays = (lastActivity ?: Timestamps.parse(patient.createdAt))?.let { daysBetween(it, now, zone) }
        val shoulder = movementGrades(Movement.SHOULDER_ABDUCTION, own, patient.affectedSide)
        val elbow = movementGrades(Movement.ELBOW_FLEXION, own, patient.affectedSide)
        val flags =
            buildSet {
                if (pending.isNotEmpty()) add(PatientFlag.PLAN_TO_REVIEW)
                if (shoulder.dropped || elbow.dropped) add(PatientFlag.GRADE_DROPPED)
                if (provisional.isNotEmpty()) add(PatientFlag.GRADES_TO_CONFIRM)
                // An unlinked patient cannot record anything yet: "Not linked" is the action.
                if (patient.linked && (idleDays == null || idleDays >= INACTIVE_AFTER_DAYS)) add(PatientFlag.INACTIVE)
                if (!patient.linked) add(PatientFlag.NOT_LINKED)
            }
        return PatientOverview(
            patient = patient,
            shoulder = shoulder,
            elbow = elbow,
            pendingPlans = pending.sortedByDescending { it.version },
            provisional = provisional,
            lastActivity = lastActivity,
            idleDays = idleDays,
            flags = flags,
            activeDays7 = activeDays7,
        )
    }

    /** [compute] for every patient, grouping the rows once. */
    fun computeAll(
        patients: List<PatientRow>,
        assessments: List<MmtAssessmentRow>,
        measurements: List<MeasurementRow>,
        plans: List<PlanRow>,
        games: List<GameSessionRow>,
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<PatientOverview> {
        val a = assessments.groupBy { it.patientId }
        val m = measurements.groupBy { it.patientId }
        val p = plans.groupBy { it.patientId }
        val g = games.groupBy { it.patientId }
        return patients.map { compute(it, a[it.id].orEmpty(), m[it.id].orEmpty(), p[it.id].orEmpty(), g[it.id].orEmpty(), now, zone) }
    }

    fun byUrgency(overviews: List<PatientOverview>): List<PatientOverview> = overviews.sortedWith(BY_URGENCY)

    fun summary(overviews: List<PatientOverview>): PhysioSummary = PhysioSummary(
        patients = overviews.size,
        needAttention = overviews.count { !it.onTrack },
        pendingPlans = overviews.sumOf { it.pendingPlans.size },
        unconfirmedGrades = overviews.sumOf { it.provisional.size },
    )

    /** Grades of [movement] on [affectedSide] (any side when it is not recorded). */
    fun movementGrades(
        movement: Movement,
        assessments: List<MmtAssessmentRow>,
        affectedSide: String?,
    ): MovementGrades {
        val rows =
            assessments
                .filter { it.movement == movement.key && (affectedSide == null || it.side == affectedSide) }
                .sortedWith(NEWEST_FIRST)
        return MovementGrades(
            movement = movement,
            confirmed = rows.filter { it.isConfirmed && it.clinicalGrade != null },
            latestProvisional = rows.firstOrNull { !it.isConfirmed },
        )
    }

    /** Name or patient code contains [query] (case-insensitive); a blank query matches everyone. */
    fun matches(
        patient: PatientRow,
        query: String,
    ): Boolean {
        val q = query.trim()
        return q.isEmpty() || patient.fullName.contains(q, ignoreCase = true) || patient.patientCode.contains(q, ignoreCase = true)
    }

    fun activity(
        games: List<GameSessionRow>,
        now: Instant,
    ): ActivityStats {
        val live =
            games
                .filter { it.dataSource == MeasurementRow.DATA_SOURCE_LIVE }
                .mapNotNull { g -> Timestamps.parse(g.recordedAt)?.let { g to it } }
        val weekAgo = now.minus(Duration.ofDays(7))
        val fortnightAgo = now.minus(Duration.ofDays(14))
        val recent = live.filter { it.second.isAfter(fortnightAgo) }
        val scores = recent.mapNotNull { it.first.gameScore }
        val last = live.maxByOrNull { it.second }
        return ActivityStats(
            sessionsLast7Days = live.count { it.second.isAfter(weekAgo) },
            sessionsLast14Days = recent.size,
            averageScore14Days = scores.takeIf { it.isNotEmpty() }?.average(),
            lastSession = last?.first,
            lastSessionAt = last?.second,
        )
    }

    /** Whole calendar days from [from] to [now] in [zone]; never negative. */
    fun daysBetween(
        from: Instant,
        now: Instant,
        zone: ZoneId,
    ): Long = ChronoUnit.DAYS.between(from.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate()).coerceAtLeast(0L)
}
