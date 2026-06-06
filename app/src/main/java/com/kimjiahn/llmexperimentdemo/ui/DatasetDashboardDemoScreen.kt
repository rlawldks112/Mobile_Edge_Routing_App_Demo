package com.kimjiahn.llmexperimentdemo.ui

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.data.DatasetItem
import com.kimjiahn.llmexperimentdemo.data.PromptBuilder
import com.kimjiahn.llmexperimentdemo.logging.CsvExporter
import com.kimjiahn.llmexperimentdemo.logging.TrialRepository
import com.kimjiahn.llmexperimentdemo.monitor.BatteryMonitor
import com.kimjiahn.llmexperimentdemo.runner.BatchRunConfig
import com.kimjiahn.llmexperimentdemo.runner.BatchRunState
import com.kimjiahn.llmexperimentdemo.runner.BatchRunner
import com.kimjiahn.llmexperimentdemo.runner.BatteryRuleRouter
import com.kimjiahn.llmexperimentdemo.runner.ExecutionPolicy
import com.kimjiahn.llmexperimentdemo.runner.QueryFeatureExtractor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class DryRunDecision(
    val queryOrder: Int,
    val queryId: String,
    val dataset: String,
    val routerMode: String,
    val backend: String,
    val questionLen: Int,
    val threshold: String,
    val reason: String,
    val questionPreview: String
)

