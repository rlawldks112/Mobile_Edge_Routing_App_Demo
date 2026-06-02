package com.kimjiahn.llmexperimentdemo.ui

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.data.AnswerExtractor
import com.kimjiahn.llmexperimentdemo.data.DatasetItem
import com.kimjiahn.llmexperimentdemo.data.PromptBuilder
import com.kimjiahn.llmexperimentdemo.inference.GeminiCloudLocalEngine
import com.kimjiahn.llmexperimentdemo.inference.HttpEdgeEngine
import com.kimjiahn.llmexperimentdemo.inference.InferenceRequest
import com.kimjiahn.llmexperimentdemo.inference.InferenceResult
import com.kimjiahn.llmexperimentdemo.logging.CsvExporter
import com.kimjiahn.llmexperimentdemo.logging.TrialRecord
import com.kimjiahn.llmexperimentdemo.logging.TrialRepository
import com.kimjiahn.llmexperimentdemo.monitor.BatteryMonitor
import com.kimjiahn.llmexperimentdemo.monitor.DeviceStateSnapshot
import com.kimjiahn.llmexperimentdemo.monitor.NetworkMonitor
import com.kimjiahn.llmexperimentdemo.monitor.NetworkSnapshot
import com.kimjiahn.llmexperimentdemo.monitor.TrafficMonitor
import com.kimjiahn.llmexperimentdemo.runner.BatchRunConfig
import com.kimjiahn.llmexperimentdemo.runner.BatchRunState
import com.kimjiahn.llmexperimentdemo.BuildConfig
import com.kimjiahn.llmexperimentdemo.runner.BatchRunner
import com.kimjiahn.llmexperimentdemo.runner.ExecutionPolicy
import com.kimjiahn.llmexperimentdemo.runner.TrialExecutionConfig
import com.kimjiahn.llmexperimentdemo.runner.TrialExecutor
import kotlinx.coroutines.launch

