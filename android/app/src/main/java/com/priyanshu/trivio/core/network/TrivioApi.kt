package com.priyanshu.trivio.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** Backend API. Endpoints are added phase by phase. */
interface TrivioApi {
    @GET("health")
    suspend fun health(): HealthResponse

    @GET("profile")
    suspend fun profile(): ProfileDto

    /** Uploads a resume PDF. Parsing continues in the background; poll [profile] for status. */
    @Multipart
    @POST("resume")
    suspend fun uploadResume(@Part file: MultipartBody.Part): ProfileDto

    /** Connects a GitHub username (public repos). Analysis + question bank run in the background. */
    @POST("github")
    suspend fun connectGitHub(@Body body: GitHubConnectDto): ProfileDto

    @DELETE("github")
    suspend fun disconnectGitHub(): ProfileDto

    // ----- interviews -----

    @POST("interviews")
    suspend fun startInterview(@Body body: StartInterviewDto): TurnDto

    @POST("interviews/{id}/answer")
    suspend fun answer(@Path("id") id: String, @Body body: AnswerDto): TurnDto

    @POST("interviews/{id}/end")
    suspend fun endInterview(@Path("id") id: String): InterviewSummaryDto

    @GET("interviews")
    suspend fun interviews(): List<InterviewSummaryDto>

    @GET("interviews/{id}")
    suspend fun interview(@Path("id") id: String): InterviewDetailDto

    /** A short nudge for the current question (at most one per question). */
    @POST("interviews/{id}/hint")
    suspend fun hint(@Path("id") id: String, @Body body: HintRequestDto): HintDto

    @GET("progress")
    suspend fun progress(): ProgressDto

    // ----- job match: resume vs a job description -----

    /** Starts an analysis in the background; poll [match] until status is ready. */
    @POST("matches")
    suspend fun createMatch(@Body body: MatchCreateDto): MatchSummaryDto

    @GET("matches")
    suspend fun matches(): List<MatchSummaryDto>

    @GET("matches/{id}")
    suspend fun match(@Path("id") id: String): MatchDetailDto

    @DELETE("matches/{id}")
    suspend fun deleteMatch(@Path("id") id: String)

    // ----- daily code quests -----

    /** Today's quest (prepared in the background on first call) and the streak. */
    @GET("quests/today")
    suspend fun questToday(@Query("tz") tz: String): QuestTodayDto

    @POST("quests/today/another")
    suspend fun anotherQuest(@Query("tz") tz: String): QuestTodayDto

    @GET("quests/{id}")
    suspend fun quest(@Path("id") id: String): QuestDto

    @POST("quests/{id}/answer")
    suspend fun answerQuest(@Path("id") id: String, @Body body: QuestAnswerDto): QuestDto

    // ----- open source (GSoC organisations) -----

    @GET("opensource/orgs")
    suspend fun gsocOrgs(@Query("q") query: String?): List<GsocOrgDto>

    @POST("opensource/follow")
    suspend fun follow(@Body body: FollowDto): FollowedOrgDto

    @DELETE("opensource/follow/{slug}")
    suspend fun unfollow(@Path("slug") slug: String)

    @GET("opensource/feed")
    suspend fun openSourceFeed(): FeedDto

    /** Looks for new issues now; returns only the new ones (used for notifications). */
    @POST("opensource/check")
    suspend fun checkIssues(): CheckDto

    @POST("opensource/seen")
    suspend fun markIssuesSeen()

    @POST("opensource/issues/{id}/brief")
    suspend fun issueBrief(@Path("id") id: String): BriefDto
}

@Serializable
data class QuestStepDto(val file: String, val what: String)

@Serializable
data class QuestDto(
    val id: String,
    val day: String,
    val status: String,                 // generating | open | grading | done | failed
    val error: String? = null,
    val repo: String? = null,
    @SerialName("repo_url") val repoUrl: String? = null,
    val title: String? = null,
    val task: String? = null,
    val difficulty: String? = null,
    @SerialName("start_hint") val startHint: String? = null,
    val answer: String? = null,
    val score: Int? = null,
    val verdict: String? = null,
    @SerialName("got_right") val gotRight: List<String> = emptyList(),
    val missed: List<String> = emptyList(),
    val feedback: String? = null,
    val summary: String? = null,
    val steps: List<QuestStepDto> = emptyList(),
)

