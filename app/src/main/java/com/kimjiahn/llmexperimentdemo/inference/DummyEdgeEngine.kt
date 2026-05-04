package com.kimjiahn.llmexperimentdemo.inference

import android.util.Log
import kotlinx.coroutines.delay

object DummyEdgeEngine : InferenceEngine {
    override suspend fun generate(request: InferenceRequest): InferenceResult {
        Log.d("DEBUG_DUMMY_EDGE_START", "queryId=${request.queryId}")
        val startMs = System.currentTimeMillis()
        delay(800)
        val latencyMs = System.currentTimeMillis() - startMs

        val text = when (request.queryId) {
            "test_001" -> "2"
            "test_002" -> "A"
            else -> "DUMMY_EDGE_RESPONSE"
        }
        val confidence = when (request.queryId) {
            "test_001" -> 0.90f
            "test_002" -> 0.88f
            else -> 0.80f
        }
        val serverLatencyMs = maxOf(0L, latencyMs - 100)

        val result = InferenceResult(
            text = text,
            confidence = confidence,
            success = true,
            errorType = null,
            modelName = "dummy-edge",
            localLatencyMs = null,
            edgeClientLatencyMs = latencyMs,
            serverLatencyMs = serverLatencyMs,
            inputTokens = null,
            outputTokens = null,
            fallbackUsed = false,
            finalAnswerSource = "EDGE"
        )
        Log.d("DEBUG_DUMMY_EDGE_DONE", "queryId=${request.queryId} text=${result.text} confidence=${result.confidence} latencyMs=$latencyMs")
        return result
    }
}
