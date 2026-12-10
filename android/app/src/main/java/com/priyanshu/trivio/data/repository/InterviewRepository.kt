package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.HomeSummary
import com.priyanshu.trivio.data.model.InterviewSummary
import com.priyanshu.trivio.data.model.Persona
import com.priyanshu.trivio.data.model.Profile
import com.priyanshu.trivio.data.model.Report
import com.priyanshu.trivio.data.model.TopicProgress
import kotlinx.coroutines.flow.Flow

/** Single entry point the UI uses for interview data. Backed by fake data until Phase 2. */
interface InterviewRepository {
    fun home(): Flow<HomeSummary>
    fun history(): Flow<List<InterviewSummary>>
    fun report(id: String): Flow<Report>
    fun topics(): Flow<List<TopicProgress>>
    fun profile(): Flow<Profile>
    fun personas(): Flow<List<Persona>>
    /** Questions for a session (max 10). Placeholder until the interview engine exists. */
    fun questions(category: Category, personaId: String): List<String>
}
