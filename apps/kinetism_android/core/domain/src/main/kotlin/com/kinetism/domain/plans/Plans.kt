package com.kinetism.domain.plans

import java.time.Instant

/*
 * Exercise plans (pure rules of the desktop `supabase/plans.rs`). A plan is only a
 * proposal until a physiotherapist approves it; the database refuses to save game
 * sessions against anything else. Row parsing and HTTP live in the data layer.
 */

enum class PlanStatus(
    val key: String,
    val label: String,
) {
    PENDING("pending", "PENDING"),
    APPROVED("approved", "APPROVED"),
    REJECTED("rejected", "REJECTED"),
    CHANGES_REQUESTED("changes_requested", "CHANGES REQUESTED"),
    EXPIRED("expired", "EXPIRED"),
    ;

    companion object {
        fun fromKey(key: String): PlanStatus? = entries.firstOrNull { it.key == key }
    }
}

data class PlanItem(
    val id: String,
    val exerciseKey: String,
    val exerciseLevel: Int,
    val assistanceMode: String,
    val reps: Int?,
    val caregiverRequired: Boolean,
    val caregiverInstructions: String,
    /**
     * The physiotherapist's own description of any resistance they apply. The app never
     * sets or measures resistance.
     */
    val resistanceNote: String,
)

data class Plan(
    val id: String,
    val patientId: String,
    val version: Int,
    val status: PlanStatus,
    val rationale: String,
    val decisionNotes: String,
    val decidedAt: Instant?,
    val validUntil: Instant?,
    val createdAt: Instant?,
    val items: List<PlanItem>,
) {
    /**
     * The status to show: an approved plan past its end date is expired even before the
     * server has marked it.
     */
    fun effectiveStatus(now: Instant): PlanStatus = if (status == PlanStatus.APPROVED && validUntil != null && validUntil <= now) {
        PlanStatus.EXPIRED
    } else {
        status
    }

    fun isPlayable(now: Instant): Boolean = effectiveStatus(now) == PlanStatus.APPROVED
}
