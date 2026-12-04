package com.kinetism.app.ui.games

import android.content.Context
import android.speech.tts.TextToSpeech
import com.kinetism.domain.voice.Speaker

/** Speech rate of the spoken encouragement: a little slower than normal, for older patients. */
private const val SPEECH_RATE = 0.95f

/** The game's speech engine: the domain [Speaker] that can also be silenced and released. */
interface GameSpeaker : Speaker {
    /** Stops the line being spoken (pause, exit). */
    fun stop()

    /** Releases the engine; nothing is spoken afterwards. */
    fun shutdown()
}

/**
 * Android text-to-speech as the game's [Speaker] (desktop `voice.rs` engine). Lines spoken before
 * the engine is ready are dropped, like the desktop's. Call [shutdown] when the screen goes away.
 */
class AndroidSpeaker(
    context: Context,
) : GameSpeaker {
    private var ready = false
    private var rateSet = false
    private var counter = 0

    /** The engine failed to start (no text-to-speech on this phone). */
    var failed: Boolean = false
        private set

    // The listener never touches the engine: it may run before the constructor has returned.
    private val tts = TextToSpeech(context.applicationContext) { status -> onInit(status) }

    private fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        failed = !ready
    }

    override fun speak(
        text: String,
        urgent: Boolean,
    ) {
        if (!ready) return
        if (!rateSet) {
            tts.setSpeechRate(SPEECH_RATE)
            rateSet = true
        }
        tts.speak(text, if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "kinetism-${counter++}")
    }

    override fun stop() {
        if (ready) tts.stop()
    }

    override fun shutdown() {
        ready = false
        tts.stop()
        tts.shutdown()
    }
}
