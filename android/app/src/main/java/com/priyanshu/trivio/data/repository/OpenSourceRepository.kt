package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.core.network.BriefDto
import com.priyanshu.trivio.core.network.FeedDto
import com.priyanshu.trivio.core.network.FollowDto
import com.priyanshu.trivio.core.network.GsocOrgDto
import com.priyanshu.trivio.core.network.OrgIssueDto
import com.priyanshu.trivio.core.network.TrivioApi
import com.priyanshu.trivio.core.network.apiCall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Followed Google Summer of Code organisations and their new issues. */
@Singleton
class OpenSourceRepository @Inject constructor(
    private val api: TrivioApi,
    private val json: Json,
) {
    private val _feed = MutableStateFlow<FeedDto?>(null)
    /** Followed organisations and their issues, newest first. null until loaded. */
    val feed: StateFlow<FeedDto?> = _feed.asStateFlow()

    private val briefs = mutableMapOf<String, BriefDto>()

    suspend fun refreshFeed(): Result<FeedDto> = apiCall(json) { api.openSourceFeed() }.onSuccess { _feed.value = it }

    suspend fun orgs(query: String?): Result<List<GsocOrgDto>> =
        apiCall(json) { api.gsocOrgs(query?.trim()?.ifEmpty { null }) }

    suspend fun follow(slug: String): Result<Unit> = apiCall(json) { api.follow(FollowDto(slug)); Unit }
        .onSuccess { refreshFeed() }

    suspend fun unfollow(slug: String): Result<Unit> = apiCall(json) { api.unfollow(slug) }
        .onSuccess { refreshFeed() }

    /** Asks the server to look for new issues now. Returns only the new ones. */
    suspend fun check(): Result<List<OrgIssueDto>> = apiCall(json) { api.checkIssues() }
        .map { it.new }
        .onSuccess { if (it.isNotEmpty()) refreshFeed() }

    suspend fun markSeen(): Result<Unit> = apiCall(json) { api.markIssuesSeen() }
        .onSuccess { _feed.value = _feed.value?.let { f -> f.copy(unseen = 0, orgs = f.orgs.map { it.copy(unseen = 0) }) } }

    fun issue(id: String): OrgIssueDto? = _feed.value?.issues?.firstOrNull { it.id == id }

    suspend fun brief(id: String): Result<BriefDto> =
        briefs[id]?.let { Result.success(it) } ?: apiCall(json) { api.issueBrief(id) }.onSuccess { briefs[id] = it }
}
