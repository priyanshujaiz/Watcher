package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.core.network.ErrorBody
import com.priyanshu.trivio.core.network.MatchCreateDto
import com.priyanshu.trivio.core.network.MatchSummaryDto
import com.priyanshu.trivio.core.network.TrivioApi
import com.priyanshu.trivio.data.model.MatchResult
import com.priyanshu.trivio.data.model.MatchState
import com.priyanshu.trivio.data.model.MatchSummary
import com.priyanshu.trivio.data.model.Suggestion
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

/** Job match: the resume checked against job descriptions (analysed on the server). */
@Singleton
class MatchRepository @Inject constructor(
    private val api: TrivioApi,
    private val json: Json,
) {
    private val _matches = MutableStateFlow<List<MatchSummary>?>(null)
    /** Past analyses, newest first. null until first loaded. */
    val matches: StateFlow<List<MatchSummary>?> = _matches.asStateFlow()

    suspend fun refresh(): Result<Unit> = call { _matches.value = api.matches().map { it.toModel() } }

    /** Starts an analysis; returns its id (poll [state] until it's ready). */
    suspend fun create(description: String): Result<String> = call { api.createMatch(MatchCreateDto(description)).id }

    suspend fun state(id: String): MatchState = call { api.match(id) }.fold(
        onSuccess = { d ->
            val r = d.result
            when {
                d.status == "ready" && r != null -> MatchState.Ready(
                    MatchResult(
                        role = r.role, company = r.company, scoreBefore = r.scoreBefore.coerceIn(0, 100),
                        scoreAfter = r.scoreAfter.coerceIn(0, 100), summary = r.summary, matched = r.matched,
                        missing = r.missing, gaps = r.gaps,
                        suggestions = r.suggestions.map { Suggestion(it.section, it.current, it.suggested, it.reason, it.keywords) },
                    )
                )
                d.status == "failed" -> MatchState.Failed(d.error ?: "Couldn't analyse this job description.")
                else -> MatchState.Working
            }
        },
        onFailure = { MatchState.Failed(it.message ?: "Couldn't load this analysis.") },
    )

    suspend fun delete(id: String): Result<Unit> = call {
        api.deleteMatch(id)
        _matches.value = _matches.value?.filterNot { it.id == id }
    }

    private fun MatchSummaryDto.toModel() = MatchSummary(
        id = id, ready = status == "ready", failed = status == "failed", role = role, company = company,
        scoreBefore = scoreBefore, scoreAfter = scoreAfter, dateLabel = dateLabel(createdAt),
    )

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

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
        fun dateLabel(iso: String): String = runCatching {
            OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DATE)
        }.getOrDefault("")
    }
}
