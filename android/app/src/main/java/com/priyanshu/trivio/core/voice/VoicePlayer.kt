package com.priyanshu.trivio.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/**
 * Plays the interviewer's voice: streams the server's AI voice (MP3) and, if that fails,
 * falls back to the phone's built-in text-to-speech so the interview never gets stuck.
 * All callbacks arrive on the main thread.
 */
class VoicePlayer @Inject constructor(@ApplicationContext private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var generation = 0  // ignores callbacks from a clip that was stopped
    private var usingFallback = false

    fun play(url: String, fallbackText: String, onStart: () -> Unit, onDone: () -> Unit) {
        stop()
        usingFallback = false
        val gen = ++generation
        val done = { if (gen == generation) onDone() }
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setOnPreparedListener { if (gen == generation) { it.start(); onStart() } }
            setOnCompletionListener { done() }
            setOnErrorListener { _, _, _ ->
                if (gen == generation) speakFallback(fallbackText, gen, onStart, onDone)
                true
            }
            try {
                setDataSource(url)
                prepareAsync()
            } catch (_: Exception) {
                speakFallback(fallbackText, gen, onStart, onDone)
            }
        }
    }

    /** How far the AI voice has played, in ms. null when the phone's own voice is speaking instead. */
    fun positionMs(): Int? = if (usingFallback) null else player?.runCatching { currentPosition }?.getOrNull()

    /** Length of the AI voice clip in ms, when the stream reports it. */
    fun durationMs(): Int? = player?.runCatching { duration.takeIf { it > 0 } }?.getOrNull()

    fun stop() {
        generation++
        player?.runCatching { stop() }
        player?.release()
        player = null
        tts?.stop()
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }

    private fun speakFallback(text: String, gen: Int, onStart: () -> Unit, onDone: () -> Unit) {
        usingFallback = true
        val speak = {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { main.post { if (gen == generation) onStart() } }
                override fun onDone(id: String?) { main.post { if (gen == generation) onDone() } }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { main.post { if (gen == generation) onDone() } }
            })
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "turn-$gen")
        }
        if (ttsReady) {
            speak()
        } else {
            tts = TextToSpeech(context) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.language = Locale.US
                    speak()
                } else {
                    main.post { if (gen == generation) onDone() }
                }
            }
        }
    }
}
