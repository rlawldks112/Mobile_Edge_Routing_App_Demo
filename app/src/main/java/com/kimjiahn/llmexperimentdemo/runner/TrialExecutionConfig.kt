package com.kimjiahn.llmexperimentdemo.runner

data class TrialExecutionConfig(
    val experimentId: String,
    val sessionId: String,
    val policy: ExecutionPolicy,
    val confidenceThreshold: Float,
    val maxTokens: Int,
    val temperature: Float,
    val appVersion: String,
    val serverUrl: String = "",
    val apiKey: String = ""
)
