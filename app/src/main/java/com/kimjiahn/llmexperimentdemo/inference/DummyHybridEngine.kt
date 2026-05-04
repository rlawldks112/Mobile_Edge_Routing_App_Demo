package com.kimjiahn.llmexperimentdemo.inference

import android.util.Log

class DummyHybridEngine(
    private val localEngine: InferenceEngine,
    private val edgeEngine: InferenceEngine,
    private val confidenceThreshold: Float
) : InferenceEngine {
    override suspend fun generate(request: InferenceRequest): InferenceResult {
        Log.d("DEBUG_DUMMY_HYBRID_START", "queryId=${request.queryId} threshold=$confidenceThreshold")

        val localResult = localEngine.generate(request)
        val conf = localResult.confidence
        val needsFallback = conf == null || conf < confidenceThreshold

        return if (!needsFallback) {
            Log.d("DEBUG_DUMMY_HYBRID_FALLBACK_FALSE", "queryId=${request.queryId} confidence=$conf")
            Log.d("DEBUG_DUMMY_HYBRID_DONE", "queryId=${request.queryId} source=LOCAL")
            localResult.copy(fallbackUsed = false, finalAnswerSource = "LOCAL")
        } else {
            Log.d("DEBUG_DUMMY_HYBRID_FALLBACK_TRUE", "queryId=${request.queryId} confidence=$conf threshold=$confidenceThreshold")
            val edgeResult = edgeEngine.generate(request)
            Log.d("DEBUG_DUMMY_HYBRID_DONE", "queryId=${request.queryId} source=EDGE")
            edgeResult.copy(
                fallbackUsed = true,
                finalAnswerSource = "EDGE",
                localLatencyMs = localResult.localLatencyMs
            )
        }
    }
}
