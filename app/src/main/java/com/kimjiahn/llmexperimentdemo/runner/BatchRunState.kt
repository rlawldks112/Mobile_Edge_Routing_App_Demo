package com.kimjiahn.llmexperimentdemo.runner

data class BatchRunState(
    val isRunning: Boolean,
    val isPaused: Boolean,
    val isStopped: Boolean,
    val currentPolicy: String,
    val currentDataset: String,
    val currentQueryIndex: Int,
    val totalQueries: Int,
    val currentQueryId: String?,
    val progressPercent: Int,
    val lastLatencyMs: Long?,
    val lastBatteryDelta: Float?,
    val lastConfidence: Float?,
    val lastFallbackUsed: Boolean?,
    val lastCorrectness: Boolean?,
    val successCount: Int,
    val failureCount: Int,
    val trialCount: Int,
    val statusMessage: String
)
