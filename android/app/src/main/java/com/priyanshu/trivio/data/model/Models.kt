package com.priyanshu.trivio.data.model

/** Interview category the candidate picks. */
enum class Category(val label: String, val blurb: String) {
    DSA("DSA", "Data structures, algorithms and live problem solving"),
    PROJECTS("Projects", "Deep dive into the projects on your resume and GitHub"),
    SYSTEM_DESIGN("System Design", "Design scalable systems end to end"),
    ARCHITECTURE("Architecture", "Patterns, trade-offs and code structure"),
}

enum class Difficulty(val label: String) { EASY("Easy"), MEDIUM("Medium"), HARD("Hard") }

/** Who is interviewing: changes tone, depth and strictness. */
data class Persona(
    val id: String,
    val title: String,
    val tagline: String,
    val style: String,
    val difficulty: Difficulty,
    val focus: List<String>,
)

data class InterviewSummary(
    val id: String,
    val title: String,
    val category: Category,
    val personaTitle: String,
    val dateLabel: String,
    val durationMin: Int,
    val score: Int,
)

data class ScoreAxis(val name: String, val description: String, val score: Int)

data class Improvement(val concept: String, val tip: String)

data class Report(
    val id: String,
    val title: String,
    val subtitle: String,
    val overall: Int,
    val verdict: String,
    val axes: List<ScoreAxis>,
    val strengths: List<String>,
    val improvements: List<Improvement>,
)

enum class Trend { UP, FLAT, DOWN }

data class TopicProgress(val topic: String, val score: Int, val trend: Trend, val sessions: Int)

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
) {
    val firstName: String? get() = name?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
    val hasParsedData: Boolean get() = skills.isNotEmpty() || projects.isNotEmpty()
}
