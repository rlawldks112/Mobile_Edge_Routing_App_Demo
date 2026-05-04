package com.kimjiahn.llmexperimentdemo.inference

data class InferenceRequest(
    val queryId: String,
    val dataset: String,
    val prompt: String,
    val maxTokens: Int,
    val temperature: Float
)
