package com.kinetism.domain.model

import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.gradeShoulderAbduction
import com.kinetism.domain.clinical.mmtTitle
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `model.rs` unit tests. */
class ModelTest {
    private fun record(
        grade: Int,
        title: String,
    ): MeasurementRecord = MeasurementRecord(
        id = newId("rec"),
        patientId = "p1",
        patientName = "Siti",
        bodyPart = Movement.SHOULDER_ABDUCTION.bodyPart,
        movement = Movement.SHOULDER_ABDUCTION,
        side = Side.LEFT,
        arm = Anthropometrics(),
        angleDegrees = 40.0,
        peakAngleDegrees = 42.0,
        forceNewtons = 20.0,
        torqueNm = null,
        mmtGrade = grade,
        mmtTitle = title,
        mmtRationale = "",
        mmtSource = MmtSource.AUTO,
        autoMmtGrade = grade,
        mmtModifier = null,
        attemptNumber = 1,
        elbowFlexionDegrees = null,
        planeDegrees = null,
        recordedAt = null,
        source = SOURCE_DESKTOP,
    )

    private fun nowMicros(): Long {
        val now = Instant.now()
        return now.epochSecond * 1_000_000L + now.nano / 1_000
    }

    @Test
    fun newIdIsPrefixThenCreationTimeThenFourHexDigits() {
        val before = nowMicros()
        val id = newId("game-session")
        val after = nowMicros()
        val parts = id.split('-')
        val suffix = parts[parts.size - 1]
        val micros = parts[parts.size - 2]
        val prefix = parts.dropLast(2).joinToString("-")
        assertEquals("game-session", prefix, id)
        val made = assertNotNull(micros.toLongOrNull(), "no timestamp in $id")
        assertTrue(made in before..after, "$id was made between $before and $after")
        assertTrue(suffix.length == 4 && suffix.all { it in '0'..'9' || it in 'a'..'f' }, id)
    }

    @Test
    fun idsMadeOneAfterAnotherNeverCollide() {
        val ids = HashSet<String>()
        val suffixes = HashSet<String>()
        repeat(200) {
            val id = newId("rec")
            suffixes.add(id.substringAfterLast('-'))
            ids.add(id)
            // Saves are user actions: never two in the same microsecond.
            val made = nowMicros()
            while (nowMicros() == made) {
                Thread.onSpinWait()
            }
        }
        assertEquals(200, ids.size, "every id is unique")
        assertTrue(
            suffixes.size >= 190,
            "the suffix is random, not a counter or constant: ${suffixes.size} distinct",
        )
    }

    @Test
    fun badgeShowsTheSavedGradeIncludingAPhysioOverride() {
        for (peak in listOf(0.0, 10.0, 45.0, 95.0)) {
            val mmt = gradeShoulderAbduction(peak, null, null)
            assertEquals(
                mmt.badge(),
                record(mmt.grade, mmt.title).badge(),
                "the saved record repeats the live grade chip at $peak deg",
            )
        }
        // How the measure screen applies a physio grade.
        var confirmed = record(3, mmtTitle(3))
        assertEquals("Grade 3 / 5 (Fair)", confirmed.badge())
        confirmed = confirmed.copy(mmtGrade = 4, mmtTitle = mmtTitle(4), mmtSource = MmtSource.PHYSIO)
        assertEquals("Grade 4 / 5 (Good)", confirmed.badge())
    }

    @Test
    fun everyLevelIsFoundByItsKeyAndIndex() {
        assertEquals(GameLevel.entries.toSet(), (GameLevel.ALL + GameLevel.REACH + GameLevel.ACTIVE).toSet())
        for (level in GameLevel.entries) {
            assertEquals(level, GameLevel.fromKey(level.key))
            assertEquals(level, GameLevel.fromIndex(level.index.toLong()))
            assertEquals(level.ordinal, level.index, "$level sorts like the desktop")
            assertEquals(level !in GameLevel.ALL, level.isReach(), "$level")
            level.next()?.let { assertEquals(level, it.previous(), "$level unlocks $it") }
        }
        assertNull(GameLevel.fromKey("pnf_d3"))
        assertNull(GameLevel.fromIndex(-1))
    }
}
