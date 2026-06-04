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
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.inference.GeminiCloudLocalEngine
import com.kimjiahn.llmexperimentdemo.inference.HttpEdgeEngine
import com.kimjiahn.llmexperimentdemo.inference.InferenceRequest
import com.kimjiahn.llmexperimentdemo.monitor.BatteryMonitor
import com.kimjiahn.llmexperimentdemo.runner.BatteryRuleRouter
import com.kimjiahn.llmexperimentdemo.runner.QueryFeatureExtractor
import com.kimjiahn.llmexperimentdemo.runner.RouterTarget
import kotlinx.coroutines.launch

@Composable
fun LiveQueryDemoScreen(
    context: Context,
    serverUrl: String,
    apiKey: String,
    onBackToSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    var queryText by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    var routingInfo by remember { mutableStateOf("No query has been routed yet.") }
    var responseText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Live Query Demo", fontSize = 20.sp)
        Text("GPT-style routing demo")
        Text("Flow: query input -> battery rule -> query feature -> network -> EDGE/CLOUD -> response")

        Spacer(Modifier.height(8.dp))

        TextField(
            value = queryText,
            onValueChange = { queryText = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            label = { Text("Type your query") },
            placeholder = { Text("Example: Solve 12 * 8 + 5") }
        )

        Button(
            onClick = {
                if (isRunning) return@Button
                if (queryText.isBlank()) {
                    errorText = "Query is empty."
                    return@Button
                }

                isRunning = true
                errorText = ""
                responseText = ""
                routingInfo = "Routing..."

                scope.launch {
                    try {
                        val startMs = System.currentTimeMillis()

                        val beforeSnap = BatteryMonitor.readFullDeviceSnapshot(context)
                        val features = QueryFeatureExtractor.extract(queryText)

                        val decision = BatteryRuleRouter.decide(
                            batteryPercent = beforeSnap.batteryPercent,
                            queryFeatures = features,
                            networkLatencyMs = null
                        )

                        Log.d("DEBUG_LIVE_ROUTER", decision.reason)

                        val request = InferenceRequest(
                            queryId = "live_${System.currentTimeMillis()}",
                            dataset = "live_query",
                            prompt = queryText,
                            maxTokens = 128,
                            temperature = 0.0f
                        )

                        val edgeEngine = HttpEdgeEngine(
                            serverUrl = serverUrl,
                            apiKey = apiKey,
                            runId = "live_query_demo"
                        )
                        val cloudEngine = GeminiCloudLocalEngine()

                        val result = when (decision.target) {
                            RouterTarget.CLOUD -> cloudEngine.generate(request)
                            RouterTarget.EDGE -> edgeEngine.generate(request)
                        }

                        val endMs = System.currentTimeMillis()
                        val latencyMs = endMs - startMs

                        routingInfo = buildString {
                            appendLine("Battery: ${beforeSnap.batteryPercent ?: "N/A"}% -> ${decision.ruleName}")
                            appendLine("Feature score: ${"%.2f".format(decision.featureScore)}")
                            appendLine("Threshold: ${"%.2f".format(decision.featureThreshold)}")
                            appendLine("Network: ${if (decision.networkGood) "Good/Unknown" else "Poor"}")
                            appendLine("Selected target: ${decision.target}")
                            appendLine("Latency: ${latencyMs}ms")
                            appendLine("Reason: ${decision.reason}")
                        }

                        responseText = result.text ?: "(empty response)"
                        if (!result.success) {
                            errorText = "Inference failed: ${result.errorType ?: "UNKNOWN_ERROR"}"
                        }
                    } catch (e: Exception) {
                        Log.e("DEBUG_LIVE_QUERY_ERROR", "Live query failed", e)
                        errorText = "Error: ${e.message ?: "UNKNOWN_ERROR"}"
                    } finally {
                        isRunning = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isRunning) "Running..." else "Run Router")
        }

        Button(
            onClick = onBackToSetup,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back to Setup")
        }

        Spacer(Modifier.height(8.dp))

        Text("--- Routing Info ---", fontSize = 16.sp)
        Text(routingInfo)

        if (responseText.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("--- Response ---", fontSize = 16.sp)
            Text(responseText)
        }

        if (errorText.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("--- Error ---", fontSize = 16.sp)
            Text(errorText)
        }
    }
}
