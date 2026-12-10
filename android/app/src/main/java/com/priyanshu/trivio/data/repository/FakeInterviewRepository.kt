package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.Difficulty
import com.priyanshu.trivio.data.model.HomeSummary
import com.priyanshu.trivio.data.model.Improvement
import com.priyanshu.trivio.data.model.InterviewSummary
import com.priyanshu.trivio.data.model.Persona
import com.priyanshu.trivio.data.model.Report
import com.priyanshu.trivio.data.model.ScoreAxis
import com.priyanshu.trivio.data.model.TopicProgress
import com.priyanshu.trivio.data.model.Trend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

/** Interviewer personas (fixed) and sample topic progress (replaced by real data in D6). */
@Singleton
class FakeInterviewRepository @Inject constructor() : InterviewRepository {

    override fun topics(): Flow<List<TopicProgress>> = flowOf(
        listOf(
            TopicProgress("Graphs", 48, Trend.UP, 3),
            TopicProgress("System design: caching", 41, Trend.FLAT, 2),
            TopicProgress("Android lifecycle", 57, Trend.DOWN, 2),
            TopicProgress("Dynamic programming", 62, Trend.UP, 1),
            TopicProgress("REST API design", 78, Trend.UP, 2),
            TopicProgress("Kotlin coroutines", 84, Trend.FLAT, 3),
        )
    )


    override fun personas(): Flow<List<Persona>> = flowOf(
        listOf(
            Persona(
                "senior", "Senior Engineer", "Goes deep and asks why",
                "Pushes on trade-offs and follows up until the answer is solid.",
                Difficulty.HARD, listOf("Depth", "Trade-offs"),
            ),
            Persona(
                "hr", "HR Interviewer", "Friendly and focused on you",
                "Looks for clear stories about teamwork, ownership and goals.",
                Difficulty.EASY, listOf("Communication", "Behaviour"),
            ),
            Persona(
                "intern", "Internship Interviewer", "Fundamentals first",
                "Checks basics and how you think, with hints when you are stuck.",
                Difficulty.MEDIUM, listOf("Basics", "Thinking aloud"),
            ),
        )
    )
}
