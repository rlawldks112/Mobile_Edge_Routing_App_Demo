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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.graphics.Color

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
    val batteryPercent: String,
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
    var dryRunCloudCount by remember { mutableStateOf(0) }
    var dryRunEdgeCount by remember { mutableStateOf(0) }
    var lastDryRunDecision by remember { mutableStateOf<DryRunDecision?>(null) }
    val dryRunRecent = remember { mutableStateListOf<DryRunDecision>() }

    var displaySource by remember { mutableStateOf("NONE") }

    val scope = rememberCoroutineScope()

    val recentTrials = TrialRepository.getRecentTrials(5)
    val lastTrial = recentTrials.lastOrNull()

    val allTrials = TrialRepository.getAllTrials()
    val realCloudCount = allTrials.count { it.routerSelectedBackend == "CLOUD" }
    val realEdgeCount = allTrials.count { it.routerSelectedBackend == "EDGE" }
    val realSuccessCount = allTrials.count { it.success }
    val realFailureCount = allTrials.count { !it.success }

    val isBusy = isRunning || isDryRunning
    val isShowingDryRun = displaySource == "DRY"

    val currentIndex = if (isShowingDryRun) {
        dryRunProgress
    } else {
        batchState?.currentQueryIndex ?: 0
    }

    val total = if (isShowingDryRun) {
        dryRunTotal
    } else {
        batchState?.totalQueries ?: loadedRows
    }

    val progressFloat = if (total > 0) {
        (currentIndex.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val displayCloudCount = if (isShowingDryRun) dryRunCloudCount else realCloudCount
    val displayEdgeCount = if (isShowingDryRun) dryRunEdgeCount else realEdgeCount
    val displaySuccessValue = if (isShowingDryRun) "—" else realSuccessCount.toString()
    val displayFailureValue = if (isShowingDryRun) "—" else realFailureCount.toString()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Dataset Dashboard Demo", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("100-query router visualization for demo video", fontSize = 14.sp)
                Text("Dataset: $selectedDatasetName · Loaded: $loadedRows", fontSize = 13.sp)
            }

            OutlinedButton(
                onClick = onBackToSetup,
                enabled = !isBusy
            ) {
                Text("Back")
            }
        }

        DashboardCard(title = "Routing Progress") {
            LinearProgressIndicator(
                progress = { progressFloat },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("$currentIndex / $total", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${(progressFloat * 100).toInt()}%", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            Text("Status: $statusMessage", fontSize = 13.sp)
        }

        DashboardCard(title = "Summary") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    label = "Success",
                    value = displaySuccessValue,
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "Failure",
                    value = displayFailureValue,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    label = "Cloud",
                    value = displayCloudCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "Edge",
                    value = displayEdgeCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        DashboardCard(title = "Router Decision") {
            if (isShowingDryRun && lastDryRunDecision != null) {
                val d = lastDryRunDecision!!

                RouterPipelineRow(
                    battery = d.batteryPercent,
                    mode = d.routerMode,
                    backend = d.backend
                )

                Spacer(Modifier.height(4.dp))
                KeyValueRow("Mode", d.routerMode)
                KeyValueRow("Battery", d.batteryPercent)
                KeyValueRow("Backend", d.backend)
                KeyValueRow("Reason", d.reason)
            } else if (lastTrial != null) {
                val realMode = lastTrial.routerMode ?: "N/A"
                val realBattery = lastTrial.batteryPercentBefore?.let { "$it%" } ?: "N/A"
                val realBackend = lastTrial.routerSelectedBackend ?: lastTrial.selectedMode

                RouterPipelineRow(
                    battery = realBattery,
                    mode = realMode,
                    backend = realBackend
                )

                Spacer(Modifier.height(4.dp))
                KeyValueRow("Mode", realMode)
                KeyValueRow("Battery", realBattery)
                KeyValueRow("Backend", realBackend)
                KeyValueRow("Reason", lastTrial.routerRuleReason ?: lastTrial.serverTimingJson ?: "N/A")
            } else {
                Text("No router decision yet.")
            }
        }

        DashboardCard(title = "Current Query") {
            if (isShowingDryRun && lastDryRunDecision != null) {
                val d = lastDryRunDecision!!

                Text("#${d.queryOrder}  ${d.queryId}", fontSize = 18.sp, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatChip(
                        label = "Dataset",
                        value = d.dataset,
                        modifier = Modifier.weight(1f)
                    )
                    StatChip(
                        label = "qLen",
                        value = d.questionLen.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Question Preview", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(d.questionPreview, fontSize = 13.sp)
            } else if (lastTrial != null) {
                Text("#${lastTrial.queryOrder}  ${lastTrial.queryId}", fontSize = 18.sp, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatChip(
                        label = "Dataset",
                        value = lastTrial.dataset,
                        modifier = Modifier.weight(1f)
                    )
                    StatChip(
                        label = "qLen",
                        value = lastTrial.routerQuestionLen?.toString() ?: "N/A",
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Prompt Preview", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(lastTrial.prompt.replace("\n", " ").take(220), fontSize = 13.sp)
            } else {
                Text("No query processed yet.")
            }
        }

        DashboardCard(title = "Result") {
            if (isShowingDryRun) {
                Text("Dry Run Mode", fontSize = 18.sp, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatChip(
                        label = "Inference",
                        value = "OFF",
                        modifier = Modifier.weight(1f)
                    )
                    StatChip(
                        label = "Correct",
                        value = "N/A",
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Dry Run only computes routing decisions. It does not call Cloud or Edge.")
            } else if (lastTrial != null) {
                val correctText = lastTrial.isCorrect?.toString() ?: "N/A"
                val successText = lastTrial.success.toString()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatChip(
                        label = "Correct",
                        value = correctText,
                        modifier = Modifier.weight(1f)
                    )
                    StatChip(
                        label = "Success",
                        value = successText,
                        modifier = Modifier.weight(1f)
                    )
                }

                KeyValueRow("Latency", "${lastTrial.clientLatencyMs} ms")
                KeyValueRow("Error", lastTrial.errorType ?: "N/A")

                Spacer(Modifier.height(4.dp))
                Text("Response Preview", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text((lastTrial.responseText ?: "N/A").replace("\n", " ").take(180), fontSize = 13.sp)
            } else {
                Text("No result yet.")
            }
        }

        DashboardCard(title = "Recent Results (Last 5)") {
            if (isShowingDryRun && dryRunRecent.isNotEmpty()) {
                dryRunRecent.takeLast(5).forEach { d ->
                    RecentResultRow(
                        order = "#${d.queryOrder}",
                        queryId = d.queryId,
                        mode = d.routerMode,
                        backend = d.backend,
                        result = "dry-run"
                    )
                }
            } else if (recentTrials.isNotEmpty()) {
                recentTrials.forEach { trial ->
                    RecentResultRow(
                        order = "#${trial.queryOrder}",
                        queryId = trial.queryId,
                        mode = trial.routerMode ?: "N/A",
                        backend = trial.routerSelectedBackend ?: trial.selectedMode,
                        result = "correct=${trial.isCorrect}"
                    )
                }
            } else {
                Text("No recent results.")
            }
        }

        DashboardCard(title = "Actions") {
            Text("Dry Run shows routing decisions without calling Cloud or Edge.", fontSize = 13.sp)

            Button(
                onClick = {
                    if (isBusy) return@Button

                    displaySource = "DRY"
                    isDryRunning = true
                    dryRunProgress = 0
                    dryRunTotal = items.size
                    dryRunCloudCount = 0
                    dryRunEdgeCount = 0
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
                                    batteryPercent = batterySnap.batteryPercent?.let { "$it%" } ?: "N/A",
                                    questionPreview = item.question.replace("\n", " ").take(220)
                                )

                                lastDryRunDecision = dryDecision

                                if (decision.target.name == "CLOUD") {
                                    dryRunCloudCount++
                                } else if (decision.target.name == "EDGE") {
                                    dryRunEdgeCount++
                                }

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
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isDryRunning) "Dry Running..." else "Dry Run Router Only")
            }

            Spacer(Modifier.height(4.dp))
            Text("Real Run calls the selected backend and exports CSV after completion.", fontSize = 13.sp)

            Button(
                onClick = {
                    if (isBusy) return@Button

                    displaySource = "REAL"
                    isRunning = true
                    batchState = null
                    lastDryRunDecision = null
                    dryRunRecent.clear()
                    dryRunCloudCount = 0
                    dryRunEdgeCount = 0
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
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isRunning) "Running Real Inference..." else "Run Real Inference + Export CSV")
            }
            OutlinedButton(
                onClick = {
                    if (isBusy) return@OutlinedButton

                    displaySource = "NONE"
                    isRunning = false
                    isDryRunning = false
                    batchState = null
                    dryRunProgress = 0
                    dryRunTotal = loadedRows
                    dryRunCloudCount = 0
                    dryRunEdgeCount = 0
                    lastDryRunDecision = null
                    dryRunRecent.clear()
                    TrialRepository.clear()
                    csvStatus = "CSV not exported yet."
                    statusMessage = "Ready."
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset Demo State")
            }
        }

        DashboardCard(title = "CSV") {
            Text(csvStatus)
            Text("Dry Run is for UI validation only. Real inference run exports CSV.")
        }
    }
}

@Composable
private fun DashboardCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val normalized = "$label $value".uppercase()

    val containerColor = when {
        normalized.contains("CLOUD") -> Color(0xFFEAF2FF)
        normalized.contains("EDGE") -> Color(0xFFEAF8F1)
        normalized.contains("SUCCESS") || normalized.contains("TRUE") -> Color(0xFFEAF8F1)
        normalized.contains("FAILURE") || normalized.contains("FALSE") -> Color(0xFFFFEEEE)
        normalized.contains("PERFORMANCE") -> Color(0xFFF1ECFF)
        normalized.contains("BALANCED") -> Color(0xFFFFF6E5)
        normalized.contains("POWER") -> Color(0xFFEAF8F1)
        normalized.contains("OFF") -> Color(0xFFF3F4F6)
        else -> Color(0xFFF8FAFC)
    }

    val valueColor = when {
        normalized.contains("CLOUD") -> Color(0xFF0B63F6)
        normalized.contains("EDGE") -> Color(0xFF0B8F5A)
        normalized.contains("SUCCESS") || normalized.contains("TRUE") -> Color(0xFF0B8F5A)
        normalized.contains("FAILURE") || normalized.contains("FALSE") -> Color(0xFFD62828)
        normalized.contains("PERFORMANCE") -> Color(0xFF6D28D9)
        normalized.contains("BALANCED") -> Color(0xFFB45309)
        normalized.contains("POWER") -> Color(0xFF0B8F5A)
        else -> Color(0xFF111827)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, fontSize = 12.sp, color = Color(0xFF4B5563))
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = valueColor)
        }
    }
}

