package com.priyanshu.trivio.core.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/**
 * Plays the interviewer's voice.
 *
 * Streams the server's AI voice with ExoPlayer, tuned to start after a quarter of a second of audio
 * (the default Android player waits for several seconds). The server may hold the request open
 * while the reply is still being decided, so reads wait up to 30s. If the AI voice fails, the
 * phone's built-in text-to-speech reads the text instead, so the interview never gets stuck.
 * Must be used from the main thread; all callbacks arrive on the main thread.
 */
@OptIn(UnstableApi::class)
class VoicePlayer @Inject constructor(@ApplicationContext private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var generation = 0  // ignores callbacks from a clip that was stopped
    private var usingFallback = false

    private val sourceFactory by lazy {
        ProgressiveMediaSource.Factory(
            DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(5_000)
                .setReadTimeoutMs(30_000),
        )
    }

    private var created: ExoPlayer? = null
    private val exo: ExoPlayer get() = created ?: buildPlayer().also { created = it }

    private fun buildPlayer(): ExoPlayer =
        ExoPlayer.Builder(context)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 1_000,
                        /* maxBufferMs = */ 30_000,
                        /* bufferForPlaybackMs = */ 250,
                        /* bufferForPlaybackAfterRebufferMs = */ 500,
                    )
                    .build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ false,
            )
            .build()
            .also { it.addListener(listener) }

    private var onStart: (() -> Unit)? = null
    private var onDone: (() -> Unit)? = null
    private var onError: (() -> Unit)? = null
    private var started = false

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying && !started) {
                started = true
                onStart?.invoke()
            }
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) finish { onDone }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Before any sound: let the caller fall back. Mid-clip: treat as finished.
            if (started) finish { onDone } else finish { onError }
        }
    }

    private inline fun finish(pick: () -> (() -> Unit)?) {
        val callback = pick()
        onStart = null; onDone = null; onError = null
        callback?.invoke()
    }

    /** Streams the AI voice from [url]. [onError] means nothing could be played (use [speak] instead). */
    fun play(url: String, onStart: () -> Unit, onDone: () -> Unit, onError: () -> Unit) {
        stop()
        usingFallback = false
        started = false
        this.onStart = onStart
        this.onDone = onDone
        this.onError = onError
        exo.setMediaSource(sourceFactory.createMediaSource(MediaItem.fromUri(url)))
        exo.prepare()
        exo.playWhenReady = true
    }

    /** Reads [text] with the phone's own voice (fallback when the AI voice isn't available). */
    fun speak(text: String, onStart: () -> Unit, onDone: () -> Unit) {
        stop()
        usingFallback = true
        val gen = generation
        val say = {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { main.post { if (gen == generation) onStart() } }
                override fun onDone(id: String?) { main.post { if (gen == generation) onDone() } }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { main.post { if (gen == generation) onDone() } }
            })
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "turn-$gen")
        }
        if (ttsReady) {
            say()
        } else {
            tts = TextToSpeech(context) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.language = Locale.US
                    say()
                } else {
                    main.post { if (gen == generation) { onStart(); onDone() } }
                }
            }
        }
    }

    /** How far the AI voice has played, in ms. null when the phone's own voice is speaking instead. */
    fun positionMs(): Int? = if (usingFallback || !started) null else exo.currentPosition.toInt()

    /** Length of the AI voice clip in ms, once known (the stream may not report it). */
    fun durationMs(): Int? = if (usingFallback) null else exo.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.toInt()

    val isStarted: Boolean get() = started

    fun stop() {
        generation++
        onStart = null; onDone = null; onError = null
        started = false
        created?.run { stop(); clearMediaItems() }
        tts?.stop()
    }

    fun release() {
        stop()
        created?.release()
        created = null
        tts?.shutdown()
        tts = null
    }
}