@Composable
fun BatchRunScreen(
    context: Context,
    selectedPolicy: String,
    selectedDatasetName: String,
    loadedRows: Int,
    firstQueryId: String,
    firstItem: DatasetItem?,
    items: List<DatasetItem>,
    serverUrl: String,
    apiKey: String,
    onBackToSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        Log.d("DEBUG_BATCH_SCREEN_READY", "BatchRunScreen ready policy=$selectedPolicy")
    }

    val scope = rememberCoroutineScope()

    // Step 4
    var isRunning by remember { mutableStateOf(false) }
    var dummyResult by remember { mutableStateOf<InferenceResult?>(null) }
    var dummyErrorMessage by remember { mutableStateOf<String?>(null) }
    // Step 5
    var batterySnapshot by remember { mutableStateOf<DeviceStateSnapshot?>(null) }
    var batteryError by remember { mutableStateOf<String?>(null) }
    // Step 6
    var networkSnapshot by remember { mutableStateOf<NetworkSnapshot?>(null) }
    var trafficRxBytes by remember { mutableStateOf<Long?>(null) }
    var trafficTxBytes by remember { mutableStateOf<Long?>(null) }
    var networkError by remember { mutableStateOf<String?>(null) }
    var fullDeviceSnapshot by remember { mutableStateOf<DeviceStateSnapshot?>(null) }
    var fullDeviceError by remember { mutableStateOf<String?>(null) }
    // Step 7
    var trialCount by remember { mutableStateOf(TrialRepository.count()) }
    var recentTrial by remember { mutableStateOf<TrialRecord?>(null) }
    // Step 8
    var csvExportStatus by remember { mutableStateOf("not exported yet") }
    var lastExportedFile by remember { mutableStateOf<String?>(null) }
    var exportedRows by remember { mutableStateOf<Int?>(null) }
    // Step 9
    var fullTrialRecord by remember { mutableStateOf<TrialRecord?>(null) }
    var isFullTrialRunning by remember { mutableStateOf(false) }
    // Step 10
    var batchRunner by remember { mutableStateOf<BatchRunner?>(null) }
    var batchRunState by remember { mutableStateOf<BatchRunState?>(null) }
    var partialCsvPath by remember { mutableStateOf<String?>(null) }
    var partialCsvRows by remember { mutableStateOf<Int?>(null) }
    // Hybrid debug
    var hybridDebugMode by remember { mutableStateOf("real") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("LLM Experiment Demo Ready", fontSize = 20.sp)
        Text("Current Screen: BatchRun")
        Text("Dataset: $selectedDatasetName")
        Text("Dataset rows loaded: $loadedRows")
        Text("Router enabled: false")
        Text("Available policies: ALWAYS_CLOUD, ALWAYS_EDGE, ALWAYS_HYBRID")
        Text("Server URL: ${serverUrl.ifBlank { "N/A" }}")
        Text("API key set: ${apiKey.isNotBlank()}")

        // Step 4: Single Dataset Query
        Spacer(Modifier.height(8.dp))
        Text("--- Step 4: Single Dataset Query ---", fontSize = 16.sp)
        Text("Step 4: Cloud/edge inference ready")
        Text("Selected policy: $selectedPolicy")
        Text("Query id: ${firstItem?.queryId ?: "N/A"}")
        Text("Question: ${firstItem?.question ?: "N/A"}")
        Text("Gold answer: ${firstItem?.goldAnswer ?: "N/A"}")

        Button(
            onClick = {
                Log.d("DEBUG_DUMMY_SINGLE_QUERY_CLICK", "policy=$selectedPolicy queryId=${firstItem?.queryId}")
                if (isRunning) return@Button
                if (firstItem == null) {
                    dummyErrorMessage = "Inference error: no dataset item"
                    return@Button
                }
                isRunning = true
                dummyResult = null
                dummyErrorMessage = null
                scope.launch {
                    val startMs = System.currentTimeMillis()
                    val beforeSnap = BatteryMonitor.readFullDeviceSnapshot(context)

                    val prompt = PromptBuilder.build(firstItem)
                    val request = InferenceRequest(
                        queryId = firstItem.queryId,
                        dataset = firstItem.dataset,
                        prompt = prompt,
                        maxTokens = 256,
                        temperature = 0.0f
                    )
                    val edgeEngine = HttpEdgeEngine(
                        serverUrl = serverUrl,
                        apiKey = apiKey,
                        runId = "demo_session"
                    )
                    val result = when (selectedPolicy) {
                        "ALWAYS_CLOUD" -> GeminiCloudLocalEngine().generate(request)
                        "ALWAYS_EDGE" -> edgeEngine.generate(request)
                        else -> InferenceResult(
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
                    val extraction = AnswerExtractor.evaluate(firstItem, result.text)
                    val endMs = System.currentTimeMillis()
                    val afterSnap = BatteryMonitor.readFullDeviceSnapshot(context)

                    Log.d(
                        "DEBUG_DUMMY_RESULT",
                        "queryId=${firstItem.queryId} text=${result.text} " +
                        "confidence=${result.confidence} source=${result.finalAnswerSource} " +
                        "fallback=${result.fallbackUsed}"
                    )
                    dummyResult = result

                    val selectedMode = when (selectedPolicy) {
                        "ALWAYS_CLOUD" -> "CLOUD"
                        "ALWAYS_EDGE" -> "EDGE"
                        else -> "HYBRID"
                    }
                    val networkOverheadMs =
                        if (result.edgeClientLatencyMs != null && result.serverLatencyMs != null)
                            result.edgeClientLatencyMs - result.serverLatencyMs
                        else null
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

                    val record = TrialRecord(
                        experimentId = "demo_experiment",
                        sessionId = "demo_session",
                        trialId = "trial_$endMs",
                        policy = selectedPolicy,
                        selectedMode = selectedMode,
                        finalAnswerSource = result.finalAnswerSource,
                        edgeRequestId = result.requestId,
                        serverModel = result.modelName,
                        inputTokens = result.inputTokens,
                        outputTokens = result.outputTokens,
                        httpStatusCode = result.httpStatusCode,
                        serverTimingJson = result.serverTimingJson,
                        queryOrder = TrialRepository.count() + 1,
                        queryId = firstItem.queryId,
                        dataset = firstItem.dataset,
                        taskType = firstItem.taskType,
                        prompt = prompt,
                        goldAnswer = firstItem.goldAnswer,
                        responseText = result.text,
                        extractedAnswer = extraction.extractedAnswer,
                        isCorrect = extraction.isCorrect,
                        confidence = result.confidence,
                        confidenceThreshold = 0.6f,
                        fallbackUsed = result.fallbackUsed,
                        success = result.success,
                        errorType = result.errorType,
                        startTimestampMs = startMs,
                        endTimestampMs = endMs,
                        clientLatencyMs = endMs - startMs,
                        localLatencyMs = result.localLatencyMs,
                        edgeClientLatencyMs = result.edgeClientLatencyMs,
                        serverLatencyMs = result.serverLatencyMs,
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
                        appVersion = "demo"
                    )

                    Log.d("DEBUG_TRIAL_CREATED", "trialId=${record.trialId} queryId=${record.queryId} policy=${record.policy}")
                    TrialRepository.addTrial(record)
                    trialCount = TrialRepository.count()
                    recentTrial = record
                    isRunning = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isRunning) "Running..." else "Run Single Dataset Query")
        }

        dummyErrorMessage?.let { msg -> Text(msg) }

        dummyResult?.let { result ->
            Spacer(Modifier.height(4.dp))
            val extraction = firstItem?.let { AnswerExtractor.evaluate(it, result.text) }
            Text("--- Inference Result ---", fontSize = 16.sp)
            Text("Response text: ${result.text ?: "N/A"}")
            Text("Request id: ${result.requestId ?: "N/A"}")
            Text("Server model: ${result.modelName ?: "N/A"}")
            Text("Input tokens: ${result.inputTokens ?: "N/A"}")
            Text("Output tokens: ${result.outputTokens ?: "N/A"}")
            Text("HTTP status code: ${result.httpStatusCode ?: "N/A"}")
            Text("Extracted answer: ${extraction?.extractedAnswer ?: "N/A"}")
            Text("Correct: ${extraction?.isCorrect?.toString() ?: "N/A"}")
            Text("Confidence: ${result.confidence ?: "N/A"}")
            Text("Fallback used: ${result.fallbackUsed ?: "N/A"}")
            Text("Final answer source: ${result.finalAnswerSource ?: "N/A"}")
            Text("Cloud latency ms: ${result.localLatencyMs ?: "N/A"}")
            Text("Edge client latency ms: ${result.edgeClientLatencyMs ?: "N/A"}")
            Text("Server latency ms: ${result.serverLatencyMs ?: "N/A"}")
            Text("Success: ${result.success}")
            Text("Error type: ${result.errorType ?: "N/A"}")
        }

        // ── Step 5: Battery Monitor ─────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Step 5: Battery Monitor ---", fontSize = 16.sp)
        Text("Step 5: Battery monitor ready")

        Button(
            onClick = {
                Log.d("DEBUG_BATTERY_SNAPSHOT", "Read Battery Snapshot button clicked")
                batteryError = null
                try {
                    batterySnapshot = BatteryMonitor.readBatterySnapshot(context)
                } catch (e: Exception) {
                    Log.e("DEBUG_BATTERY_ERROR", "Unexpected error reading battery: ${e.message}", e)
                    batteryError = "Battery read error: ${e.message}"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Read Battery Snapshot")
        }

        batteryError?.let { err -> Text(err) }

        batterySnapshot?.let { snap ->
            Spacer(Modifier.height(4.dp))
            Text("--- Battery Snapshot Result ---", fontSize = 16.sp)
            Text("battery_percent: ${snap.batteryPercent?.let { "%.1f%%".format(it) } ?: "N/A"}")
            Text("battery_temperature_c: ${snap.batteryTemperatureC ?: "N/A"}")
            Text("battery_current_ua: ${snap.batteryCurrentUa ?: "N/A"}")
            Text("battery_voltage_mv: ${snap.batteryVoltageMv ?: "N/A"}")
            Text("battery_charge_counter_uah: ${snap.batteryChargeCounterUah ?: "N/A"}")
            Text("is_charging: ${snap.isCharging ?: "N/A"}")
            Text("thermal_status: ${snap.thermalStatus ?: "N/A"}")
            Text("battery_timestamp_ms: ${snap.timestampMs}")
        }

        // ── Step 6: Network Monitor ─────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Step 6: Network Monitor ---", fontSize = 16.sp)
        Text("Step 6: Network monitor ready")

        Button(
            onClick = {
                networkError = null
                try {
                    networkSnapshot = NetworkMonitor.readNetworkSnapshot(context)
                    val (rx, tx) = TrafficMonitor.readTrafficSnapshot()
                    trafficRxBytes = rx
                    trafficTxBytes = tx
                } catch (e: Exception) {
                    Log.e("DEBUG_NETWORK_ERROR", "Unexpected error reading network: ${e.message}", e)
                    networkError = "Network read error: ${e.message}"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Read Network Snapshot")
        }

        networkError?.let { err -> Text(err) }

        networkSnapshot?.let { net ->
            Spacer(Modifier.height(4.dp))
            Text("--- Network Snapshot Result ---", fontSize = 16.sp)
            Text("network_type: ${net.networkType}")
            Text("is_metered: ${net.isMetered ?: "N/A"}")
            Text("link_down_kbps: ${net.linkDownKbps ?: "N/A"}")
            Text("link_up_kbps: ${net.linkUpKbps ?: "N/A"}")
            Text("rx_bytes: ${trafficRxBytes ?: "N/A"}")
            Text("tx_bytes: ${trafficTxBytes ?: "N/A"}")
        }

        Button(
            onClick = {
                fullDeviceError = null
                try {
                    fullDeviceSnapshot = BatteryMonitor.readFullDeviceSnapshot(context)
                } catch (e: Exception) {
                    Log.e("DEBUG_DEVICE_SNAPSHOT", "Unexpected error reading full snapshot: ${e.message}", e)
                    fullDeviceError = "Full snapshot error: ${e.message}"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Read Full Device Snapshot")
        }

        fullDeviceError?.let { err -> Text(err) }

        fullDeviceSnapshot?.let { snap ->
            Spacer(Modifier.height(4.dp))
            Text("--- Full Device Snapshot Result ---", fontSize = 16.sp)
            Text("full_snapshot_battery_percent: ${snap.batteryPercent?.let { "%.1f%%".format(it) } ?: "N/A"}")
            Text("full_snapshot_network_type: ${snap.networkType}")
            Text("full_snapshot_rx_bytes: ${snap.rxBytes ?: "N/A"}")
            Text("full_snapshot_tx_bytes: ${snap.txBytes ?: "N/A"}")
        }

        // ── Step 7: Trial Repository ────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Step 7: Trial Repository ---", fontSize = 16.sp)
        Text("Step 7: Trial repository ready")
        Text("Trial count: $trialCount")
        Text("Recent trial id: ${recentTrial?.trialId ?: "N/A"}")
        Text("Recent trial policy: ${recentTrial?.policy ?: "N/A"}")
        Text("Recent trial query id: ${recentTrial?.queryId ?: "N/A"}")
        Text("Recent trial latency ms: ${recentTrial?.clientLatencyMs ?: "N/A"}")
        Text("Recent trial confidence: ${recentTrial?.confidence ?: "N/A"}")
        Text("Recent trial fallback used: ${recentTrial?.fallbackUsed ?: "N/A"}")
        Text("Recent trial success: ${recentTrial?.success ?: "N/A"}")

        Button(
            onClick = {
                TrialRepository.clear()
                trialCount = TrialRepository.count()
                recentTrial = null
                batchRunState = null
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Clear Trial Logs")
        }

        // ── Step 8: CSV Export ──────────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Step 8: CSV Export ---", fontSize = 16.sp)
        Text("Step 8: CSV exporter ready")
        Text("CSV trial count: $trialCount")
        Text("Last exported file: ${lastExportedFile ?: "N/A"}")
        Text("Exported rows: ${exportedRows ?: "N/A"}")
        Text("CSV export status: $csvExportStatus")

        Button(
            onClick = {
                val records = TrialRepository.getAllTrials()
                val result = CsvExporter.exportToCsv(context, records)
                if (result.success) {
                    lastExportedFile = result.filePath
                    exportedRows = result.rowCount
                    csvExportStatus = "success"
                } else {
                    csvExportStatus = "error: ${result.errorMessage}"
                    exportedRows = null
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Export CSV")
        }

        // ── Step 9: TrialExecutor ───────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Step 9: TrialExecutor ---", fontSize = 16.sp)
        Text("Step 9: TrialExecutor ready")
        Text("Last full trial id: ${fullTrialRecord?.trialId ?: "N/A"}")
        Text("Full trial policy: ${fullTrialRecord?.policy ?: "N/A"}")
        Text("Full trial query id: ${fullTrialRecord?.queryId ?: "N/A"}")
        Text("Full trial response text: ${fullTrialRecord?.responseText ?: "N/A"}")
        Text("Full trial extracted answer: ${fullTrialRecord?.extractedAnswer ?: "N/A"}")
        Text("Full trial gold answer: ${fullTrialRecord?.goldAnswer ?: "N/A"}")
        Text("Full trial correctness: ${fullTrialRecord?.isCorrect?.toString() ?: "N/A"}")
        Text("Full trial client latency ms: ${fullTrialRecord?.clientLatencyMs ?: "N/A"}")
        Text("Full trial battery delta: ${fullTrialRecord?.batteryPercentDelta ?: "N/A"}")
        Text("Full trial rx delta: ${fullTrialRecord?.rxBytesDelta ?: "N/A"}")
        Text("Full trial tx delta: ${fullTrialRecord?.txBytesDelta ?: "N/A"}")
        Text("Full trial edge request id: ${fullTrialRecord?.edgeRequestId ?: "N/A"}")
        Text("Full trial server model: ${fullTrialRecord?.serverModel ?: "N/A"}")
        Text("Full trial input tokens: ${fullTrialRecord?.inputTokens ?: "N/A"}")
        Text("Full trial output tokens: ${fullTrialRecord?.outputTokens ?: "N/A"}")
        Text("Full trial http status: ${fullTrialRecord?.httpStatusCode ?: "N/A"}")
        Text("Trial count: $trialCount")

        Button(
            onClick = {
                Log.d("DEBUG_TRIAL_EXECUTOR_CLICK", "Run One Full Trial clicked policy=$selectedPolicy queryId=${firstItem?.queryId}")
                if (isFullTrialRunning) return@Button
                if (firstItem == null) {
                    Log.d("DEBUG_TRIAL_EXECUTOR_CLICK", "No dataset item available")
                    return@Button
                }
                isFullTrialRunning = true
                scope.launch {
                    val policy = when (selectedPolicy) {
                        "ALWAYS_CLOUD" -> ExecutionPolicy.ALWAYS_CLOUD
                        "ALWAYS_EDGE" -> ExecutionPolicy.ALWAYS_EDGE
                        else -> ExecutionPolicy.ALWAYS_HYBRID
                    }
                    val config = TrialExecutionConfig(
                        experimentId = "demo_experiment",
                        sessionId = "demo_session",
                        policy = policy,
                        confidenceThreshold = 0.6f,
                        maxTokens = 256,
                        temperature = 0.0f,
                        appVersion = "demo",
                        serverUrl = serverUrl,
                        apiKey = apiKey
                    )
                    val record = TrialExecutor.executeSingleTrial(
                        context = context,
                        item = firstItem,
                        queryOrder = TrialRepository.count() + 1,
                        config = config
                    )
                    fullTrialRecord = record
                    trialCount = TrialRepository.count()
                    isFullTrialRunning = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isFullTrialRunning) "Running..." else "Run One Full Trial")
        }

        // ── Step 10: BatchRunner ────────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Step 10: BatchRunner ---", fontSize = 16.sp)
        Text("Step 10: BatchRunner ready")
        Text("Batch status: ${batchRunState?.statusMessage ?: "IDLE"}")
        Text("Current policy: ${batchRunState?.currentPolicy ?: selectedPolicy}")
        Text("Current dataset: ${batchRunState?.currentDataset ?: selectedDatasetName}")
        Text("Current query index: ${batchRunState?.currentQueryIndex ?: 0}")
        Text("Total queries: ${batchRunState?.totalQueries ?: loadedRows}")
        Text("Current query id: ${batchRunState?.currentQueryId ?: "N/A"}")
        Text("Progress percent: ${batchRunState?.progressPercent ?: 0}")
        Text("Last latency ms: ${batchRunState?.lastLatencyMs ?: "N/A"}")
        Text("Last battery delta: ${batchRunState?.lastBatteryDelta ?: "N/A"}")
        Text("Last confidence: ${batchRunState?.lastConfidence ?: "N/A"}")
        Text("Last fallback used: ${batchRunState?.lastFallbackUsed ?: "N/A"}")
        Text("Last correctness: ${batchRunState?.lastCorrectness ?: "N/A"}")
        Text("Success count: ${batchRunState?.successCount ?: 0}")
        Text("Failure count: ${batchRunState?.failureCount ?: 0}")
        Text("Total saved trials: ${batchRunState?.trialCount ?: trialCount}")
        Text("Partial CSV path: ${partialCsvPath ?: "N/A"}")
        Text("Partial CSV rows: ${partialCsvRows ?: "N/A"}")

        // ── Hybrid Debug Control (DEBUG builds only, ALWAYS_HYBRID only) ──
        if (selectedPolicy == "ALWAYS_HYBRID") {
            Spacer(Modifier.height(8.dp))
            Text("--- Hybrid Debug Control (DEBUG only) ---", fontSize = 16.sp)
            Text("Current debug mode: $hybridDebugMode")
            Text("debugFakeConfidence: ${DummyLocalEngine.debugFakeConfidence ?: "null (real)"}")

            Button(
                onClick = {
                    DummyLocalEngine.debugFakeConfidence = null
                    hybridDebugMode = "real"
                    Log.d("DEBUG_HYBRID_FAKE_LOCAL_DISABLED",
                        "Hybrid debug disabled — real behavior active")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (hybridDebugMode == "real") "[SELECTED] Real behavior" else "Real behavior",
                    fontSize = 12.sp
                )
            }

            Button(
                onClick = {
                    DummyLocalEngine.debugFakeConfidence = 1.0f
                    hybridDebugMode = "force_local_success"
                    Log.d("DEBUG_HYBRID_FAKE_LOCAL_ENABLED",
                        "Hybrid debug enabled — fakeConfidence=1.0 (no fallback)")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (hybridDebugMode == "force_local_success")
                        "[SELECTED] Force local success (confidence=1.0)"
                    else "Force local success (confidence=1.0)",
                    fontSize = 12.sp
                )
            }

            Button(
                onClick = {
                    DummyLocalEngine.debugFakeConfidence = 0.3f
                    hybridDebugMode = "force_fallback"
                    Log.d("DEBUG_HYBRID_FAKE_LOCAL_ENABLED",
                        "Hybrid debug enabled — fakeConfidence=0.3 (fallback to Edge)")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (hybridDebugMode == "force_fallback")
                        "[SELECTED] Force fallback (confidence=0.3)"
                    else "Force fallback (confidence=0.3)",
                    fontSize = 12.sp
                )
            }
        }

        // ── Batch Actions ───────────────────────────────────────────────
        Spacer(Modifier.height(8.dp))
        Text("--- Batch Actions ---", fontSize = 16.sp)

        Button(
            onClick = {
                if (batchRunState?.isRunning == true) return@Button
                val policy = when (selectedPolicy) {
                    "ALWAYS_CLOUD" -> ExecutionPolicy.ALWAYS_CLOUD
                    "ALWAYS_EDGE" -> ExecutionPolicy.ALWAYS_EDGE
                    else -> ExecutionPolicy.ALWAYS_HYBRID
                }
                // TODO: Remove or replace sanity cap before full profiling experiment.
                val sanityCap = BuildConfig.DEBUG
                val effectiveNumQueries = if (sanityCap) minOf(items.size, 5) else items.size
                Log.d("DEBUG_BATCH_START",
                    "policy=$policy totalItems=${items.size} effectiveNumQueries=$effectiveNumQueries sanityCapEnabled=$sanityCap")
                val config = BatchRunConfig(
                    experimentId = "demo_experiment",
                    sessionId = "demo_session",
                    datasetName = selectedDatasetName,
                    policy = policy,
                    confidenceThreshold = 0.6f,
                    maxTokens = 256,
                    temperature = 0.0f,
                    numQueries = effectiveNumQueries,
                    appVersion = "demo",
                    serverUrl = serverUrl,
                    apiKey = apiKey
                )
                val runner = BatchRunner(
                    context = context,
                    items = items,
                    config = config,
                    onProgress = { state ->
                        batchRunState = state
                        trialCount = state.trialCount
                    }
                )
                batchRunner = runner
                scope.launch { runner.start() }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (batchRunState?.isRunning == true) "Running..." else "Start Batch")
        }

        Button(
            onClick = {
                Log.d("DEBUG_BATCH_PAUSE", "Pause button clicked")
                batchRunner?.pause()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Pause") }

        Button(
            onClick = {
                Log.d("DEBUG_BATCH_RESUME", "Resume button clicked")
                batchRunner?.resume()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Resume") }

        Button(
            onClick = {
                Log.d("DEBUG_BATCH_STOP", "Stop button clicked")
                batchRunner?.stop()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Stop") }

        Button(
            onClick = {
                Log.d("DEBUG_PARTIAL_CSV_SAVED", "Save Partial CSV clicked")
                val records = TrialRepository.getAllTrials()
                val result = CsvExporter.exportToCsv(context, records, "partial_result")
                if (result.success) {
                    partialCsvPath = result.filePath
                    partialCsvRows = result.rowCount
                    Log.d("DEBUG_PARTIAL_CSV_SAVED", "path=${result.filePath} rows=${result.rowCount}")
                } else {
                    Log.d("DEBUG_PARTIAL_CSV_SAVED", "error=${result.errorMessage}")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save Partial CSV") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Back to Setup")
                Log.d("DEBUG_SCREEN_CHANGE", "BATCH_TO_SETUP")
                onBackToSetup()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Back to Setup") }
    }
}
