package com.kimjiahn.llmexperimentdemo.runner

import android.content.Context
import android.os.Build
import android.util.Log
import com.kimjiahn.llmexperimentdemo.data.AnswerExtractor
import com.kimjiahn.llmexperimentdemo.data.DatasetItem
import com.kimjiahn.llmexperimentdemo.data.PromptBuilder
import com.kimjiahn.llmexperimentdemo.inference.GeminiCloudLocalEngine
import com.kimjiahn.llmexperimentdemo.inference.HttpEdgeEngine
import com.kimjiahn.llmexperimentdemo.inference.InferenceRequest
import com.kimjiahn.llmexperimentdemo.inference.InferenceResult
import com.kimjiahn.llmexperimentdemo.logging.TrialRecord
import com.kimjiahn.llmexperimentdemo.logging.TrialRepository
import com.kimjiahn.llmexperimentdemo.monitor.BatteryMonitor

object TrialExecutor {

    suspend fun executeSingleTrial(
        context: Context,
        item: DatasetItem,
        queryOrder: Int,
        config: TrialExecutionConfig
    ): TrialRecord {
        Log.d("DEBUG_TRIAL_EXECUTOR_START", "queryId=${item.queryId} policy=${config.policy} order=$queryOrder")

        val startTimestampMs = System.currentTimeMillis()

        val prompt = PromptBuilder.build(item)
        Log.d("DEBUG_PROMPT_BUILT", "queryId=${item.queryId} promptLength=${prompt.length}")

        val beforeSnap = BatteryMonitor.readFullDeviceSnapshot(context)
        Log.d("DEBUG_SNAPSHOT_BEFORE", "battery=${beforeSnap.batteryPercent} network=${beforeSnap.networkType} rx=${beforeSnap.rxBytes}")

        val request = InferenceRequest(
            queryId = item.queryId,
            dataset = item.dataset,
            prompt = prompt,
            maxTokens = config.maxTokens,
            temperature = config.temperature
        )

        val edgeEngine = HttpEdgeEngine(
            serverUrl = config.serverUrl,
            apiKey = config.apiKey,
            runId = config.sessionId
        )
        val geminiCloudEngine = GeminiCloudLocalEngine()

        val queryFeatures =
            if (config.policy == ExecutionPolicy.BATTERY_RULE_ROUTER) {
                QueryFeatureExtractor.extract(prompt)
            } else {
                null
            }

        val routerDecision =
            if (config.policy == ExecutionPolicy.BATTERY_RULE_ROUTER && queryFeatures != null) {
                BatteryRuleRouter.decide(
                    batteryPercent = beforeSnap.batteryPercent,
                    dataset = item.dataset,
                    queryFeatures = queryFeatures
                )
            } else {
                null
            }

        Log.d("DEBUG_ROUTER_DECISION", "queryId=${item.queryId} decision=${routerDecision?.reason}")

        val inferenceResult = when (config.policy) {
            ExecutionPolicy.ALWAYS_CLOUD -> geminiCloudEngine.generate(request)

            ExecutionPolicy.ALWAYS_EDGE -> edgeEngine.generate(request)

            ExecutionPolicy.ALWAYS_HYBRID -> unsupportedHybridResult(request)

            ExecutionPolicy.BATTERY_RULE_ROUTER -> {
                when (routerDecision?.target) {
                    RouterTarget.CLOUD -> geminiCloudEngine.generate(request)
                    RouterTarget.EDGE -> edgeEngine.generate(request)
                    null -> edgeEngine.generate(request)
                }
            }
        }

        Log.d("DEBUG_INFERENCE_DONE", "queryId=${item.queryId} success=${inferenceResult.success} text=${inferenceResult.text}")

        val afterSnap = BatteryMonitor.readFullDeviceSnapshot(context)
        Log.d("DEBUG_SNAPSHOT_AFTER", "battery=${afterSnap.batteryPercent} network=${afterSnap.networkType} rx=${afterSnap.rxBytes}")

        val endTimestampMs = System.currentTimeMillis()

        val extraction = AnswerExtractor.evaluate(item, inferenceResult.text)
        Log.d("DEBUG_ANSWER_EXTRACTED", "queryId=${item.queryId} extracted=${extraction.extractedAnswer} correct=${extraction.isCorrect}")

        val batteryPercentDelta =
            if (beforeSnap.batteryPercent != null && afterSnap.batteryPercent != null)
                afterSnap.batteryPercent - beforeSnap.batteryPercent
            else null

        val batteryChargeDeltaUah =
            if (beforeSnap.batteryChargeCounterUah != null && afterSnap.batteryChargeCounterUah != null)
                afterSnap.batteryChargeCounterUah - beforeSnap.batteryChargeCounterUah
            else null

        val rxBytesDelta =
            if (beforeSnap.rxBytes != null && afterSnap.rxBytes != null)
                afterSnap.rxBytes - beforeSnap.rxBytes
            else null

        val txBytesDelta =
            if (beforeSnap.txBytes != null && afterSnap.txBytes != null)
                afterSnap.txBytes - beforeSnap.txBytes
            else null

        val networkOverheadMs =
            if (inferenceResult.edgeClientLatencyMs != null && inferenceResult.serverLatencyMs != null) {
                val overhead = inferenceResult.edgeClientLatencyMs - inferenceResult.serverLatencyMs
                if (overhead < 0) null else overhead
            } else null

        val selectedMode = when (config.policy) {
            ExecutionPolicy.ALWAYS_CLOUD -> "CLOUD"
            ExecutionPolicy.ALWAYS_EDGE -> "EDGE"
            ExecutionPolicy.ALWAYS_HYBRID -> "HYBRID"
            ExecutionPolicy.BATTERY_RULE_ROUTER -> routerDecision?.target?.name ?: "UNKNOWN"
        }

        val record = TrialRecord(
            experimentId = config.experimentId,
            sessionId = config.sessionId,
            trialId = "trial_$endTimestampMs",
            policy = config.policy.name,
            selectedMode = selectedMode,
            finalAnswerSource = inferenceResult.finalAnswerSource,
            edgeRequestId = inferenceResult.requestId,
            serverModel = inferenceResult.modelName,
            inputTokens = inferenceResult.inputTokens,
            outputTokens = inferenceResult.outputTokens,
            httpStatusCode = inferenceResult.httpStatusCode,
            serverTimingJson = routerDecision?.reason ?: inferenceResult.serverTimingJson,
            routerMode = routerDecision?.mode?.name,
            routerSelectedBackend = routerDecision?.target?.name,
            routerQuestionLen = routerDecision?.questionLen,
            routerRuleReason = routerDecision?.reason,
            queryOrder = queryOrder,
            queryId = item.queryId,
            dataset = item.dataset,
            taskType = item.taskType,
            prompt = prompt,
            goldAnswer = item.goldAnswer,
            responseText = inferenceResult.text,
            extractedAnswer = extraction.extractedAnswer,
            isCorrect = extraction.isCorrect,
            confidence = routerDecision?.questionLen?.toFloat() ?: inferenceResult.confidence,
            confidenceThreshold = routerDecision?.appliedThreshold?.toFloat() ?: config.confidenceThreshold,    
            fallbackUsed = inferenceResult.fallbackUsed,
            success = inferenceResult.success,
            errorType = inferenceResult.errorType,
            startTimestampMs = startTimestampMs,
            endTimestampMs = endTimestampMs,
            clientLatencyMs = endTimestampMs - startTimestampMs,
            localLatencyMs = inferenceResult.localLatencyMs,
            edgeClientLatencyMs = inferenceResult.edgeClientLatencyMs,
            serverLatencyMs = inferenceResult.serverLatencyMs,
            networkOverheadMs = networkOverheadMs,
            batteryPercentBefore = beforeSnap.batteryPercent,
            batteryPercentAfter = afterSnap.batteryPercent,
            batteryPercentDelta = batteryPercentDelta,
            batteryVoltageBeforeMv = beforeSnap.batteryVoltageMv,
            batteryVoltageAfterMv = afterSnap.batteryVoltageMv,
            batteryCurrentBeforeUa = beforeSnap.batteryCurrentUa,
            batteryCurrentAfterUa = afterSnap.batteryCurrentUa,
            batteryChargeBeforeUah = beforeSnap.batteryChargeCounterUah,
            batteryChargeAfterUah = afterSnap.batteryChargeCounterUah,
            batteryChargeDeltaUah = batteryChargeDeltaUah,
            batteryTemperatureBeforeC = beforeSnap.batteryTemperatureC,
            batteryTemperatureAfterC = afterSnap.batteryTemperatureC,
            estimatedEnergyMwh = null,
            networkTypeBefore = beforeSnap.networkType,
            networkTypeAfter = afterSnap.networkType,
            rxBytesBefore = beforeSnap.rxBytes,
            rxBytesAfter = afterSnap.rxBytes,
            rxBytesDelta = rxBytesDelta,
            txBytesBefore = beforeSnap.txBytes,
            txBytesAfter = afterSnap.txBytes,
            txBytesDelta = txBytesDelta,
            deviceModel = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            appVersion = config.appVersion
        )

        TrialRepository.addTrial(record)
        Log.d("DEBUG_TRIAL_EXECUTOR_DONE", "trialId=${record.trialId} queryId=${record.queryId} correct=${extraction.isCorrect} latencyMs=${record.clientLatencyMs}")

        return record
    }

    private fun unsupportedHybridResult(request: InferenceRequest): InferenceResult =
        InferenceResult(
            text = null,
            confidence = null,
            success = false,
            errorType = "UNSUPPORTED_POLICY: ALWAYS_HYBRID is disabled for the current Cloud vs Edge experiment scope.",
            modelName = null,
            localLatencyMs = 0L,
            edgeClientLatencyMs = null,
            serverLatencyMs = null,
            inputTokens = null,
            outputTokens = null,
            fallbackUsed = false,
            finalAnswerSource = "UNSUPPORTED",
            requestId = request.queryId,
            httpStatusCode = null,
            serverTimingJson = null
        )
}
