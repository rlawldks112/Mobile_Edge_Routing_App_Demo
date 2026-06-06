package com.kimjiahn.llmexperimentdemo.ui

import android.content.Context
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.data.DatasetItem
import com.kimjiahn.llmexperimentdemo.logging.CsvExporter
import com.kimjiahn.llmexperimentdemo.logging.TrialRepository
import com.kimjiahn.llmexperimentdemo.runner.BatchRunConfig
import com.kimjiahn.llmexperimentdemo.runner.BatchRunState
import com.kimjiahn.llmexperimentdemo.runner.BatchRunner
import com.kimjiahn.llmexperimentdemo.runner.ExecutionPolicy
import kotlinx.coroutines.launch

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
    var batchState by remember { mutableStateOf<BatchRunState?>(null) }
    var csvStatus by remember { mutableStateOf("CSV not exported yet.") }
    var statusMessage by remember { mutableStateOf("Ready to run full dataset.") }

    val scope = rememberCoroutineScope()

    val recentTrials = TrialRepository.getRecentTrials(5)
    val lastTrial = recentTrials.lastOrNull()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Dataset Dashboard Demo", fontSize = 20.sp)
        Text("Battery Rule Router full dataset demo")
        Text("Dataset: $selectedDatasetName")
        Text("Loaded rows: $loadedRows")
        Text("This screen runs all loaded queries without stopping.")

        Spacer(Modifier.height(8.dp))

        Button(
            onClick = {
                if (isRunning) return@Button

                isRunning = true
                csvStatus = "CSV not exported yet."
                statusMessage = "Starting full dataset router demo..."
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
                                Log.d(
                                    "DEBUG_DATASET_DASHBOARD_PROGRESS",
                                    "index=${state.currentQueryIndex}/${state.totalQueries} status=${state.statusMessage}"
                                )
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
                        statusMessage = "Error: ${e.message ?: "UNKNOWN_ERROR"}"
                    } finally {
                        isRunning = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isRunning) "Running..." else "Start Full Dataset Router Demo")
        }

        Button(
            onClick = onBackToSetup,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back to Setup")
        }

        Spacer(Modifier.height(8.dp))
        Text("--- Progress ---", fontSize = 16.sp)
        Text("Status: $statusMessage")
        Text("Progress: ${batchState?.currentQueryIndex ?: 0} / ${batchState?.totalQueries ?: loadedRows}")
        Text("Progress percent: ${batchState?.progressPercent ?: 0}%")
        Text("Current query: ${batchState?.currentQueryId ?: "N/A"}")
        Text("Success: ${batchState?.successCount ?: 0}")
        Text("Failure: ${batchState?.failureCount ?: 0}")

        Spacer(Modifier.height(8.dp))
        Text("--- Last Result ---", fontSize = 16.sp)
        if (lastTrial == null) {
            Text("No trial completed yet.")
        } else {
            Text("Query ID: ${lastTrial.queryId}")
            Text("Policy: ${lastTrial.policy}")
            Text("Selected target: ${lastTrial.selectedMode}")
            Text("Feature score: ${lastTrial.confidence ?: "N/A"}")
            Text("Threshold: ${lastTrial.confidenceThreshold ?: "N/A"}")
            Text("Correct: ${lastTrial.isCorrect ?: "N/A"}")
            Text("Latency: ${lastTrial.clientLatencyMs}ms")
            Text("Battery delta: ${lastTrial.batteryPercentDelta ?: "N/A"}")
            Text("Routing reason: ${lastTrial.serverTimingJson ?: "N/A"}")
        }

        Spacer(Modifier.height(8.dp))
        Text("--- Recent Trials ---", fontSize = 16.sp)
        if (recentTrials.isEmpty()) {
            Text("No recent trials.")
        } else {
            recentTrials.forEach { trial ->
                Text(
                    "#${trial.queryOrder} ${trial.queryId} | ${trial.selectedMode} | " +
                            "correct=${trial.isCorrect} | latency=${trial.clientLatencyMs}ms"
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("--- CSV ---", fontSize = 16.sp)
        Text(csvStatus)
    }
}
