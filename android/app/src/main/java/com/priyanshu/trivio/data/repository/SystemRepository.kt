package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.core.network.TrivioApi
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** What the app knows about the backend connection. */
sealed interface ServerStatus {
    data object Checking : ServerStatus
    data class Online(val servicesOk: Boolean, val aiReady: Boolean, val aiModel: String) : ServerStatus
    data object Offline : ServerStatus
}

@Singleton
class SystemRepository @Inject constructor(private val api: TrivioApi) {
    suspend fun serverStatus(): ServerStatus = try {
        val h = api.health()
        ServerStatus.Online(servicesOk = h.status == "ok", aiReady = h.llmConfigured, aiModel = h.llmModel)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ServerStatus.Offline
    }
}
