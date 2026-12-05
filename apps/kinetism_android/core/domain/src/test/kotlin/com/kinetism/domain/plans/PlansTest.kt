package com.kinetism.domain.plans

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Port of the pure `supabase/plans.rs` test. The row-parsing tests stay with the data
 * layer, which owns the JSON mapping.
 */
class PlansTest {
    private fun plan(
        status: PlanStatus,
        until: String?,
    ): Plan = Plan(
        id = "p",
        patientId = "x",
        version = 1,
        status = status,
        rationale = "",
        decisionNotes = "",
        decidedAt = null,
        validUntil = until?.let(Instant::parse),
        createdAt = null,
        items = emptyList(),
    )

    @Test
    fun onlyACurrentApprovedPlanCanBePlayed() {
        val now = Instant.parse("2026-12-01T00:00:00Z")
        assertTrue(plan(PlanStatus.APPROVED, null).isPlayable(now))
        assertTrue(plan(PlanStatus.APPROVED, "2027-01-01T00:00:00Z").isPlayable(now))
        val lapsed = plan(PlanStatus.APPROVED, "2026-11-30T00:00:00Z")
        assertEquals(PlanStatus.EXPIRED, lapsed.effectiveStatus(now))
        for (s in listOf(PlanStatus.PENDING, PlanStatus.REJECTED, PlanStatus.CHANGES_REQUESTED, PlanStatus.EXPIRED)) {
            assertFalse(plan(s, null).isPlayable(now), "$s")
        }
    }
}
