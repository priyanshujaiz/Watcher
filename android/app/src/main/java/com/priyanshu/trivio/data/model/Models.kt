package com.priyanshu.trivio.data.model

/** Interview category the candidate picks. */
enum class Category(val label: String, val blurb: String, val apiKey: String) {
    PROJECTS("Projects", "Deep dive into the projects on your resume and GitHub", "projects"),
    DSA("DSA", "Data structures, algorithms and problem solving, out loud", "dsa"),
    SYSTEM_DESIGN("System Design", "Design scalable systems, often your own projects at scale", "system_design"),
    ARCHITECTURE("Architecture", "Patterns, trade-offs and how your code is structured", "architecture"),
    BEHAVIORAL("Behavioral", "Teamwork, ownership, conflict and your story", "behavioral"),
    WHAT_IF("What-If", "Live incident drills on your own projects: outages, traffic spikes, lost data", "what_if");

    companion object {
        fun fromApi(key: String): Category? = entries.firstOrNull { it.apiKey == key }
    }
}

enum class Difficulty(val label: String, val apiKey: String) { EASY("Easy", "easy"), MEDIUM("Medium", "medium"), HARD("Hard", "hard") }

/**
 * One way to run an interview in a category: who interviews (persona, which sets tone and voice)
 * and at what level (which sets how hard the questions are).
 */
data class Round(
    val personaId: String,      // backend persona: senior, hr, intern, manager
    val level: Difficulty,
    val title: String,
    val tagline: String,
    val style: String,
    val focus: List<String>,
) {
    val key: String get() = "$personaId-${level.apiKey}"
}

data class InterviewSummary(
    val id: String,
    val title: String,
    val category: Category,
    val personaTitle: String,
    val dateLabel: String,
    val durationMin: Int,
    val score: Int?,              // null while the report is being written
)

data class ScoreAxis(val name: String, val description: String, val score: Int)

data class Improvement(val concept: String, val tip: String)

data class QuestionReview(
    val question: String,
    val answerSummary: String,
    val score: Int,
    val wentWell: String?,
    val missed: List<String>,
    val betterAnswer: String,
)

data class TopicScore(val topic: String, val score: Int)

data class Report(
    val id: String,
    val title: String,
    val subtitle: String,
    val overall: Int,
    val verdict: String,
    val summary: String,
    val axes: List<ScoreAxis>,
    val strengths: List<String>,
    val improvements: List<Improvement>,
    val questions: List<QuestionReview>,
    val topics: List<TopicScore>,
)

/** Report screen state: the report may still be being written. */
sealed interface ReportState {
    data object Loading : ReportState
    data object Generating : ReportState
    data class Ready(val report: Report) : ReportState
    data class Failed(val message: String) : ReportState
}

/** One thing the interviewer says. */
data class InterviewerTurn(
    val interviewId: String,
    val turn: Int,
    val text: String,
    val isFollowUp: Boolean,
    val questionNumber: Int,
    val totalQuestions: Int,
    val asked: Int,
    val done: Boolean,
)

enum class Trend { UP, FLAT, DOWN, NEW }

/** A nudge for the current question. [left] = hints still available in this interview. */
data class Hint(val text: String, val used: Int, val left: Int)

// ------------------------------------------------------------------ job match

data class MatchSummary(
    val id: String,
    val ready: Boolean,
    val failed: Boolean,
    val role: String?,
    val company: String?,
    val scoreBefore: Int?,
    val scoreAfter: Int?,
    val dateLabel: String,
)

data class Suggestion(val section: String, val current: String, val suggested: String, val reason: String, val keywords: List<String>)

data class MatchResult(
    val role: String,
    val company: String?,
    val scoreBefore: Int,
    val scoreAfter: Int,
    val summary: String,
    val matched: List<String>,
    val missing: List<String>,
    val suggestions: List<Suggestion>,
    val gaps: List<String>,
)

sealed interface MatchState {
    data object Working : MatchState
    data class Ready(val result: MatchResult) : MatchState
    data class Failed(val message: String) : MatchState
}

data class TopicProgress(
    val topic: String,
    val category: Category,
    val score: Int,
    val trend: Trend,
    val sessions: Int,
)

data class CategoryProgress(val category: Category, val average: Int, val latest: Int, val interviews: Int)

/** Weakness tracker: every topic you've been asked about, weakest first. */
data class Progress(val topics: List<TopicProgress>, val categories: List<CategoryProgress>) {
    val weak: List<TopicProgress> get() = topics.filter { it.score < WEAK_BELOW }
    val strong: List<TopicProgress> get() = topics.filter { it.score >= WEAK_BELOW }.sortedByDescending { it.score }

    companion object {
        const val WEAK_BELOW = 60
    }
}

data class HomeSummary(
    val firstName: String,
    val readiness: Int,           // 0..100
    val weeklyChange: Int,        // readiness points gained (or lost) this week
    val interviewsDone: Int,
    val averageScore: Int,
    val weakTopics: Int,
    val questionBankReady: Boolean,
    val recent: List<InterviewSummary>,
)

// ----- Profile (real data from the backend, extracted from the uploaded resume) -----

enum class ResumeStatus { PROCESSING, READY, FAILED }

data class RepoItem(val name: String, val url: String, val summary: String, val stack: List<String>)

data class GitHubInfo(val username: String, val status: ResumeStatus, val error: String?, val repos: List<RepoItem>)

/** Question bank progress: questions ready per category, and categories still being written. */
data class BankInfo(val generating: Boolean, val ready: Map<Category, Int>, val pending: Set<Category>) {
    val total: Int get() = ready.values.sum()
}

data class ResumeInfo(
    val filename: String,
    val status: ResumeStatus,
    val error: String?,
    val uploadedLabel: String,   // e.g. "Dec 10"
)

data class SkillItem(val name: String, val category: String)

data class ProjectItem(
    val name: String,
    val period: String?,
    val summary: String,
    val tech: List<String>,
    val highlights: List<String>,
)

data class ExperienceItem(
    val role: String,
    val organization: String,
    val period: String?,
    val highlights: List<String>,
)

data class EducationItem(val degree: String, val institution: String, val year: String?, val score: String?)

data class Profile(
    val name: String?,
    val targetRole: String?,
    val headline: String?,
    val summary: String?,
    val resume: ResumeInfo?,
    val skills: List<SkillItem>,
    val projects: List<ProjectItem>,
    val experience: List<ExperienceItem>,
    val education: List<EducationItem>,
    val achievements: List<String>,
    val github: GitHubInfo?,
    val bank: BankInfo?,
) {
    val firstName: String? get() = name?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
    val hasParsedData: Boolean get() = skills.isNotEmpty() || projects.isNotEmpty()
}
