package com.priyanshu.trivio.core.voice

import android.content.Context
import android.content.Intent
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
 * Interview answers include long thinking pauses, and Android's recogniser stops after a short
 * silence. So this keeps listening: each finished phrase is added to the answer and recognition
 * restarts, until [stop] is called (the candidate taps "Done").
 * Must be used from the main thread.
 */
class SpeechListener @Inject constructor(@ApplicationContext private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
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
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(listener)
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Hints for longer pauses (not every recogniser honours them).
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
        })
    }

    private fun restartSoon() {
        stopRecognizer()
        if (active) main.postDelayed({ listen() }, 150)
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
            val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (phrase.isNotBlank()) committed.append(phrase.trim()).append(' ')
            show("")
            restartSoon()
        }

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    active = false
                    _error.value = "Microphone permission is off. Type your answer instead."
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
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
