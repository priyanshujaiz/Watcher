package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.BuildConfig
import com.priyanshu.trivio.core.network.AnswerDto
import com.priyanshu.trivio.core.network.ErrorBody
import com.priyanshu.trivio.core.network.HintRequestDto
import com.priyanshu.trivio.data.model.Hint
import com.priyanshu.trivio.core.network.InterviewDetailDto
import com.priyanshu.trivio.core.network.InterviewSummaryDto
import com.priyanshu.trivio.core.network.StartInterviewDto
import com.priyanshu.trivio.core.network.TrivioApi
import com.priyanshu.trivio.core.network.TurnDto
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.CategoryProgress
import com.priyanshu.trivio.data.model.Progress
import com.priyanshu.trivio.data.model.TopicProgress
import com.priyanshu.trivio.data.model.Trend
import com.priyanshu.trivio.data.model.Improvement
import com.priyanshu.trivio.data.model.InterviewSummary
import com.priyanshu.trivio.data.model.InterviewerTurn
import com.priyanshu.trivio.data.model.QuestionReview
import com.priyanshu.trivio.data.model.Report
import com.priyanshu.trivio.data.model.ReportState
import com.priyanshu.trivio.data.model.ScoreAxis
import com.priyanshu.trivio.data.model.TopicScore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** A failed call, with a message that can be shown to the user as-is. */
class ApiError(message: String) : Exception(message)

/** Live interviews, their history and reports (all real data from the backend). */
@Singleton
class SessionRepository @Inject constructor(
    private val api: TrivioApi,
    private val json: Json,
) {
    private val _history = MutableStateFlow<List<InterviewSummary>?>(null)
    /** Past interviews, newest first. null until first loaded. */
    val history: StateFlow<List<InterviewSummary>?> = _history.asStateFlow()

    suspend fun start(category: Category, personaId: String, level: String): Result<InterviewerTurn> =
        call { api.startInterview(StartInterviewDto(category.apiKey, personaId, level)).toModel() }

    /** A nudge for the current question; [partial] is what the candidate has said so far. */
    suspend fun hint(interviewId: String, partial: String): Result<Hint> =
        call { api.hint(interviewId, HintRequestDto(partial)).let { Hint(it.text, it.used, it.left) } }

    suspend fun answer(interviewId: String, text: String): Result<InterviewerTurn> =
        call { api.answer(interviewId, AnswerDto(text)).toModel() }

    /** Ends the interview. Returns true if a report is being written (at least one answer was given). */
    suspend fun end(interviewId: String): Result<Boolean> =
        call { api.endInterview(interviewId).reportStatus != null }

    suspend fun refreshHistory(): Result<Unit> = call { _history.value = api.interviews().map { it.toModel() } }

    private val _progress = MutableStateFlow<Progress?>(null)
    /** Weakness tracker built from every report. null until first loaded. */
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    suspend fun refreshProgress(): Result<Unit> = call {
        val p = api.progress()
        _progress.value = Progress(
            topics = p.topics.map {
                TopicProgress(
                    topic = it.topic,
                    category = Category.fromApi(it.category) ?: Category.PROJECTS,
                    score = it.score,
                    trend = when (it.trend) { "up" -> Trend.UP; "down" -> Trend.DOWN; "flat" -> Trend.FLAT; else -> Trend.NEW },
                    sessions = it.sessions,
                )
            },
            categories = p.categories.mapNotNull { c ->
                Category.fromApi(c.category)?.let { CategoryProgress(it, c.average, c.latest, c.interviews) }
            },
        )
    }

    suspend fun report(interviewId: String): ReportState =
        call { api.interview(interviewId) }.fold(
            onSuccess = { d ->
                when {
                    d.reportStatus == "ready" && d.report != null -> ReportState.Ready(d.toReport())
                    d.reportStatus == "failed" -> ReportState.Failed("We couldn't write this report. Try another interview.")
                    d.reportStatus == null -> ReportState.Failed("This interview ended before any answers, so there's no report.")
                    else -> ReportState.Generating
                }
            },
            onFailure = { ReportState.Failed(it.message ?: "Couldn't load the report.") },
        )

    /** Streams the interviewer's voice for one turn. */
    fun audioUrl(interviewId: String, turn: Int): String =
        "${BuildConfig.BASE_URL}interviews/$interviewId/turns/$turn/audio"

    // ------------------------------------------------------------------ helpers

    private suspend fun <T> call(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        val detail = e.response()?.errorBody()?.string()?.let {
            runCatching { json.decodeFromString<ErrorBody>(it).detail }.getOrNull()
        }
        Result.failure(ApiError(detail ?: "Something went wrong on the server (${e.code()}). Try again."))
    } catch (_: IOException) {
        Result.failure(ApiError("Can't reach the server. Check the backend is running and the phone is connected."))
    }

    private fun TurnDto.toModel() = InterviewerTurn(
        interviewId = interviewId, turn = turn, text = text, isFollowUp = kind == "follow_up",
        questionNumber = questionNumber, totalQuestions = totalQuestions, asked = asked, done = done,
    )

    private fun InterviewSummaryDto.toModel() = InterviewSummary(
        id = id, title = title, category = Category.fromApi(category) ?: Category.PROJECTS,
        personaTitle = personaTitle, dateLabel = dateLabel(startedAt), durationMin = durationMin, score = score,
    )

    private fun InterviewDetailDto.toReport(): Report {
        val r = report!!
        val cat = Category.fromApi(category)?.label ?: category
        return Report(
            id = id,
            title = title,
            subtitle = "$cat with $personaTitle · $durationMin min",
            overall = r.overall.coerceIn(0, 100),
            verdict = r.verdict,
            summary = r.summary,
            axes = r.axes.map { ScoreAxis(it.name, it.comment, it.score.coerceIn(0, 100)) },
            strengths = r.strengths,
            improvements = r.improvements.map { Improvement(it.concept, it.tip) },
            questions = r.questions.map {
                QuestionReview(it.question, it.answerSummary, it.score.coerceIn(0, 100), it.wentWell, it.missed, it.betterAnswer)
            },
            topics = r.topics.map { TopicScore(it.topic, it.score.coerceIn(0, 100)) },
        )
    }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
        fun dateLabel(iso: String): String = runCatching {
            OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DATE)
        }.getOrDefault("")
    }
}
