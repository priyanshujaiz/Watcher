package com.priyanshu.trivio.feature.interview

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.priyanshu.trivio.core.voice.SpeechListener
import com.priyanshu.trivio.core.voice.VoicePlayer
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.InterviewerTurn
import com.priyanshu.trivio.data.repository.SessionRepository
import com.priyanshu.trivio.navigation.InterviewRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

enum class Phase { STARTING, SPEAKING, LISTENING, THINKING, FINISHING }

data class InterviewUiState(
    val phase: Phase = Phase.STARTING,
    val personaTitle: String = "",
    val caption: String = "",            // what the interviewer said last
    val captionShown: Int = 0,           // characters of [caption] revealed so far, in step with the voice
    val isFollowUp: Boolean = false,
    val questionNumber: Int = 0,
    val totalQuestions: Int = 0,
    val answer: String = "",             // live transcript or typed text
    val typing: Boolean = false,
    val voiceAvailable: Boolean = true,  // the phone has a speech recogniser
    val micOff: Boolean = false,         // microphone permission not granted (yet)
    val hint: String? = null,            // gentle note under the answer, e.g. nothing heard yet
    val nudge: String? = null,           // the hint the candidate asked for on this question
    val nudgeLoading: Boolean = false,
    val nudgesLeft: Int = 10,            // one per question asked
    val seconds: Int = 0,
    val error: String? = null,
    val finishedId: String? = null,      // set when the report should open
    val closed: Boolean = false,         // set when the screen should close without a report
)

/**
 * Drives one live interview:
 * STARTING -> SPEAKING (interviewer voice) -> LISTENING (your answer) -> THINKING (AI decides) -> SPEAKING ...
 * -> FINISHING -> report.
 */
