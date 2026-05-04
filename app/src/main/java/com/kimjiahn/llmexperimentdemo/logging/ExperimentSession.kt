package com.kimjiahn.llmexperimentdemo.logging

data class ExperimentSession(
    val experimentId: String,
    val sessionId: String,
    val experimentName: String,
    val deviceLabel: String,
    val createdAtMs: Long
)
