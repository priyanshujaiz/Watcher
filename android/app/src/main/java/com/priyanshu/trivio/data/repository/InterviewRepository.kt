package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Persona
import com.priyanshu.trivio.data.model.TopicProgress
import kotlinx.coroutines.flow.Flow

/**
 * Interview catalogue data that doesn't come from the backend yet.
 * Live interviews, history and reports are in [SessionRepository].
 */
interface InterviewRepository {
    fun topics(): Flow<List<TopicProgress>>
    fun personas(): Flow<List<Persona>>
}
