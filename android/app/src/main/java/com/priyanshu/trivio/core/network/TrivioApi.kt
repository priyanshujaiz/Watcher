package com.priyanshu.trivio.core.network

import kotlinx.serialization.Serializable
import retrofit2.http.GET

/** Backend API. Endpoints are added phase by phase. */
interface TrivioApi {
    @GET("health")
    suspend fun health(): HealthResponse
}

@Serializable
data class HealthResponse(val status: String)
