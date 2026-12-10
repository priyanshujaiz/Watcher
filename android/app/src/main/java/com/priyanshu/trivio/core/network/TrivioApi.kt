package com.priyanshu.trivio.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET

/** Backend API. Endpoints are added phase by phase. */
interface TrivioApi {
    @GET("health")
    suspend fun health(): HealthResponse
}

@Serializable
data class HealthResponse(
    val status: String,
    val database: Boolean,
    val redis: Boolean,
    @SerialName("llm_configured") val llmConfigured: Boolean,
    val version: String,
)
