package com.priyanshu.trivio.core.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * Turns the candidate's speech into text with the phone's speech recogniser.
 *
 * Interview answers include long thinking pauses. On Android 13+ this uses one continuous
 * (segmented) session that hands back each phrase as it ends; on older phones, where the recogniser
 * stops after a short silence, it restarts at once. Either way it keeps listening until [stop] is
 * called (the candidate taps "Done"). Recognition runs on the device where possible.
 * Must be used from the main thread.
 */
class SpeechListener @Inject constructor(@ApplicationContext private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var compat = false  // true once the on-device / continuous mode failed on this phone
    private val committed = StringBuilder()

    private val _text = MutableStateFlow("")
    /** Everything heard so far in this answer (finished phrases + the phrase in progress). */
    val text: StateFlow<String> = _text.asStateFlow()

    private val _level = MutableStateFlow(0f)
    /** Voice loudness 0..1, for the wave animation. */
    val level: StateFlow<Float> = _level.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    private companion object {
        /** Errors that mean "the on-device / continuous mode isn't supported", not "no speech at all". */
        val FAST_MODE_ERRORS = setOf(
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        )
    }

    fun start() {
        stopRecognizer()
        committed.clear()
        _text.value = ""
        _error.value = null
        active = true
        listen()
    }

    /** Stops listening and returns the full answer. */
    fun stop(): String {
        active = false
        stopRecognizer()
        _level.value = 0f
        return _text.value.trim()
    }

    fun release() {
        active = false
        stopRecognizer()
    }

    private fun listen() {
        if (!active) return
        // One recogniser for the whole answer: creating a new one per phrase costs time and words.
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // On-device recognition: words show up faster and nothing waits on the network.
            // Not every phone has the offline language pack; [compat] falls back to the standard mode.
            if (!compat) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            if (!compat && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Android 13+: one continuous session that hands back each phrase as it ends,
                // instead of stopping at every pause. It ends only after a long silence.
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 60_000L)
            } else {
                // Hints for longer pauses (not every recogniser honours them).
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            }
        })
    }

    /** The session ended (silence, or a recogniser that doesn't do segments): start the next one. */
    private fun restartSoon() {
        if (active) main.post { listen() }
    }

    private fun commit(results: Bundle?) {
        val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        if (phrase.isNotBlank()) committed.append(phrase.trim()).append(' ')
        show("")
    }

    private fun stopRecognizer() {
        recognizer?.runCatching { cancel(); destroy() }
        recognizer = null
    }

    private fun show(partial: String) {
        _text.value = listOf(committed.toString().trim(), partial.trim()).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResults(results: Bundle?) {
            show(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
        }

        override fun onResults(results: Bundle?) {
            commit(results)
            restartSoon()
        }

        // Segmented sessions (Android 13+): a phrase finished, the session keeps listening.
        override fun onSegmentResults(segmentResults: Bundle) = commit(segmentResults)

        override fun onEndOfSegmentedSession() = restartSoon()

        override fun onError(error: Int) {
            if (!compat && error in FAST_MODE_ERRORS) {
                // The fast on-device / continuous mode isn't available here: use the standard mode.
                compat = true
                stopRecognizer()
                if (active) main.postDelayed({ listen() }, 100)
                return
            }
            when (error) {
                // A previous session hadn't fully stopped: start over with a fresh recogniser.
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    stopRecognizer()
                    if (active) main.postDelayed({ listen() }, 100)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    active = false
                    _error.value = "Microphone permission is off. Type your answer instead."
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> {
                    active = false
                    _error.value = "Speech recognition isn't available right now. Type your answer instead."
                }
                // No speech yet, silence timeout, busy: just keep listening.
                else -> restartSoon()
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            _level.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { _level.value = 0f }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
