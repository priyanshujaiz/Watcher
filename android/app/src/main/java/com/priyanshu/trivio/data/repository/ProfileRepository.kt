package com.priyanshu.trivio.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.priyanshu.trivio.core.network.ErrorBody
import com.priyanshu.trivio.core.network.GitHubConnectDto
import com.priyanshu.trivio.core.network.ProfileDto
import com.priyanshu.trivio.core.network.TrivioApi
import com.priyanshu.trivio.data.model.BankInfo
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.EducationItem
import com.priyanshu.trivio.data.model.GitHubInfo
import com.priyanshu.trivio.data.model.RepoItem
import com.priyanshu.trivio.data.model.ExperienceItem
import com.priyanshu.trivio.data.model.Profile
import com.priyanshu.trivio.data.model.ProjectItem
import com.priyanshu.trivio.data.model.ResumeInfo
import com.priyanshu.trivio.data.model.ResumeStatus
import com.priyanshu.trivio.data.model.SkillItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** The user's profile, shared by every screen that needs it (Profile, Home greeting, ...). */
@Singleton
class ProfileRepository @Inject constructor(
    private val api: TrivioApi,
    private val json: Json,
    @ApplicationContext private val context: Context,
) {
    private val _profile = MutableStateFlow<Profile?>(null)
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    /** Fetches the latest profile. Returns a user-facing error message, or null on success. */
    suspend fun refresh(): String? = call { _profile.value = api.profile().toModel() }

    /** Uploads a PDF picked by the user. Returns a user-facing error message, or null on success. */
    suspend fun uploadResume(uri: Uri): String? {
        val file = withContext(Dispatchers.IO) { readPdf(uri) } ?: return "Couldn't open that file. Pick the PDF again."
        if (file.second.size > MAX_BYTES) return "This file is larger than 10 MB. Pick a smaller PDF."
        val part = MultipartBody.Part.createFormData(
            "file", file.first, file.second.toRequestBody("application/pdf".toMediaType()),
        )
        return call { _profile.value = api.uploadResume(part).toModel() }
    }

    /** Connects a GitHub username. Returns a user-facing error message, or null on success. */
    suspend fun connectGitHub(username: String): String? =
        call { _profile.value = api.connectGitHub(GitHubConnectDto(username)).toModel() }

    suspend fun disconnectGitHub(): String? = call { _profile.value = api.disconnectGitHub().toModel() }

    /** True while the server is still working on something for this profile. */
    private fun Profile.busy(): Boolean =
        resume?.status == ResumeStatus.PROCESSING || github?.status == ResumeStatus.PROCESSING || bank?.generating == true

    /** Polls while the resume / GitHub / question bank are being prepared. */
    suspend fun awaitParsing() {
        while (_profile.value?.busy() == true) {
            delay(POLL_MS)
            refresh()
        }
    }

    private suspend fun call(block: suspend () -> Unit): String? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        val detail = e.response()?.errorBody()?.string()?.let {
            runCatching { json.decodeFromString<ErrorBody>(it).detail }.getOrNull()
        }
        detail ?: "Something went wrong on the server (${e.code()}). Try again."
    } catch (_: IOException) {
        "Can't reach the server. Check the backend is running and the phone is connected."
    }

    private fun readPdf(uri: Uri): Pair<String, ByteArray>? = runCatching {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "resume.pdf"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        name to bytes
    }.getOrNull()

    private companion object {
        const val MAX_BYTES = 10 * 1024 * 1024
        const val POLL_MS = 2_000L
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    }

    private fun ProfileDto.toModel() = Profile(
        name = name,
        targetRole = targetRole,
        headline = headline,
        summary = summary,
        resume = resume?.let {
            ResumeInfo(
                filename = it.filename,
                status = when (it.status) {
                    "ready" -> ResumeStatus.READY
                    "failed" -> ResumeStatus.FAILED
                    else -> ResumeStatus.PROCESSING
                },
                error = it.error,
                uploadedLabel = runCatching {
                    OffsetDateTime.parse(it.uploadedAt).atZoneSameInstant(ZoneId.systemDefault()).format(DATE)
                }.getOrDefault(""),
            )
        },
        skills = skills.map { SkillItem(it.name, it.category) },
        projects = projects.map { ProjectItem(it.name, it.period, it.summary, it.tech, it.highlights) },
        experience = experience.map { ExperienceItem(it.role, it.organization, it.period, it.highlights) },
        education = education.map { EducationItem(it.degree, it.institution, it.year, it.score) },
        achievements = achievements,
        github = github?.let { g ->
            GitHubInfo(
                username = g.username,
                status = g.status.toStatus(),
                error = g.error,
                repos = g.repos.map { RepoItem(it.name, it.url, it.summary, it.stack) },
            )
        },
        bank = questionBank?.let { b ->
            BankInfo(
                generating = b.status == "generating",
                ready = b.ready.mapNotNull { (k, v) -> Category.fromApi(k)?.let { it to v } }.toMap(),
                pending = b.generating.mapNotNull { Category.fromApi(it) }.toSet(),
            )
        },
    )

    private fun String.toStatus() = when (this) {
        "ready" -> ResumeStatus.READY
        "failed" -> ResumeStatus.FAILED
        else -> ResumeStatus.PROCESSING
    }
}