@Composable
fun DatasetDashboardDemoScreen(
    context: Context,
    items: List<DatasetItem>,
    loadedRows: Int,
    selectedDatasetName: String,
    serverUrl: String,
    apiKey: String,
    onBackToSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isRunning by remember { mutableStateOf(false) }
    var isDryRunning by remember { mutableStateOf(false) }
    var batchState by remember { mutableStateOf<BatchRunState?>(null) }
    var csvStatus by remember { mutableStateOf("CSV not exported yet.") }
    var statusMessage by remember { mutableStateOf("Ready.") }
    var dryRunProgress by remember { mutableStateOf(0) }
    var dryRunTotal by remember { mutableStateOf(loadedRows) }
    var lastDryRunDecision by remember { mutableStateOf<DryRunDecision?>(null) }
    val dryRunRecent = remember { mutableStateListOf<DryRunDecision>() }

    val scope = rememberCoroutineScope()

    val recentTrials = TrialRepository.getRecentTrials(5)
    val lastTrial = recentTrials.lastOrNull()

    val isBusy = isRunning || isDryRunning
    val currentIndex = if (isDryRunning || lastDryRunDecision != null) {
        dryRunProgress
    } else {
        batchState?.currentQueryIndex ?: 0
    }
    val total = if (isDryRunning || lastDryRunDecision != null) {
        dryRunTotal
    } else {
        batchState?.totalQueries ?: loadedRows
    }
    val progressFloat = if (total > 0) {
        (currentIndex.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Dataset Dashboard Demo", fontSize = 22.sp)
        Text("100-query router visualization for demo video", fontSize = 14.sp)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Experiment Setup", fontSize = 17.sp)
                Text("Dataset: $selectedDatasetName")
                Text("Loaded queries: $loadedRows")
                Text("Router: Battery → Rule, then Dataset + Question Length → Cloud/Edge")
                Text("Battery rules: ≥70 Performance / 15–70 Balanced / <15 Power-saving")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Controls", fontSize = 17.sp)

                Button(
                    onClick = {
                        if (isBusy) return@Button

                        isDryRunning = true
                        dryRunProgress = 0
                        dryRunTotal = items.size
                        lastDryRunDecision = null
                        dryRunRecent.clear()
                        csvStatus = "Dry run does not export CSV."
                        statusMessage = "Dry run started."

                        scope.launch {
                            try {
                                for ((index, item) in items.withIndex()) {
                                    val prompt = PromptBuilder.build(item)
                                    val features = QueryFeatureExtractor.extract(prompt)
                                    val batterySnap = BatteryMonitor.readFullDeviceSnapshot(context)

                                    val decision = BatteryRuleRouter.decide(
                                        batteryPercent = batterySnap.batteryPercent,
                                        dataset = item.dataset,
                                        queryFeatures = features
                                    )

                                    val dryDecision = DryRunDecision(
                                        queryOrder = index + 1,
                                        queryId = item.queryId,
                                        dataset = item.dataset,
                                        routerMode = decision.mode.name,
                                        backend = decision.target.name,
                                        questionLen = decision.questionLen,
                                        threshold = decision.appliedThreshold?.toString() ?: "N/A",
                                        reason = decision.reason,
                                        questionPreview = item.question.replace("\n", " ").take(220)
                                    )

                                    lastDryRunDecision = dryDecision
                                    dryRunRecent.add(dryDecision)
                                    while (dryRunRecent.size > 5) {
                                        dryRunRecent.removeAt(0)
                                    }

                                    dryRunProgress = index + 1
                                    statusMessage = "Dry run routing ${index + 1} / ${items.size}"

                                    delay(180)
                                }

                                statusMessage = "Dry run completed."
                            } catch (e: Exception) {
                                Log.e("DEBUG_DRY_RUN_ERROR", "Dry run failed", e)
                                statusMessage = "Dry run error: ${e.message ?: "UNKNOWN_ERROR"}"
                            } finally {
                                isDryRunning = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isDryRunning) "Dry Running..." else "Dry Run Router Only")
                }

                Button(
                    onClick = {
                        if (isBusy) return@Button

                        isRunning = true
                        csvStatus = "CSV not exported yet."
                        statusMessage = "Starting real full dataset run..."
                        TrialRepository.clear()

                        scope.launch {
                            try {
                                val config = BatchRunConfig(
                                    experimentId = "demo_experiment",
                                    sessionId = "dataset_dashboard_${System.currentTimeMillis()}",
                                    datasetName = selectedDatasetName,
                                    policy = ExecutionPolicy.BATTERY_RULE_ROUTER,
                                    confidenceThreshold = 0.6f,
                                    maxTokens = 128,
                                    temperature = 0.0f,
                                    numQueries = items.size,
                                    appVersion = "demo-router-ui",
                                    serverUrl = serverUrl,
                                    apiKey = apiKey
                                )

                                val runner = BatchRunner(
                                    context = context,
                                    items = items,
                                    config = config,
                                    onProgress = { state ->
                                        batchState = state
                                        statusMessage = state.statusMessage
                                    }
                                )

                                runner.start()

                                val records = TrialRepository.getAllTrials()
                                val exportResult = CsvExporter.exportToCsv(
                                    context = context,
                                    records = records,
                                    filePrefix = "router_demo_result"
                                )

                                csvStatus = if (exportResult.success) {
                                    "CSV saved: ${exportResult.filePath} rows=${exportResult.rowCount}"
                                } else {
                                    "CSV export failed: ${exportResult.errorMessage}"
                                }
                            } catch (e: Exception) {
                                Log.e("DEBUG_DATASET_DASHBOARD_ERROR", "Dataset dashboard run failed", e)
                                statusMessage = "Real run error: ${e.message ?: "UNKNOWN_ERROR"}"
                            } finally {
                                isRunning = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isRunning) "Running Real Inference..." else "Run Real Inference + Export CSV")
                }

                OutlinedButton(
                    onClick = onBackToSetup,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Back to Setup")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Progress", fontSize = 17.sp)
                LinearProgressIndicator(
                    progress = { progressFloat },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("$currentIndex / $total")
                    Text("${(progressFloat * 100).toInt()}%")
                }
                Text("Status: $statusMessage")
                Text("Success: ${batchState?.successCount ?: 0}")
                Text("Failure: ${batchState?.failureCount ?: 0}")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Current Router Decision", fontSize = 17.sp)

                if (lastDryRunDecision != null) {
                    val d = lastDryRunDecision!!
                    Text("Query: #${d.queryOrder} ${d.queryId}")
                    Text("Dataset: ${d.dataset}")
                    Text("Mode: ${d.routerMode}")
                    Text("Backend: ${d.backend}")
                    Text("Question length: ${d.questionLen}")
                    Text("Threshold: ${d.threshold}")
                    Text("Reason: ${d.reason}")
                    Spacer(Modifier.height(4.dp))
                    Text("Question preview:")
                    Text(d.questionPreview)
                } else if (lastTrial != null) {
                    Text("Query: #${lastTrial.queryOrder} ${lastTrial.queryId}")
                    Text("Dataset: ${lastTrial.dataset}")
                    Text("Mode: ${lastTrial.routerMode ?: "N/A"}")
                    Text("Backend: ${lastTrial.routerSelectedBackend ?: lastTrial.selectedMode}")
                    Text("Question length: ${lastTrial.routerQuestionLen ?: "N/A"}")
                    Text("Threshold: ${lastTrial.confidenceThreshold ?: "N/A"}")
                    Text("Reason: ${lastTrial.routerRuleReason ?: lastTrial.serverTimingJson ?: "N/A"}")
                    Text("Correct: ${lastTrial.isCorrect ?: "N/A"}")
                    Text("Latency: ${lastTrial.clientLatencyMs}ms")
                    Spacer(Modifier.height(4.dp))
                    Text("Response preview:")
                    Text((lastTrial.responseText ?: "N/A").replace("\n", " ").take(180))
                } else {
                    Text("No query processed yet.")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Recent Results", fontSize = 17.sp)

                if (dryRunRecent.isNotEmpty()) {
                    dryRunRecent.takeLast(5).forEach { d ->
                        Text(
                            "#${d.queryOrder} ${d.queryId} | " +
                                    "${d.routerMode} | ${d.backend} | qLen=${d.questionLen}"
                        )
                    }
                } else if (recentTrials.isNotEmpty()) {
                    recentTrials.forEach { trial ->
                        Text(
                            "#${trial.queryOrder} ${trial.queryId} | " +
                                    "${trial.routerMode ?: "N/A"} | " +
                                    "${trial.routerSelectedBackend ?: trial.selectedMode} | " +
                                    "qLen=${trial.routerQuestionLen ?: "N/A"} | " +
                                    "correct=${trial.isCorrect}"
                        )
                    }
                } else {
                    Text("No recent results.")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("CSV", fontSize = 17.sp)
                Text(csvStatus)
                Text("Dry Run is for UI validation only. Real inference run exports CSV.")
            }
        }
    }
}
