package com.priyanshu.trivio.core.network

import com.priyanshu.trivio.data.repository.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

/**
 * Runs an API call and turns failures into an [ApiError] whose message can be shown as-is:
 * the server's own `detail` when it sent one, otherwise a plain explanation.
 */
suspend fun <T> apiCall(json: Json, block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    val detail = e.response()?.errorBody()?.string()?.let {
        runCatching { json.decodeFromString<ErrorBody>(it).detail }.getOrNull()
    }
    Result.failure(ApiError(detail ?: "Something went wrong on the server (${e.code()}). Try again."))
} catch (_: IOException) {
    Result.failure(ApiError("Can't reach the server. Check the backend is running and the phone is connected."))
}
