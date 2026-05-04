package com.kimjiahn.llmexperimentdemo.inference

import android.util.Log
import kotlinx.coroutines.delay

object DummyLocalEngine : InferenceEngine {
    override suspend fun generate(request: InferenceRequest): InferenceResult {
        Log.d("DEBUG_DUMMY_LOCAL_START", "queryId=${request.queryId}")
        val startMs = System.currentTimeMillis()
        delay(500)
        val latencyMs = System.currentTimeMillis() - startMs

        val text = when {
            request.dataset == "gsm8k" || request.queryId == "test_001" -> "2"
            request.dataset == "mmlu" || request.queryId == "test_002" -> "A"
            else -> "DUMMY_LOCAL_RESPONSE"
        }
        val confidence = when (request.queryId) {
            "test_001" -> 0.72f
            "test_002" -> 0.45f
            else -> 0.50f
        }

        val result = InferenceResult(
            text = text,
            confidence = confidence,
            success = true,
            errorType = null,
            modelName = "dummy-local",
            localLatencyMs = latencyMs,
            edgeClientLatencyMs = null,
            serverLatencyMs = null,
            inputTokens = null,
            outputTokens = null,
            fallbackUsed = false,
            finalAnswerSource = "LOCAL"
        )
        Log.d("DEBUG_DUMMY_LOCAL_DONE", "queryId=${request.queryId} text=${result.text} confidence=${result.confidence} latencyMs=$latencyMs")
        return result
    }
}
