package com.kimjiahn.llmexperimentdemo.inference

import com.kimjiahn.llmexperimentdemo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class GeminiCloudLocalEngine(
    private val apiKey: String = BuildConfig.GEMINI_API_KEY
) : InferenceEngine {

    override suspend fun generate(request: InferenceRequest): InferenceResult =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()

            if (apiKey.isBlank()) {
                return@withContext failedResult(
                    request = request,
                    startMs = startMs,
                    errorType = "GEMINI_API_KEY_MISSING",
                    httpStatusCode = null
                )
            }

            try {
                val requestJson = JSONObject()
                    .put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", request.prompt))
                            )
                        )
                    )
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", request.temperature.toDouble())
                            .put("maxOutputTokens", request.maxTokens)
                    )

                val httpRequest = Request.Builder()
                    .url(GEMINI_ENDPOINT)
                    .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .build()

                httpClient.newCall(httpRequest).execute().use { response ->
                    val body = response.body?.string()

                    if (!response.isSuccessful) {
                        return@withContext failedResult(
                            request = request,
                            startMs = startMs,
                            errorType = buildHttpError(response.code, body),
                            httpStatusCode = response.code
                        )
                    }

                    if (body.isNullOrBlank()) {
                        return@withContext failedResult(
                            request = request,
                            startMs = startMs,
                            errorType = "EMPTY_RESPONSE_BODY",
                            httpStatusCode = response.code
                        )
                    }

                    val json = runCatching { JSONObject(body) }.getOrElse {
                        return@withContext failedResult(
                            request = request,
                            startMs = startMs,
                            errorType = "JSON_PARSE_FAILURE: ${it.message ?: "invalid JSON"}",
                            httpStatusCode = response.code
                        )
                    }

                    val text = json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optNullableString("text")
                        ?.trim()

                    val usageMetadata = json.optJSONObject("usageMetadata")

                    val inputTokens = usageMetadata
                        ?.optInt("promptTokenCount", -1)
                        ?.takeIf { it >= 0 }

                    val outputTokens = usageMetadata
                        ?.optInt("candidatesTokenCount", -1)
                        ?.takeIf { it >= 0 }

                    InferenceResult(
                        text = text,
                        confidence = 1.0f,
                        success = true,
                        errorType = null,
                        modelName = MODEL_NAME,
                        localLatencyMs = System.currentTimeMillis() - startMs,
                        edgeClientLatencyMs = null,
                        serverLatencyMs = null,
                        inputTokens = inputTokens,
                        outputTokens = outputTokens,
                        fallbackUsed = false,
                        finalAnswerSource = "CLOUD",
                        requestId = request.queryId,
                        httpStatusCode = response.code,
                        serverTimingJson = usageMetadata?.toString()
                    )


                }
            } catch (e: Exception) {
                failedResult(
                    request = request,
                    startMs = startMs,
                    errorType = exceptionToErrorType(e),
                    httpStatusCode = null
                )
            }
        }

    private fun failedResult(
        request: InferenceRequest,
        startMs: Long,
        errorType: String,
        httpStatusCode: Int?
    ): InferenceResult = InferenceResult(
        text = null,
        confidence = null,
        success = false,
        errorType = errorType,
        modelName = MODEL_NAME,
        localLatencyMs = System.currentTimeMillis() - startMs,
        edgeClientLatencyMs = null,
        serverLatencyMs = null,
        inputTokens = null,
        outputTokens = null,
        fallbackUsed = false,
        finalAnswerSource = "CLOUD",
        requestId = request.queryId,
        httpStatusCode = httpStatusCode,
        serverTimingJson = null
    )

    private fun buildHttpError(httpCode: Int, body: String?): String {
        val serverMessage = extractGeminiErrorMessage(body)
        return if (serverMessage.isNullOrBlank()) {
            "HTTP_$httpCode"
        } else {
            "HTTP_$httpCode: $serverMessage"
        }
    }

    private fun extractGeminiErrorMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return runCatching {
            JSONObject(body)
                .optJSONObject("error")
                ?.optNullableString("message")
        }.getOrNull()
    }

    private fun exceptionToErrorType(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "TIMEOUT"
        is InterruptedIOException -> "TIMEOUT"
        else -> "NETWORK_ERROR: ${error.message ?: error::class.java.simpleName}"
    }

    private companion object {
        private const val MODEL_NAME = "gemini-2.5-flash"
        private const val GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val httpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
