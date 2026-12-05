package com.kinetism.app.ui.physio

import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.InviteStatus
import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.InviteRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.formatGrade
import com.kinetism.domain.model.GameLevel
import com.kinetism.domain.plans.Plan
import com.kinetism.domain.plans.PlanItem
import com.kinetism.domain.plans.PlanStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Wording and small rules shared by the physiotherapist screens (no Compose here).

const val NEEDS_CONNECTION = "This needs a connection to the Kinetism server. Check the internet and try again."

const val ASSISTANCE_PASSIVE = "passive"
const val ASSISTANCE_ACTIVE_ASSISTED = "active_assisted"
const val ASSISTANCE_ACTIVE = "active"
const val ASSISTANCE_SUPERVISED_RESISTANCE = "supervised_resistance"

/** What to tell the physiotherapist when an action failed. Their actions need a connection. */
fun actionErrorMessage(e: Throwable): String = when (e) {
    is BackendException.Offline -> NEEDS_CONNECTION
    is BackendException -> e.message?.takeIf { it.isNotBlank() } ?: "The server refused this. Try again."
    else -> "Something went wrong. Try again."
}

/** "today", "yesterday", "3 d ago", or that nothing was recorded. */
fun activityLabel(
    last: Instant?,
    now: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (last == null) return "no activity yet"
    return when (val days = PatientFlags.daysBetween(last, now, zone)) {
        0L -> "today"
        1L -> "yesterday"
        else -> "$days d ago"
    }
}

fun flagLabel(
    flag: PatientFlag,
    overview: PatientOverview,
): String = when (flag) {
    PatientFlag.PLAN_TO_REVIEW -> overview.pendingPlans.size.let { if (it == 1) "Plan to review" else "$it plans to review" }
    PatientFlag.GRADE_DROPPED -> "Grade dropped"
    PatientFlag.GRADES_TO_CONFIRM -> overview.provisional.size.let { if (it == 1) "1 grade to confirm" else "$it grades to confirm" }
    PatientFlag.INACTIVE -> if (overview.lastActivity == null) "No activity yet" else "Inactive ${overview.idleDays ?: INACTIVE_AFTER_DAYS} days"
    PatientFlag.NOT_LINKED -> "Not linked"
}