@Serializable
data class QuestTodayDto(
    val quest: QuestDto? = null,
    val streak: Int,
    @SerialName("best_streak") val bestStreak: Int,
    @SerialName("total_done") val totalDone: Int,
    @SerialName("done_today") val doneToday: Boolean,
    val week: List<Boolean> = emptyList(),     // last 7 days, oldest first
)

@Serializable
data class QuestAnswerDto(val answer: String)

@Serializable
data class GsocOrgDto(
    val slug: String,
    val name: String,
    val tagline: String,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("tech_tags") val techTags: List<String> = emptyList(),
    @SerialName("on_github") val onGithub: Boolean,
    val followed: Boolean,
    @SerialName("ideas_link") val ideasLink: String? = null,
    val year: Int,
)

@Serializable
data class FollowDto(val slug: String)

@Serializable
data class FollowedOrgDto(
    val slug: String,
    val name: String,
    val owner: String,
    @SerialName("logo_url") val logoUrl: String? = null,
    val unseen: Int,
)

@Serializable
data class OrgIssueDto(
    val id: String,
    val org: String,
    @SerialName("org_logo") val orgLogo: String? = null,
    val repo: String,
    val number: Int,
    val title: String,
    val url: String,
    val labels: List<String> = emptyList(),
    val beginner: Boolean,
    @SerialName("opened_at") val openedAt: String,
    val seen: Boolean,
)

@Serializable
data class FeedDto(val orgs: List<FollowedOrgDto>, val issues: List<OrgIssueDto>, val unseen: Int)

@Serializable
data class CheckDto(val new: List<OrgIssueDto>, val error: String? = null)

@Serializable
data class BriefDto(
    val summary: String,
    val difficulty: String,
    val skills: List<String> = emptyList(),
    @SerialName("where_to_look") val whereToLook: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val comment: String,
)

@Serializable
data class HintRequestDto(val partial: String = "")

@Serializable
data class HintDto(val text: String, val used: Int, val left: Int)

@Serializable
data class MatchCreateDto(val description: String)

