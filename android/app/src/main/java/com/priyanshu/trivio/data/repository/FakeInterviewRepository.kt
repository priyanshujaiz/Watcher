package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Difficulty
import com.priyanshu.trivio.data.model.Persona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

/** The three interviewer personas. */
@Singleton
class FakeInterviewRepository @Inject constructor() : InterviewRepository {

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
