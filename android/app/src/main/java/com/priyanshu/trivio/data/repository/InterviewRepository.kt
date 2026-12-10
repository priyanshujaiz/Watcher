package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Persona
import kotlinx.coroutines.flow.Flow

/**
 * The interviewer personas shown in Setup (fixed content; ids match the backend).
 * Live interviews, history, reports and progress are in [SessionRepository].
 */
interface InterviewRepository {
    fun personas(): Flow<List<Persona>>
}