/** Greeting for the time of day. */
fun greeting(
    now: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
): String = when (now.atZone(zone).hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

/** The name without bracketed remarks ("Aina Hassan (demo physiotherapist)" → "Aina Hassan"). */
fun displayName(fullName: String): String = fullName.replace(Regex("\\s*\\([^)]*\\)"), "").trim()

/** "pnf_d1" → "Pnf d1": readable text for keys the app has no title for. */
fun humanise(key: String): String = key
    .replace('_', ' ')
    .replace('-', ' ')
    .trim()
    .replaceFirstChar { it.titlecase(Locale.ROOT) }

/**
 * Exercise name from the plan item key: the game title without its game-level prefix
 * ("Level 1 - PNF D1 Slice" → "PNF D1 Slice"), because the plan's exercise level is a
 * different number shown next to it.
 */
fun exerciseTitle(key: String): String = GameLevel
    .fromKey(key)
    ?.title
    ?.substringAfter(" - ")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: humanise(key)

fun assistanceLabel(mode: String): String = when (mode) {
    ASSISTANCE_PASSIVE -> "Passive"
    ASSISTANCE_ACTIVE_ASSISTED -> "Active-assisted"
    ASSISTANCE_ACTIVE -> "Active"
    ASSISTANCE_SUPERVISED_RESISTANCE -> "Supervised resistance"
    else -> humanise(mode)
}

fun assistanceHelp(mode: String): String? = when (mode) {
    ASSISTANCE_PASSIVE -> "The caregiver moves the arm; the patient relaxes."
    ASSISTANCE_ACTIVE_ASSISTED -> "The patient moves as much as they can; the caregiver helps."
    ASSISTANCE_ACTIVE -> "The patient moves on their own."
    ASSISTANCE_SUPERVISED_RESISTANCE -> "Resistance applied and described by the physiotherapist."
    else -> null
}

/** Exercise level ↔ MMT grade mapping (domain `exerciseLevel`). */
fun levelMeaning(level: Int): String = when (level) {
    1 -> "Grades 0–1: passive movement, the caregiver moves the arm"
    2 -> "Grade 2: active-assisted movement with the caregiver"
    3 -> "Grade 3: active movement against gravity"
    else -> "Grades 4–5: active movement (the app never adds resistance)"
}

fun sideLabel(key: String?): String = key?.let { Side.fromKey(it)?.label } ?: "Side not set"

fun affectedSideText(key: String?): String = key?.let { Side.fromKey(it) }?.let { "${it.label} side affected" } ?: "Affected side not set"

fun movementLabel(key: String): String = Movement.fromKey(key)?.label ?: humanise(key)

fun testPositionLabel(key: String): String = when (key) {
    MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY -> "Against gravity"
    "gravity_minimized" -> "Gravity minimised"
    "supervised_resistance" -> "Supervised resistance"
    MmtAssessmentRow.TEST_POSITION_UNSPECIFIED -> "Not recorded"
    else -> humanise(key)
}

fun modifierOf(row: MmtAssessmentRow): GradeModifier? = row.clinicalModifier?.let(GradeModifier::fromKey)

/** The clinician's grade with its modifier ("3+"), or null when not confirmed. */
fun confirmedGradeText(row: MmtAssessmentRow): String? = row.clinicalGrade?.takeIf { row.isConfirmed }?.let { formatGrade(it, modifierOf(row)) }

/** For screen readers: "3 plus" instead of "3+". */
fun spokenGrade(
    grade: Int,
    modifier: GradeModifier?,
): String = formatGrade(grade, modifier).let {
    when {
        it.endsWith("+") -> "${it.dropLast(1)} plus"
        it.endsWith("-") -> "${it.dropLast(1)} minus"
        else -> it
    }
}

fun formatDate(
    at: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter.ofPattern("d MMM yyyy", locale).withZone(zone).format(at)

fun formatDateTime(
    at: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", locale).withZone(zone).format(at)

fun formatDay(
    at: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter.ofPattern("d MMM", locale).withZone(zone).format(at)

/** One decimal at most, without a trailing ".0". */
fun formatNumber(value: Double): String {
    val rounded = Math.round(value * 10) / 10.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

// ------------------------------------------------------------------------- plans

/** The domain view of a stored plan, for the shared status rules. Null for an unknown status. */
fun PlanRow.toDomain(): Plan? {
    val known = PlanStatus.fromKey(status) ?: return null
    return Plan(
        id = id,
        patientId = patientId,
        version = version,
        status = known,
        rationale = rationale.orEmpty(),
        decisionNotes = decisionNotes.orEmpty(),
        decidedAt = Timestamps.parse(decidedAt),
        validUntil = Timestamps.parse(validUntil),
        createdAt = Timestamps.parse(createdAt),
        items =
        items.map {
            PlanItem(
                id = it.id.orEmpty(),
                exerciseKey = it.exerciseKey,
                exerciseLevel = it.exerciseLevel,
                assistanceMode = it.assistanceMode,
                reps = it.prescribedReps,
                caregiverRequired = it.caregiverRequired,
                caregiverInstructions = it.caregiverInstructions.orEmpty(),
                resistanceNote = it.resistanceNote.orEmpty(),
            )
        },
    )
}

/** Approved but past its end date reads as expired, even before the server marks it. */
fun PlanRow.effectiveStatus(now: Instant): PlanStatus? = toDomain()?.effectiveStatus(now)

/** The plan the patient can play now, if any. */
fun currentPlan(
    plans: List<PlanRow>,
    now: Instant,
): PlanRow? = plans.filter { it.effectiveStatus(now) == PlanStatus.APPROVED }.maxByOrNull { it.version }

/** The newest plan whose approval has ended. */
fun lastExpiredPlan(
    plans: List<PlanRow>,
    now: Instant,
): PlanRow? = plans.filter { it.effectiveStatus(now) == PlanStatus.EXPIRED }.maxByOrNull { it.version }

fun planStatusLabel(
    status: PlanStatus?,
    raw: String,
): String = when (status) {
    PlanStatus.PENDING -> "Waiting for review"
    PlanStatus.APPROVED -> "Approved"
    PlanStatus.REJECTED -> "Rejected"
    PlanStatus.CHANGES_REQUESTED -> "Changes requested"
    PlanStatus.EXPIRED -> "Expired"
    null -> humanise(raw)
}

/** Who proposed [plan]: the physiotherapist, the patient's app (its rule-based suggestion) or someone else. */
fun proposerLabel(
    plan: PlanRow,
    patient: PatientRow?,
    myUserId: String,
): String = when (plan.proposedBy) {
    null -> "Not recorded"
    myUserId -> "You"
    patient?.userId -> "The patient's app (rule-based suggestion)"
    else -> "Another physiotherapist"
}

// ----------------------------------------------------------------------- invites

/** The newest invitation made for [patientId]. */
fun latestInvite(
    invites: List<InviteRow>,
    patientId: String,
): InviteRow? = invites.filter { it.patientId == patientId }.maxByOrNull { Timestamps.parse(it.createdAt) ?: Timestamps.parse(it.expiresAt) ?: Instant.EPOCH }

fun inviteStatus(
    invite: InviteRow,
    now: Instant,
): InviteStatus = InviteStatus.of(invite.status, Timestamps.parse(invite.expiresAt), now)

/** Where the patient's invitation stands, for a patient without a linked login. */
fun inviteStatusText(
    invite: InviteRow?,
    status: InviteStatus?,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    val expires = invite?.let { Timestamps.parse(it.expiresAt) }?.let { formatDateTime(it, zone, locale) }
    return when (status) {
        null -> "No invitation yet. The patient cannot use the app until you give them a code."
        InviteStatus.ACTIVE -> if (expires != null) "Invitation active until $expires." else "Invitation active."
        InviteStatus.EXPIRED -> if (expires != null) "The last invitation expired on $expires. Create a new code." else "The last invitation expired. Create a new code."
        InviteStatus.CLAIMED -> "The invitation was used. Refresh the patient list to see the linked account."
        InviteStatus.REVOKED -> "The last invitation was revoked. Create a new code when the patient is ready."
    }
}

/** How to hand over a fresh code. */
fun inviteGuidance(
    expiresAt: Instant,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = "Share it in person or by phone, not in a group chat. It works once and expires on ${formatDateTime(expiresAt, zone, locale)}."

/** Starting text of a reminder; the physiotherapist edits it before sending. */
fun defaultReminder(patient: PatientRow): String {
    val first = displayName(patient.fullName).substringBefore(' ').trim()
    val hello = if (first.isEmpty()) "Hello" else "Hello $first"
    return "$hello, this is a reminder from your physiotherapist to do today's arm exercises in Kinetism."
}
