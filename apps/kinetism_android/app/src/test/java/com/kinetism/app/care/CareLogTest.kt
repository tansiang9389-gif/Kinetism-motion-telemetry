package com.kinetism.app.care

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CareLogTest {
    private val today = LocalDate.of(2026, 12, 5)

    private fun CareLog.done(
        patientId: String,
        day: LocalDate,
    ): Set<Int> = runBlocking { massagesDone(patientId, day).first() }

    @Test
    fun aMassageTickBelongsToItsPatientAndDay() {
        val log = CareLog.inMemory()
        log.setMassageDone("p1", today, 1, done = true)
        log.setMassageDone("p1", today, 3, done = true)
        assertEquals(setOf(1, 3), log.done("p1", today))
        assertEquals(emptySet(), log.done("p2", today), "another patient")
        assertEquals(emptySet(), log.done("p1", today.minusDays(1)), "another day")
        log.setMassageDone("p1", today, 1, done = false)
        assertEquals(setOf(3), log.done("p1", today), "untick")
    }

    @Test
    fun ticksOlderThanAWeekAreDropped() {
        val log = CareLog.inMemory()
        log.setMassageDone("p1", today.minusDays(7), 1, done = true)
        log.setMassageDone("p1", today.minusDays(6), 1, done = true)
        log.setMassageDone("p1", today, 2, done = true)
        assertEquals(emptySet(), log.done("p1", today.minusDays(7)))
        assertEquals(setOf(1), log.done("p1", today.minusDays(6)), "a week of days is kept")
    }

    @Test
    fun ticksOnThePhoneSurviveARestartAndSignOutClearsThem() {
        val context = RuntimeEnvironment.getApplication()
        CareLog.onPhone(context).setMassageDone("p1", today, 2, done = true)
        val reopened = CareLog.onPhone(context)
        assertEquals(setOf(2), reopened.done("p1", today))
        reopened.clear()
        assertEquals(emptySet(), CareLog.onPhone(context).done("p1", today))
    }
}
