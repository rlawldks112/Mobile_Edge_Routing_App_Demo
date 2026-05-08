package com.kimjiahn.llmexperimentdemo.inference

data class InferenceResult(
    val text: String?,
    val confidence: Float?,
    val success: Boolean,
    val errorType: String?,
    val modelName: String?,
    val localLatencyMs: Long?,
    val edgeClientLatencyMs: Long?,
    val serverLatencyMs: Long?,
    val inputTokens: Int?,
    val outputTokens: Int?,
    val fallbackUsed: Boolean?,
    val finalAnswerSource: String?,
    val requestId: String? = null,
    val httpStatusCode: Int? = null,
    val serverTimingJson: String? = null
)
