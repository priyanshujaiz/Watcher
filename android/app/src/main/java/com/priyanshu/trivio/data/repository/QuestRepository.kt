package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.core.network.QuestAnswerDto
import com.priyanshu.trivio.core.network.QuestDto
import com.priyanshu.trivio.core.network.QuestTodayDto
import com.priyanshu.trivio.core.network.TrivioApi
import com.priyanshu.trivio.core.network.apiCall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Daily codebase-exploration quests and the streak. */
@Singleton
class QuestRepository @Inject constructor(
    private val api: TrivioApi,
    private val json: Json,
) {
    private val tz: String get() = ZoneId.systemDefault().id

    private val _today = MutableStateFlow<QuestTodayDto?>(null)
    /** Today's quest + streak, shared by Home and the quest screen. null until loaded. */
    val today: StateFlow<QuestTodayDto?> = _today.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    suspend fun refreshToday(): Result<QuestTodayDto> =
        apiCall(json) { api.questToday(tz) }
            .onSuccess { _today.value = it; _error.value = null }
            .onFailure { _error.value = it.message }

    suspend fun another(): Result<QuestTodayDto> =
        apiCall(json) { api.anotherQuest(tz) }.onSuccess { _today.value = it }

    suspend fun quest(id: String): Result<QuestDto> = apiCall(json) { api.quest(id) }.onSuccess(::remember)

    suspend fun answer(id: String, text: String): Result<QuestDto> =
        apiCall(json) { api.answerQuest(id, QuestAnswerDto(text)) }.onSuccess(::remember)

    /** Keeps the shared "today" state in step with a quest loaded on its own. */
    private fun remember(q: QuestDto) {
        val t = _today.value ?: return
        if (t.quest?.id == q.id) _today.value = t.copy(quest = q)
    }
}
