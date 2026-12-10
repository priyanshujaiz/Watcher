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
}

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
