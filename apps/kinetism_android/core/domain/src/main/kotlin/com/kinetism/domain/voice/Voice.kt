package com.kinetism.domain.voice

/*
 * Voice encouragement (desktop `voice.rs`): the line-dropping rule, independent of the
 * platform text-to-speech engine that the [Speaker] wraps.
 */

/** The platform speech engine. `urgent` interrupts the line being spoken. */
fun interface Speaker {
    fun speak(
        text: String,
        urgent: Boolean,
    )
}

/**
 * Speaks encouragement through [speaker], dropping a line that comes less than
 * [MIN_GAP_NANOS] after the previous one unless it is urgent. A `null` [speaker] (the
 * engine did not start, see [error]) never speaks. [clock] is monotonic, in nanoseconds.
 */
class Voice(
    var enabled: Boolean,
    private val speaker: Speaker?,
    var error: String? = null,
    private val clock: () -> Long = System::nanoTime,
) {
    /** When the last line was sent, on [clock]. */
    internal var lastNanos: Long? = null
        private set

    /** Speak unless another line was spoken very recently. `urgent` interrupts. */
    fun say(
        text: String,
        urgent: Boolean,
    ) {
        if (!enabled) return
        val engine = speaker ?: return
        val last = lastNanos
        if (!urgent && last != null && clock() - last < MIN_GAP_NANOS) return
        lastNanos = clock()
        engine.speak(text, urgent)
    }

    companion object {
        const val MIN_GAP_NANOS: Long = 2_200_000_000L
    }
}
