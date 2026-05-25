package com.kimjiahn.llmexperimentdemo.inference

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

data class EdgeServerCheckResult(
    val success: Boolean,
    val latencyMs: Long,
    val healthStatus: String?,
    val service: String?,
    val modelLoaded: Boolean?,
    val modelId: String?,
    val modelStatus: String?,
    val errorType: String?,
    val errorMessage: String?
)

object CloudModelServerClient {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    fun normalizeServerUrl(serverUrl: String): String =
        serverUrl.trim().trimEnd('/')

    suspend fun checkServer(serverUrl: String, apiKey: String): EdgeServerCheckResult =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val baseUrl = normalizeServerUrl(serverUrl)
            if (baseUrl.isBlank()) {
                return@withContext EdgeServerCheckResult(
                    success = false,
                    latencyMs = 0L,
                    healthStatus = null,
                    service = null,
                    modelLoaded = null,
                    modelId = null,
                    modelStatus = null,
                    errorType = "VALIDATION_ERROR",
                    errorMessage = "serverUrl is empty"
                )
            }
            try {
                val healthRequest = Request.Builder()
                    .url("$baseUrl/health")
                    .get()
                    .header("Accept", "application/json")
                    .build()
                val healthResponse = httpClient.newCall(healthRequest).execute()
                val healthBody = healthResponse.body?.string()
                if (!healthResponse.isSuccessful) {
                    return@withContext EdgeServerCheckResult(
                        success = false,
                        latencyMs = System.currentTimeMillis() - startMs,
                        healthStatus = null,
                        service = null,
                        modelLoaded = null,
                        modelId = null,
                        modelStatus = null,
                        errorType = mapError(healthResponse.code, extractServerErrorCode(healthBody)),
                        errorMessage = extractServerErrorMessage(healthBody) ?: "health check failed: HTTP ${healthResponse.code}"
                    )
                }

                val healthJson = JSONObject(healthBody ?: "{}")
                val healthStatus = healthJson.optNullableString("status")
                val service = healthJson.optNullableString("service")
                val modelLoaded = if (healthJson.has("model_loaded") && !healthJson.isNull("model_loaded")) {
                    healthJson.optBoolean("model_loaded")
                } else null

                if (apiKey.isBlank()) {
                    return@withContext EdgeServerCheckResult(
                        success = false,
                        latencyMs = System.currentTimeMillis() - startMs,
                        healthStatus = healthStatus,
                        service = service,
                        modelLoaded = modelLoaded,
                        modelId = null,
                        modelStatus = null,
                        errorType = "AUTH_ERROR",
                        errorMessage = "apiKey is empty"
                    )
                }

                val modelRequest = Request.Builder()
                    .url("$baseUrl/v1/models")
                    .get()
                    .header("Accept", "application/json")
                    .header("X-API-Key", apiKey)
                    .build()
                val modelResponse = httpClient.newCall(modelRequest).execute()
                val modelBody = modelResponse.body?.string()
                if (!modelResponse.isSuccessful) {
                    return@withContext EdgeServerCheckResult(
                        success = false,
                        latencyMs = System.currentTimeMillis() - startMs,
                        healthStatus = healthStatus,
                        service = service,
                        modelLoaded = modelLoaded,
                        modelId = null,
                        modelStatus = null,
                        errorType = mapError(modelResponse.code, extractServerErrorCode(modelBody)),
                        errorMessage = extractServerErrorMessage(modelBody) ?: "model list failed: HTTP ${modelResponse.code}"
                    )
                }

                val modelsJson = JSONObject(modelBody ?: "{}")
                val models = modelsJson.optJSONArray("models")
                var foundModelId: String? = null
                var foundModelStatus: String? = null
                if (models != null) {
                    for (index in 0 until models.length()) {
                        val model = models.optJSONObject(index) ?: continue
                        val id = model.optNullableString("id")
                        if (id == "qwen3:14b") {
                            foundModelId = id
                            foundModelStatus = model.optNullableString("status")
                            break
                        }
                    }
                }

                val available = foundModelId == "qwen3:14b" && foundModelStatus == "available"
                EdgeServerCheckResult(
                    success = available,
                    latencyMs = System.currentTimeMillis() - startMs,
                    healthStatus = healthStatus,
                    service = service,
                    modelLoaded = modelLoaded,
                    modelId = foundModelId,
                    modelStatus = foundModelStatus,
                    errorType = if (available) null else "MODEL_UNAVAILABLE",
                    errorMessage = if (available) null else "qwen3:14b is not available"
                )
            } catch (e: Exception) {
                EdgeServerCheckResult(
                    success = false,
                    latencyMs = System.currentTimeMillis() - startMs,
                    healthStatus = null,
                    service = null,
                    modelLoaded = null,
                    modelId = null,
                    modelStatus = null,
                    errorType = exceptionToErrorType(e),
                    errorMessage = e.message
                )
            }
        }

    fun extractServerErrorCode(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optNullableString("code")
                ?: json.optNullableString("error_type")
                ?: json.optNullableString("code")
        }.getOrNull()
    }

    fun extractServerErrorMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optNullableString("message")
                ?: json.optNullableString("message")
        }.getOrNull()
    }

    fun mapError(httpCode: Int?, serverCode: String?): String {
        val code = serverCode?.uppercase()
        return when {
            httpCode == 401 || code == "UNAUTHORIZED" -> "AUTH_ERROR"
            httpCode == 422 || code == "INVALID_REQUEST" -> "VALIDATION_ERROR"
            httpCode == 503 || code == "MODEL_UNAVAILABLE" -> "MODEL_UNAVAILABLE"
            httpCode == 504 || code == "TIMEOUT" -> "TIMEOUT"
            code == "TIMEOUT" -> "TIMEOUT"
            code == "MODEL_ERROR" -> "MODEL_ERROR"
            code == "SERVER_BUSY" -> "SERVER_BUSY"
            httpCode != null && httpCode >= 400 -> "HTTP_$httpCode"
            else -> "UNKNOWN_ERROR"
        }
    }

    fun exceptionToErrorType(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "TIMEOUT"
        is InterruptedIOException -> "TIMEOUT"
        else -> "NETWORK_ERROR"
    }
}

fun JSONObject.optNullableString(key: String): String? =
    if (has(key) && !isNull(key)) optString(key) else null