@Composable
private fun RecentResultRow(
    order: String,
    queryId: String,
    mode: String,
    backend: String,
    result: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "$order  $queryId",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF111827)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniTag(
                    text = mode,
                    modifier = Modifier.weight(1f)
                )
                MiniTag(
                    text = backend,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                result,
                fontSize = 12.sp,
                color = when {
                    result.contains("true", ignoreCase = true) -> Color(0xFF0B8F5A)
                    result.contains("false", ignoreCase = true) -> Color(0xFFD62828)
                    else -> Color(0xFF6B7280)
                }
            )
        }
    }
}

@Composable
private fun MiniTag(
    text: String,
    modifier: Modifier = Modifier
) {
    val normalized = text.uppercase()

    val containerColor = when {
        normalized.contains("CLOUD") -> Color(0xFFEAF2FF)
        normalized.contains("EDGE") -> Color(0xFFEAF8F1)
        normalized.contains("PERFORMANCE") -> Color(0xFFF1ECFF)
        normalized.contains("BALANCED") -> Color(0xFFFFF6E5)
        normalized.contains("POWER") -> Color(0xFFEAF8F1)
        else -> Color(0xFFFFFFFF)
    }

    val textColor = when {
        normalized.contains("CLOUD") -> Color(0xFF0B63F6)
        normalized.contains("EDGE") -> Color(0xFF0B8F5A)
        normalized.contains("PERFORMANCE") -> Color(0xFF6D28D9)
        normalized.contains("BALANCED") -> Color(0xFFB45309)
        normalized.contains("POWER") -> Color(0xFF0B8F5A)
        else -> Color(0xFF374151)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
private fun RouterPipelineRow(
    battery: String,
    mode: String,
    backend: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatChip(
            label = "Battery",
            value = battery,
            modifier = Modifier.weight(1f)
        )
        StatChip(
            label = "Mode",
            value = mode,
            modifier = Modifier.weight(1f)
        )
        StatChip(
            label = "Backend",
            value = backend,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun KeyValueRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(value, fontSize = 13.sp)
    }
}
