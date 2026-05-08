package com.kimjiahn.llmexperimentdemo.runner

import android.content.Context
import android.util.Log
import com.kimjiahn.llmexperimentdemo.data.DatasetItem
import com.kimjiahn.llmexperimentdemo.logging.TrialRepository
import kotlinx.coroutines.delay

class BatchRunner(
    private val context: Context,
    private val items: List<DatasetItem>,
    private val config: BatchRunConfig,
    private val onProgress: (BatchRunState) -> Unit
) {
    @Volatile private var isPaused = false
    @Volatile private var isStopped = false

    fun pause() {
        Log.d("DEBUG_BATCH_PAUSE", "Batch paused policy=${config.policy}")
        isPaused = true
    }

    fun resume() {
        Log.d("DEBUG_BATCH_RESUME", "Batch resumed policy=${config.policy}")
        isPaused = false
    }

    fun stop() {
        Log.d("DEBUG_BATCH_STOP", "Batch stopped policy=${config.policy}")
        isStopped = true
        isPaused = false
    }

    suspend fun start() {
        if (items.isEmpty()) {
            Log.d("DEBUG_BATCH_START", "No dataset items available")
            onProgress(makeState(
                isRunning = false, isPaused = false, isStopped = false,
                index = 0, totalQueries = 0, currentQueryId = null,
                progressPercent = 0, lastLatencyMs = null, lastBatteryDelta = null,
                lastConfidence = null, lastFallbackUsed = null, lastCorrectness = null,
                successCount = 0, failureCount = 0, statusMessage = "No dataset items"
            ))
            return
        }

        val effectiveNum = when {
            config.numQueries <= 0 -> items.size
            else -> minOf(config.numQueries, items.size)
        }
        val targetItems = items.take(effectiveNum)

        Log.d("DEBUG_BATCH_START", "policy=${config.policy} effectiveNum=$effectiveNum")

        val trialConfig = TrialExecutionConfig(
            experimentId = config.experimentId,
            sessionId = config.sessionId,
            policy = config.policy,
            confidenceThreshold = config.confidenceThreshold,
            maxTokens = config.maxTokens,
            temperature = config.temperature,
            appVersion = config.appVersion,
            serverUrl = config.serverUrl,
            apiKey = config.apiKey
        )

        var successCount = 0
        var failureCount = 0
        var lastLatencyMs: Long? = null
        var lastBatteryDelta: Float? = null
        var lastConfidence: Float? = null
        var lastFallbackUsed: Boolean? = null
        var lastCorrectness: Boolean? = null

        for ((index, item) in targetItems.withIndex()) {
            if (isStopped) break

            // Enter pause: emit once, then poll
            if (isPaused) {
                onProgress(makeState(
                    isRunning = true, isPaused = true, isStopped = false,
                    index = index, totalQueries = effectiveNum, currentQueryId = item.queryId,
                    progressPercent = if (effectiveNum > 0) (index * 100) / effectiveNum else 0,
                    lastLatencyMs = lastLatencyMs, lastBatteryDelta = lastBatteryDelta,
                    lastConfidence = lastConfidence, lastFallbackUsed = lastFallbackUsed,
                    lastCorrectness = lastCorrectness, successCount = successCount,
                    failureCount = failureCount, statusMessage = "PAUSED"
                ))
                while (isPaused && !isStopped) {
                    delay(100)
                }
            }
            if (isStopped) break

            Log.d("DEBUG_BATCH_PROGRESS", "index=$index total=$effectiveNum queryId=${item.queryId}")

            onProgress(makeState(
                isRunning = true, isPaused = false, isStopped = false,
                index = index, totalQueries = effectiveNum, currentQueryId = item.queryId,
                progressPercent = if (effectiveNum > 0) (index * 100) / effectiveNum else 0,
                lastLatencyMs = lastLatencyMs, lastBatteryDelta = lastBatteryDelta,
                lastConfidence = lastConfidence, lastFallbackUsed = lastFallbackUsed,
                lastCorrectness = lastCorrectness, successCount = successCount,
                failureCount = failureCount, statusMessage = "RUNNING"
            ))

            val record = runCatching {
                TrialExecutor.executeSingleTrial(
                    context = context,
                    item = item,
                    queryOrder = index + 1,
                    config = trialConfig
                )
            }.getOrNull()

            if (record != null && record.success) successCount++ else failureCount++

            lastLatencyMs = record?.clientLatencyMs
            lastBatteryDelta = record?.batteryPercentDelta
            lastConfidence = record?.confidence
            lastFallbackUsed = record?.fallbackUsed
            lastCorrectness = record?.isCorrect

            val progressPercent = ((index + 1) * 100) / effectiveNum
            onProgress(makeState(
                isRunning = true, isPaused = false, isStopped = false,
                index = index + 1, totalQueries = effectiveNum, currentQueryId = item.queryId,
                progressPercent = progressPercent,
                lastLatencyMs = lastLatencyMs, lastBatteryDelta = lastBatteryDelta,
                lastConfidence = lastConfidence, lastFallbackUsed = lastFallbackUsed,
                lastCorrectness = lastCorrectness, successCount = successCount,
                failureCount = failureCount, statusMessage = "RUNNING"
            ))
        }

        val completedCount = successCount + failureCount
        val finalStatus = if (isStopped) "STOPPED" else "DONE"
        val finalProgress = when {
            isStopped && effectiveNum > 0 -> (completedCount * 100) / effectiveNum
            !isStopped -> 100
            else -> 0
        }

        if (!isStopped) {
            Log.d("DEBUG_BATCH_DONE", "successCount=$successCount failureCount=$failureCount total=${TrialRepository.count()}")
        }

        onProgress(makeState(
            isRunning = false, isPaused = false, isStopped = isStopped,
            index = completedCount, totalQueries = effectiveNum, currentQueryId = null,
            progressPercent = finalProgress,
            lastLatencyMs = lastLatencyMs, lastBatteryDelta = lastBatteryDelta,
            lastConfidence = lastConfidence, lastFallbackUsed = lastFallbackUsed,
            lastCorrectness = lastCorrectness, successCount = successCount,
            failureCount = failureCount, statusMessage = finalStatus
        ))
    }

    private fun makeState(
        isRunning: Boolean, isPaused: Boolean, isStopped: Boolean,
        index: Int, totalQueries: Int, currentQueryId: String?,
        progressPercent: Int, lastLatencyMs: Long?, lastBatteryDelta: Float?,
        lastConfidence: Float?, lastFallbackUsed: Boolean?, lastCorrectness: Boolean?,
        successCount: Int, failureCount: Int, statusMessage: String
    ) = BatchRunState(
        isRunning = isRunning,
        isPaused = isPaused,
        isStopped = isStopped,
        currentPolicy = config.policy.name,
        currentDataset = config.datasetName,
        currentQueryIndex = index,
        totalQueries = totalQueries,
        currentQueryId = currentQueryId,
        progressPercent = progressPercent,
        lastLatencyMs = lastLatencyMs,
        lastBatteryDelta = lastBatteryDelta,
        lastConfidence = lastConfidence,
        lastFallbackUsed = lastFallbackUsed,
        lastCorrectness = lastCorrectness,
        successCount = successCount,
        failureCount = failureCount,
        trialCount = TrialRepository.count(),
        statusMessage = statusMessage
    )
}
