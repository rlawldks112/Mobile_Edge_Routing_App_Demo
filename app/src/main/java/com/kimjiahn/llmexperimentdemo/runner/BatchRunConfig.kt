package com.kimjiahn.llmexperimentdemo.runner

data class BatchRunConfig(
    val experimentId: String,
    val sessionId: String,
    val datasetName: String,
    val policy: ExecutionPolicy,
    val confidenceThreshold: Float,
    val maxTokens: Int,
    val temperature: Float,
    val numQueries: Int,
    val appVersion: String,
    val serverUrl: String = "",
    val apiKey: String = ""
)
