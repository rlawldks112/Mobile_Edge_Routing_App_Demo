package com.kimjiahn.llmexperimentdemo.inference

interface InferenceEngine {
    suspend fun generate(request: InferenceRequest): InferenceResult
}