@HiltViewModel
class InterviewViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val sessions: SessionRepository,
    private val player: VoicePlayer,
    private val listener: SpeechListener,
) : ViewModel() {

    private val route = savedState.toRoute<InterviewRoute>()
    private val category = Category.valueOf(route.category)

    private val _state = MutableStateFlow(InterviewUiState(personaTitle = personaTitle(route.personaId)))
    val state: StateFlow<InterviewUiState> = _state.asStateFlow()

    private val _level = MutableStateFlow(0f)
    /** 0..1 loudness for the orb and wave: simulated while the interviewer speaks, real while you speak. */
    val level: StateFlow<Float> = _level.asStateFlow()

    private var current: InterviewerTurn? = null
    private var micGranted: Boolean? = null
    private var levelJob: Job? = null
    private var captionJob: Job? = null
    private var pendingRetry: (() -> Unit)? = null

    init {
        viewModelScope.launch { while (isActive) { delay(1_000); _state.update { it.copy(seconds = it.seconds + 1) } } }
        viewModelScope.launch {
            listener.text.collect { heard ->
                if (!_state.value.typing) _state.update { it.copy(answer = heard, hint = if (heard.isNotBlank()) null else it.hint) }
            }
        }
        viewModelScope.launch {
            listener.error.collect { msg -> if (msg != null) _state.update { it.copy(typing = true, voiceAvailable = false, hint = msg) } }
        }
    }

    /** Called once by the screen with the microphone permission result; starts the interview. */
    fun onMicPermission(granted: Boolean) {
        if (micGranted != null) return
        micGranted = granted
        val available = listener.isAvailable
        _state.update { it.copy(voiceAvailable = available, micOff = !granted, typing = !(granted && available)) }
        start()
    }

    /** The microphone was allowed mid-interview (from the Speak button or Settings): switch to voice. */
    fun onMicAllowed() {
        if (!_state.value.micOff) return
        micGranted = true
        _state.update { it.copy(micOff = false, hint = null) }
        if (_state.value.typing && _state.value.voiceAvailable) toggleTyping()
    }

    private fun start() {
        _state.update { it.copy(phase = Phase.STARTING, error = null) }
        mark = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            sessions.start(category, route.personaId, route.level)
                .onSuccess { log("interview created"); onTurnText(it) }
                .onFailure { fail(it.message) { start() } }
        }
    }

    // ------------------------------------------------------------------ interviewer voice
    //
    // The text of a turn and its voice arrive separately: after an answer, the voice is requested at
    // once (the server starts speaking the reaction while it is still deciding the rest), and the
    // text comes back when the decision is complete. These handlers keep the screen in step with
    // whichever arrives first.

    private enum class Voice { LOADING, PLAYING, DONE, FAILED }

    private var voiceTurn = -1
    private var voice = Voice.LOADING
    private var mark = 0L  // when the user acted (start / Done), for latency logs

    private fun playVoice(interviewId: String, turn: Int) {
        voiceTurn = turn
        voice = Voice.LOADING
        player.play(
            url = sessions.audioUrl(interviewId, turn),
            onStart = { onVoiceStarted() },
            onDone = { voice = Voice.DONE; if (textKnown()) afterSpeaking() },
            onError = { log("AI voice failed, using phone voice"); voice = Voice.FAILED; current?.takeIf { textKnown() }?.let(::speakFallback) },
        )
    }

    private fun textKnown() = current?.turn == voiceTurn

    private fun onTurnText(turn: InterviewerTurn) {
        current = turn
        val sameTurn = turn.turn == voiceTurn
        _state.update {
            it.copy(
                caption = turn.text, captionShown = 0, isFollowUp = turn.isFollowUp,
                questionNumber = turn.questionNumber, totalQuestions = turn.totalQuestions,
                nudge = null, nudgeLoading = false,  // every new question (follow-ups too) can have its own hint
            )
        }
        if (!sameTurn) {
            playVoice(turn.interviewId, turn.turn)
            return
        }
        when (voice) {
            Voice.LOADING -> Unit
            Voice.PLAYING -> revealCaption(turn.text)
            Voice.DONE -> afterSpeaking()
            Voice.FAILED -> speakFallback(turn)
        }
    }

    private fun onVoiceStarted() {
        log("voice started (turn $voiceTurn)")
        voice = Voice.PLAYING
        enterSpeaking()
        val turn = current
        if (turn != null && textKnown()) revealCaption(turn.text)
        else _state.update { it.copy(caption = "…", captionShown = 1) }  // words follow once the text arrives
    }

    private fun speakFallback(turn: InterviewerTurn) {
        enterSpeaking()
        player.speak(turn.text, onStart = { revealCaption(turn.text) }, onDone = { voice = Voice.DONE; afterSpeaking() })
    }

    private fun enterSpeaking() {
        if (_state.value.phase == Phase.SPEAKING) return
        _state.update { it.copy(phase = Phase.SPEAKING, answer = "", error = null, hint = null) }
        simulateSpeakingLevel()
    }

    private fun log(event: String) {
        Log.d(LATENCY_TAG, "$event: ${SystemClock.elapsedRealtime() - mark}ms")
    }

    /**
     * Shows the interviewer's words as they are spoken: follows the audio position (so buffering
     * pauses the text too), or a steady speaking rate when the phone's own voice is used.
     */
    private fun revealCaption(text: String) {
        captionJob?.cancel()
        val started = System.currentTimeMillis()
        captionJob = viewModelScope.launch {
            while (isActive) {
                val position = player.positionMs() ?: (System.currentTimeMillis() - started).toInt()
                val duration = player.durationMs()
                val chars = if (duration != null) (position.toLong() * text.length / duration).toInt()
                else (position * CHARS_PER_MS).toInt()
                // Reveal whole words only.
                val cut = text.indexOf(' ', chars.coerceIn(0, text.length)).let { if (it < 0) text.length else it }
                _state.update { it.copy(captionShown = maxOf(it.captionShown, cut)) }
                if (cut >= text.length) break
                delay(60)
            }
        }
    }

    private fun showWholeCaption() {
        captionJob?.cancel()
        _state.update { it.copy(captionShown = it.caption.length) }
    }

    private fun afterSpeaking() {
        showWholeCaption()
        val turn = current ?: return
        if (_state.value.phase != Phase.SPEAKING) return
        if (turn.done) finish(turn.interviewId) else listen()
    }

    private fun listen() {
        levelJob?.cancel()
        _level.value = 0f
        _state.update { it.copy(phase = Phase.LISTENING, answer = "") }
        if (!_state.value.typing) {
            listener.start()
            levelJob = viewModelScope.launch { listener.level.collect { _level.value = it } }
        }
    }

    /** Big centre button: skip the interviewer's audio, or submit the answer. */
    fun onMainButton() {
        when (_state.value.phase) {
            Phase.SPEAKING -> {
                player.stop()
                voice = Voice.DONE
                if (textKnown()) afterSpeaking()
            }
            Phase.LISTENING -> submit()
            else -> Unit
        }
    }

    fun onTyped(text: String) = _state.update { it.copy(answer = text, hint = null) }

    /** Asks for a nudge on the current question. Listening carries on while it loads. */
    fun requestHint() {
        val turn = current ?: return
        val s = _state.value
        if (s.nudge != null || s.nudgeLoading || s.phase != Phase.LISTENING) return
        _state.update { it.copy(nudgeLoading = true) }
        viewModelScope.launch {
            sessions.hint(turn.interviewId, _state.value.answer)
                .onSuccess { h -> _state.update { it.copy(nudge = h.text, nudgesLeft = h.left, nudgeLoading = false) } }
                .onFailure { e -> _state.update { it.copy(nudgeLoading = false, hint = e.message) } }
        }
    }

    fun toggleTyping() {
        val typing = !_state.value.typing
        if (typing) {
            val heard = listener.stop()
            levelJob?.cancel(); _level.value = 0f
            _state.update { it.copy(typing = true, answer = heard) }
        } else {
            _state.update { it.copy(typing = false) }
            if (_state.value.phase == Phase.LISTENING) listen()
        }
    }

    private fun submit() {
        val turn = current ?: return
        val text = if (_state.value.typing) _state.value.answer.trim() else listener.stop().ifBlank { _state.value.answer.trim() }
        levelJob?.cancel(); _level.value = 0f
        if (text.isBlank()) {
            val typing = _state.value.typing
            _state.update {
                it.copy(
                    error = null,
                    hint = if (typing) "Type your answer first, then tap Done."
                    else "I didn't catch anything yet. Speak a little louder, or tap Type to write it.",
                )
            }
            if (!typing) listen()
            return
        }
        // The hint belonged to the question just answered: clear it so the next one starts fresh.
        _state.update { it.copy(phase = Phase.THINKING, answer = text, hint = null, nudge = null, nudgeLoading = false) }
        mark = SystemClock.elapsedRealtime()
        // The reply is the turn after this answer. Ask for its voice now: the server starts speaking
        // the reaction while it is still deciding the next question.
        playVoice(turn.interviewId, turn.turn + 2)
        viewModelScope.launch {
            sessions.answer(turn.interviewId, text)
                .onSuccess { log("reply text received"); onTurnText(it) }
                .onFailure { e ->
                    player.stop()
                    voiceTurn = -1
                    _state.update { it.copy(phase = Phase.LISTENING) }
                    fail(e.message) { _state.update { it.copy(phase = Phase.LISTENING, answer = text) }; submit() }
                }
        }
    }

    private fun finish(interviewId: String) {
        levelJob?.cancel(); _level.value = 0f
        _state.update { it.copy(phase = Phase.FINISHING) }
        viewModelScope.launch {
            sessions.refreshHistory()
            _state.update { it.copy(finishedId = interviewId) }
        }
    }

    /** Leave early: the report covers the questions answered so far. */
    fun endInterview() {
        player.stop()
        listener.stop()
        levelJob?.cancel()
        val turn = current
        if (turn == null) { _state.update { it.copy(closed = true) }; return }
        _state.update { it.copy(phase = Phase.FINISHING) }
        viewModelScope.launch {
            val reportStarted = sessions.end(turn.interviewId).getOrDefault(false)
            sessions.refreshHistory()
            _state.update { if (reportStarted) it.copy(finishedId = turn.interviewId) else it.copy(closed = true) }
        }
    }

    fun retry() {
        val action = pendingRetry ?: return
        pendingRetry = null
        _state.update { it.copy(error = null) }
        action()
    }

    private fun fail(message: String?, retry: () -> Unit) {
        pendingRetry = retry
        _state.update { it.copy(error = message ?: "Something went wrong. Try again.") }
    }

    private fun simulateSpeakingLevel() {
        levelJob?.cancel()
        levelJob = viewModelScope.launch {
            while (isActive) { _level.value = 0.35f + Random.nextFloat() * 0.65f; delay(130) }
        }
    }

    override fun onCleared() {
        player.release()
        listener.release()
    }

    private companion object {
        /** The AI voice speaks about 14 characters a second (measured). */
        const val CHARS_PER_MS = 0.014
        const val LATENCY_TAG = "TrivioLatency"


        fun personaTitle(id: String) = when (id) {
            "hr" -> "HR Interviewer"
            "intern" -> "Internship Interviewer"
            "manager" -> "Hiring Manager"
            "sre" -> "On-call Lead"
            else -> "Senior Engineer"
        }
    }
}
