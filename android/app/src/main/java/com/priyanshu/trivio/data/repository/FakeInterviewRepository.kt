package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.Difficulty
import com.priyanshu.trivio.data.model.HomeSummary
import com.priyanshu.trivio.data.model.Improvement
import com.priyanshu.trivio.data.model.InterviewSummary
import com.priyanshu.trivio.data.model.Persona
import com.priyanshu.trivio.data.model.Profile
import com.priyanshu.trivio.data.model.Report
import com.priyanshu.trivio.data.model.ScoreAxis
import com.priyanshu.trivio.data.model.TopicProgress
import com.priyanshu.trivio.data.model.Trend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

/** Sample data so every screen can be built and reviewed before the backend exists. */
@Singleton
class FakeInterviewRepository @Inject constructor() : InterviewRepository {

    private val history = listOf(
        InterviewSummary("i3", "Project deep dive: Watcher", Category.PROJECTS, "Senior Engineer", "Dec 9", 24, 81),
        InterviewSummary("i2", "Graphs and BFS", Category.DSA, "Senior Engineer", "Dec 7", 31, 64),
        InterviewSummary("i1", "Design a URL shortener", Category.SYSTEM_DESIGN, "Internship Interviewer", "Dec 4", 28, 47),
    )

    override fun home(): Flow<HomeSummary> = flowOf(
        HomeSummary(
            firstName = "Priyanshu",
            readiness = 64,
            weeklyChange = 8,
            interviewsDone = history.size,
            averageScore = history.map { it.score }.average().toInt(),
            weakTopics = 3,
            questionBankReady = true,
            recent = history,
        )
    )

    override fun history(): Flow<List<InterviewSummary>> = flowOf(history)

    override fun report(id: String): Flow<Report> {
        val item = history.firstOrNull { it.id == id } ?: history.first()
        return flowOf(
            Report(
                id = item.id,
                title = item.title,
                subtitle = "${item.category.label} with ${item.personaTitle} · ${item.durationMin} min",
                overall = item.score,
                verdict = when {
                    item.score >= 75 -> "Strong answer set"
                    item.score >= 50 -> "Getting there"
                    else -> "Needs practice"
                },
                axes = listOf(
                    ScoreAxis("Technical correctness", "Were the answers right?", item.score + 6),
                    ScoreAxis("Depth of understanding", "Did you explain the why?", item.score - 9),
                    ScoreAxis("Communication", "Clear, structured and concise", item.score + 4),
                    ScoreAxis("Problem solving", "Approach, trade-offs, edge cases", item.score - 3),
                ).map { it.copy(score = it.score.coerceIn(0, 100)) },
                strengths = listOf(
                    "Explained the overlay and blocking flow clearly",
                    "Backed claims with real numbers from your project",
                    "Kept answers structured: context, approach, result",
                ),
                improvements = listOf(
                    Improvement("Room migrations", "Say how you would migrate the schema without losing user data."),
                    Improvement("Battery cost of services", "Mention foreground service limits and how you measured drain."),
                    Improvement("Testing", "Give one concrete example of a unit test for the rule engine."),
                ),
            )
        )
    }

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

    override fun profile(): Flow<Profile> = flowOf(
        Profile(
            name = "Priyanshu Ranjan",
            targetRole = "Android Developer",
            resumeFile = "Priyanshu_Resume.pdf",
            resumeUpdated = "Updated Dec 8",
            skills = listOf("Kotlin", "Jetpack Compose", "Room", "Python", "FastAPI", "Git"),
            githubUser = "priyanshujaiz",
            reposAnalysed = 5,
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

    override fun questions(category: Category, personaId: String): List<String> = when (category) {
        Category.PROJECTS -> listOf(
            "Walk me through Watcher. What problem does it solve, and why did you build it on-device?",
            "How does the app know which app is in the foreground, and what happens if the service gets killed?",
            "Why did you choose Room for storage? What would change if you needed sync across devices?",
        )
        Category.DSA -> listOf(
            "Given a grid of 0s and 1s, how would you count the islands? Talk me through your approach first.",
            "What is the time and space complexity of your solution, and can you do better on space?",
        )
        Category.SYSTEM_DESIGN -> listOf(
            "Design a URL shortener that handles 10,000 writes per second. Where would you start?",
            "How would you make redirects fast for the most popular links?",
        )
        Category.ARCHITECTURE -> listOf(
            "Why MVVM for an Android app? What problems does it solve for you?",
            "Where should business rules live, and how do you keep them testable?",
        )
    }
}
