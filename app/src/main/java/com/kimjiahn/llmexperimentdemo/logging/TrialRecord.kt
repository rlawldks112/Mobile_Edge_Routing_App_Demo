package com.kimjiahn.llmexperimentdemo.logging

data class TrialRecord(
    val experimentId: String,
    val sessionId: String,
    val trialId: String,
    val policy: String,
    val selectedMode: String,
    val finalAnswerSource: String?,
    val edgeRequestId: String? = null,
    val serverModel: String? = null,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val httpStatusCode: Int? = null,
    val serverTimingJson: String? = null,

    val routerMode: String? = null,
    val routerSelectedBackend: String? = null,
    val routerQuestionLen: Int? = null,
    val routerRuleReason: String? = null,

    val queryOrder: Int,
    val queryId: String,
    val dataset: String,
    val taskType: String,
    val prompt: String,
    val goldAnswer: String,
    val responseText: String?,
    val extractedAnswer: String?,
    val isCorrect: Boolean?,

    val confidence: Float?,
    val confidenceThreshold: Float?,
    val fallbackUsed: Boolean?,

    val success: Boolean,
    val errorType: String?,

    val startTimestampMs: Long,
    val endTimestampMs: Long,
    val clientLatencyMs: Long,
    val localLatencyMs: Long?,
    val edgeClientLatencyMs: Long?,
    val serverLatencyMs: Long?,
    val networkOverheadMs: Long?,

    val batteryPercentBefore: Float?,
    val batteryPercentAfter: Float?,
    val batteryPercentDelta: Float?,

    val batteryVoltageBeforeMv: Int?,
    val batteryVoltageAfterMv: Int?,

    val batteryCurrentBeforeUa: Int?,
    val batteryCurrentAfterUa: Int?,

    val batteryChargeBeforeUah: Int?,
    val batteryChargeAfterUah: Int?,
    val batteryChargeDeltaUah: Int?,

    val batteryTemperatureBeforeC: Float?,
    val batteryTemperatureAfterC: Float?,

    val estimatedEnergyMwh: Double?,

    val networkTypeBefore: String,
    val networkTypeAfter: String,
    val rxBytesBefore: Long?,
    val rxBytesAfter: Long?,
    val rxBytesDelta: Long?,
    val txBytesBefore: Long?,
    val txBytesAfter: Long?,
    val txBytesDelta: Long?,

    val deviceModel: String,
    val androidVersion: String,
    val appVersion: String
)
