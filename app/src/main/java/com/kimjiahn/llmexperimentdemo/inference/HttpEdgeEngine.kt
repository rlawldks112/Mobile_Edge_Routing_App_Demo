package com.kimjiahn.llmexperimentdemo.inference

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class HttpEdgeEngine(
    private val serverUrl: String,
    private val apiKey: String,
    private val runId: String
) : InferenceEngine {

    override suspend fun generate(request: InferenceRequest): InferenceResult =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val baseUrl = CloudModelServerClient.normalizeServerUrl(serverUrl)
            if (baseUrl.isBlank()) {
                return@withContext failedResult(
                    request = request,
                    errorType = "VALIDATION_ERROR",
                    edgeClientLatencyMs = 0L,
                    httpStatusCode = null
                )
            }
            if (apiKey.isBlank()) {
                return@withContext failedResult(
                    request = request,
                    errorType = "AUTH_ERROR",
                    edgeClientLatencyMs = 0L,
                    httpStatusCode = null
                )
            }

            try {
                val requestJson = JSONObject()
                    .put("request_id", request.queryId)
                    .put("query", request.prompt)
                    .put("route_source", "benchmark")
                    .put(
                        "eval_context",
                        JSONObject()
                            .put("run_id", runId)
                            .put("dataset", request.dataset)
                            .put("sample_id", request.queryId)
                    )
                    .put(
                        "options",
                        JSONObject()
                            .put("max_tokens", request.maxTokens)
                            .put("temperature", request.temperature.toDouble())
                            .put("num_ctx", 4096)
                            .put("think", false)
                    )

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/infer")
                    .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("X-API-Key", apiKey)
                    .build()

                val response = CloudModelServerClient.httpClient.newCall(httpRequest).execute()
                val body = response.body?.string()
                val latencyMs = System.currentTimeMillis() - startMs

                if (!response.isSuccessful) {
                    return@withContext failedResult(
                        request = request,
                        errorType = CloudModelServerClient.mapError(
                            response.code,
                            CloudModelServerClient.extractServerErrorCode(body)
                        ),
                        edgeClientLatencyMs = latencyMs,
                        httpStatusCode = response.code
                    )
                }

                val json = runCatching { JSONObject(body ?: "{}") }.getOrElse {
                    return@withContext failedResult(
                        request = request,
                        errorType = "PARSE_ERROR",
                        edgeClientLatencyMs = latencyMs,
                        httpStatusCode = response.code
                    )
                }

                if (json.optNullableString("status") == "error") {
                    val serverCode = json.optJSONObject("error")?.optNullableString("code")
                    return@withContext failedResult(
                        request = request,
                        errorType = CloudModelServerClient.mapError(response.code, serverCode),
                        edgeClientLatencyMs = latencyMs,
                        httpStatusCode = response.code
                    )
                }
                if (json.has("status") && json.optNullableString("status") != "success") {
                    return@withContext failedResult(
                        request = request,
                        errorType = "UNKNOWN_ERROR",
                        edgeClientLatencyMs = latencyMs,
                        httpStatusCode = response.code
                    )
                }
                if (!json.has("answer") || json.isNull("answer")) {
                    return@withContext failedResult(
                        request = request,
                        errorType = "PARSE_ERROR",
                        edgeClientLatencyMs = latencyMs,
                        httpStatusCode = response.code
                    )
                }

                val model = json.optJSONObject("model")
                val usage = json.optJSONObject("usage")
                val timing = json.optJSONObject("timing")

                InferenceResult(
                    text = json.optNullableString("answer"),
                    confidence = null,
                    success = true,
                    errorType = null,
                    modelName = model?.optNullableString("id"),
                    localLatencyMs = null,
                    edgeClientLatencyMs = latencyMs,
                    serverLatencyMs = timing?.optNullableLong("inference_ms"),
                    inputTokens = usage?.optNullableInt("input_tokens"),
                    outputTokens = usage?.optNullableInt("output_tokens"),
                    fallbackUsed = false,
                    finalAnswerSource = "EDGE",
                    requestId = json.optNullableString("request_id") ?: request.queryId,
                    httpStatusCode = response.code,
                    serverTimingJson = timing?.toString()
                )
            } catch (e: Exception) {
                failedResult(
                    request = request,
                    errorType = CloudModelServerClient.exceptionToErrorType(e),
                    edgeClientLatencyMs = System.currentTimeMillis() - startMs,
                    httpStatusCode = null
                )
            }
        }

    private fun failedResult(
        request: InferenceRequest,
        errorType: String,
        edgeClientLatencyMs: Long?,
        httpStatusCode: Int?
    ): InferenceResult = InferenceResult(
        text = null,
        confidence = null,
        success = false,
        errorType = errorType,
        modelName = null,
        localLatencyMs = null,
        edgeClientLatencyMs = edgeClientLatencyMs,
        serverLatencyMs = null,
        inputTokens = null,
        outputTokens = null,
        fallbackUsed = false,
        finalAnswerSource = "EDGE",
        requestId = request.queryId,
        httpStatusCode = httpStatusCode,
        serverTimingJson = null
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private fun JSONObject.optNullableInt(key: String): Int? =
    if (has(key) && !isNull(key)) optInt(key) else null

private fun JSONObject.optNullableLong(key: String): Long? =
    if (has(key) && !isNull(key)) optLong(key) else null
