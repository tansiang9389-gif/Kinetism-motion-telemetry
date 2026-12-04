package com.kinetism.app.reminders

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderSchedulerTest {
    @Test
    fun theNextReminderIsLaterTodayOrTomorrowNeverNow() {
        val evening = LocalTime.of(18, 0)
        assertEquals(Duration.ofHours(8), ReminderScheduler.delayUntilNext(evening, LocalDateTime.of(2026, 12, 5, 10, 0)), "later today")
        assertEquals(Duration.ofHours(24), ReminderScheduler.delayUntilNext(evening, LocalDateTime.of(2026, 12, 5, 18, 0)), "exactly now goes to tomorrow, so it never fires twice")
        assertEquals(Duration.ofMinutes(23 * 60 + 30), ReminderScheduler.delayUntilNext(evening, LocalDateTime.of(2026, 12, 5, 18, 30)), "already past today")
        assertEquals(Duration.ofMinutes(1), ReminderScheduler.delayUntilNext(LocalTime.MIDNIGHT, LocalDateTime.of(2026, 12, 31, 23, 59)), "across the year end")
    }
}
