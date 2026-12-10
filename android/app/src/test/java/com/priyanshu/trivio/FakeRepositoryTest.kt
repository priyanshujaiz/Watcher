package com.priyanshu.trivio

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.repository.FakeInterviewRepository
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeRepositoryTest {
    private val repo = FakeInterviewRepository()

    @Test
    fun everyCategoryHasQuestionsWithinTheTenQuestionCap() {
        Category.entries.forEach { category ->
            val questions = repo.questions(category, "senior")
            assertTrue("$category has no questions", questions.isNotEmpty())
            assertTrue("$category has more than 10 questions", questions.size <= 10)
        }
    }
}