@Serializable
data class MatchSummaryDto(
    val id: String,
    val status: String,                // processing | ready | failed
    val role: String? = null,
    val company: String? = null,
    @SerialName("score_before") val scoreBefore: Int? = null,
    @SerialName("score_after") val scoreAfter: Int? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class MatchDetailDto(
    val id: String,
    val status: String,
    val error: String? = null,
    @SerialName("created_at") val createdAt: String,
    val result: MatchResultDto? = null,
)

@Serializable
data class MatchResultDto(
    val role: String,
    val company: String? = null,
    @SerialName("score_before") val scoreBefore: Int,
    @SerialName("score_after") val scoreAfter: Int,
    val summary: String,
    val matched: List<String> = emptyList(),
    val missing: List<String> = emptyList(),
    val suggestions: List<SuggestionDto> = emptyList(),
    val gaps: List<String> = emptyList(),
)

@Serializable
data class SuggestionDto(
    val section: String,
    val current: String,
    val suggested: String,
    val reason: String,
    val keywords: List<String> = emptyList(),
)

@Serializable
data class ProgressDto(
    val topics: List<TopicProgressDto> = emptyList(),
    val categories: List<CategoryProgressDto> = emptyList(),
)

@Serializable
data class TopicProgressDto(
    val topic: String,
    val category: String,
    val score: Int,
    val previous: Int? = null,
    val trend: String,
    val sessions: Int,
)

@Serializable
data class CategoryProgressDto(val category: String, val average: Int, val latest: Int, val interviews: Int)

@Serializable
data class StartInterviewDto(val category: String, val persona: String, val level: String = "medium")

@Serializable
data class AnswerDto(val text: String)

@Serializable
data class TurnDto(
    @SerialName("interview_id") val interviewId: String,
    val turn: Int,
    val text: String,
    val kind: String,
    @SerialName("question_number") val questionNumber: Int,
    @SerialName("total_questions") val totalQuestions: Int,
    val asked: Int,
    val done: Boolean,
)

@Serializable
data class InterviewSummaryDto(
    val id: String,
    val category: String,
    val persona: String,
    @SerialName("persona_title") val personaTitle: String,
    val title: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("duration_min") val durationMin: Int,
    @SerialName("questions_answered") val questionsAnswered: Int = 0,
    @SerialName("report_status") val reportStatus: String? = null,
    val score: Int? = null,
)

@Serializable
data class InterviewDetailDto(
    val id: String,
    val category: String,
    val persona: String,
    @SerialName("persona_title") val personaTitle: String,
    val title: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("duration_min") val durationMin: Int,
    @SerialName("report_status") val reportStatus: String? = null,
    val score: Int? = null,
    val report: ReportDto? = null,
)

@Serializable
data class ReportDto(
    val overall: Int,
    val verdict: String,
    val summary: String,
    val axes: List<AxisDto> = emptyList(),
    val strengths: List<String> = emptyList(),
    val improvements: List<ImprovementDto> = emptyList(),
    val questions: List<QuestionReviewDto> = emptyList(),
    val topics: List<TopicScoreDto> = emptyList(),
)

@Serializable
data class AxisDto(val name: String, val score: Int, val comment: String)

@Serializable
data class ImprovementDto(val concept: String, val tip: String)

@Serializable
data class QuestionReviewDto(
    val question: String,
    @SerialName("answer_summary") val answerSummary: String,
    val score: Int,
    @SerialName("went_well") val wentWell: String? = null,
    val missed: List<String> = emptyList(),
    @SerialName("better_answer") val betterAnswer: String,
)

@Serializable
data class TopicScoreDto(val topic: String, val score: Int)

@Serializable
data class GitHubConnectDto(val username: String)

@Serializable
data class RepoDto(
    val name: String,
    val url: String,
    val summary: String,
    val stack: List<String> = emptyList(),
)

@Serializable
data class GitHubDto(
    val username: String,
    val status: String,
    val error: String? = null,
    val repos: List<RepoDto> = emptyList(),
)

@Serializable
data class BankSummaryDto(
    val status: String,
    val ready: Map<String, Int> = emptyMap(),
    val generating: List<String> = emptyList(),
)

@Serializable
data class HealthResponse(
    val status: String,
    val database: Boolean,
    val redis: Boolean,
    @SerialName("llm_configured") val llmConfigured: Boolean,
    @SerialName("llm_provider") val llmProvider: String = "",
    @SerialName("llm_model") val llmModel: String = "",
    val version: String,
)

/** FastAPI error body: {"detail": "..."} */
@Serializable
data class ErrorBody(val detail: String? = null)

@Serializable
data class ProfileDto(
    val name: String? = null,
    @SerialName("target_role") val targetRole: String? = null,
    val headline: String? = null,
    val summary: String? = null,
    val resume: ResumeDto? = null,
    val skills: List<SkillDto> = emptyList(),
    val projects: List<ProjectDto> = emptyList(),
    val experience: List<ExperienceDto> = emptyList(),
    val education: List<EducationDto> = emptyList(),
    val achievements: List<String> = emptyList(),
    val github: GitHubDto? = null,
    @SerialName("question_bank") val questionBank: BankSummaryDto? = null,
)

@Serializable
data class ResumeDto(
    val id: String,
    val filename: String,
    val status: String,
    val error: String? = null,
    @SerialName("uploaded_at") val uploadedAt: String,
    @SerialName("parsed_at") val parsedAt: String? = null,
)

@Serializable
data class SkillDto(val name: String, val category: String)

@Serializable
data class ProjectDto(
    val name: String,
    val period: String? = null,
    val summary: String,
    val tech: List<String> = emptyList(),
    val highlights: List<String> = emptyList(),
)

@Serializable
data class ExperienceDto(
    val role: String,
    val organization: String,
    val period: String? = null,
    val highlights: List<String> = emptyList(),
)

@Serializable
data class EducationDto(
    val degree: String,
    val institution: String,
    val year: String? = null,
    val score: String? = null,
)
