package com.kinetism.domain.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `voice.rs` unit tests, with a fake clock instead of shifting `last` back. */
class VoiceTest {
    private var nowNanos = 10_000_000_000L
    private val spoken = mutableListOf<Pair<String, Boolean>>()

    /** A voice wired to a list instead of the speech engine. */
    private fun listening(enabled: Boolean): Voice = Voice(enabled, speaker = { text, urgent -> spoken += text to urgent }, clock = { nowNanos })

    private fun heard(): List<Pair<String, Boolean>> = spoken.toList().also { spoken.clear() }

    @Test
    fun linesCloserThanTheGapAreDroppedUnlessUrgent() {
        val voice = listening(true)
        voice.say("Nice slice!", false)
        voice.say("Combo 2!", false)
        assertEquals(listOf("Nice slice!" to false), heard(), "the second line came too soon")
        voice.say("Watch out, bomb!", true)
        assertEquals(listOf("Watch out, bomb!" to true), heard(), "urgent lines interrupt")
        voice.say("Keep going", false)
        assertTrue(heard().isEmpty(), "an urgent line restarts the gap")

        val urgentAt = nowNanos
        nowNanos = urgentAt + 1_500_000_000L
        voice.say("Still too soon", false)
        assertTrue(heard().isEmpty(), "1.5 s is inside the 2.2 s gap")
        nowNanos = urgentAt + Voice.MIN_GAP_NANOS + 100_000_000L
        voice.say("Halfway there", false)
        assertEquals(listOf("Halfway there" to false), heard())
    }

    @Test
    fun aMutedVoiceOrMissingSpeechEngineStaysSilent() {
        val voice = listening(false)
        voice.say("Recorded. 90 degrees.", true)
        assertTrue(heard().isEmpty())
        assertNull(voice.lastNanos, "muted lines do not start the gap")
        voice.enabled = true
        voice.say("Recorded. 90 degrees.", false)
        assertEquals(listOf("Recorded. 90 degrees." to false), heard(), "unmuting speaks straight away")

        val noEngine = Voice(enabled = true, speaker = null, error = "Text-to-speech unavailable", clock = { nowNanos })
        noEngine.say("Recorded. 90 degrees.", true)
        assertNull(noEngine.lastNanos, "nothing was sent")
    }
}
