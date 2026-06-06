package com.kimjiahn.llmexperimentdemo.ui

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.kimjiahn.llmexperimentdemo.runner.LiveQueryDatasetDetector
import kotlinx.coroutines.launch

private data class ChatMessage(
    val role: String,
    val text: String,
    val routingInfo: String? = null
)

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

    val messages = remember { mutableStateListOf<ChatMessage>() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isRunning) {
        val lastIndex = messages.size + if (isRunning) 1 else 0
        if (lastIndex > 0) {
            listState.animateScrollToItem(lastIndex - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Live Query", fontSize = 22.sp)
                Text("Cloud/Edge routed chat", fontSize = 13.sp)
            }

            OutlinedButton(onClick = onBackToSetup) {
                Text("Back")
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && !isRunning) {
                item {
                    Text(
                        text = "Send a query. The app will route it to Edge or Cloud and show the response here.",
                        fontSize = 14.sp
                    )
                }
            }

            items(messages.size) { index ->
                ChatBubble(message = messages[index])
            }

            if (isRunning) {
                item {
                    ChatBubble(
                        message = ChatMessage(
                            role = "Assistant",
                            text = "Routing and generating response..."
                        )
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            TextField(
                value = queryText,
                onValueChange = { queryText = it },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp, max = 140.dp),
                minLines = 1,
                maxLines = 4,
                label = { Text("Message") },
                placeholder = { Text("Type a query...") }
            )

            Spacer(Modifier.width(8.dp))

            Button(
                onClick = {
                    if (isRunning) return@Button

                    val userQuery = queryText.trim()
                    if (userQuery.isBlank()) return@Button

                    messages.add(ChatMessage(role = "User", text = userQuery))
                    queryText = ""
                    isRunning = true

                    scope.launch {
                        try {
                            val startMs = System.currentTimeMillis()

                            val beforeSnap = BatteryMonitor.readFullDeviceSnapshot(context)
                            val features = QueryFeatureExtractor.extract(userQuery)
                            val datasetDetection = LiveQueryDatasetDetector.detect(userQuery)

                            val decision = BatteryRuleRouter.decide(
                                batteryPercent = beforeSnap.batteryPercent,
                                dataset = datasetDetection.dataset,
                                queryFeatures = features
                            )

                            Log.d("DEBUG_LIVE_ROUTER", decision.reason)

                            val request = InferenceRequest(
                                queryId = "live_${System.currentTimeMillis()}",
                                dataset = datasetDetection.dataset,
                                prompt = userQuery,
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

                            val latencyMs = System.currentTimeMillis() - startMs

                            val answerText = if (result.success) {
                                result.text ?: "(empty response)"
                            } else {
                                "Inference failed: ${result.errorType ?: "UNKNOWN_ERROR"}"
                            }

                            val routeInfo =
                                "${decision.target} · ${decision.mode} · dataset=${datasetDetection.dataset} · " +
                                        "qLen=${decision.questionLen} · ${latencyMs}ms · ${datasetDetection.reason}"

                            messages.add(
                                ChatMessage(
                                    role = "Assistant",
                                    text = answerText,
                                    routingInfo = routeInfo
                                )
                            )
                        } catch (e: Exception) {
                            Log.e("DEBUG_LIVE_QUERY_ERROR", "Live query failed", e)
                            messages.add(
                                ChatMessage(
                                    role = "Assistant",
                                    text = "Error: ${e.message ?: "UNKNOWN_ERROR"}",
                                    routingInfo = "Routing failed"
                                )
                            )
                        } finally {
                            isRunning = false
                        }
                    }
                },
                enabled = !isRunning,
                modifier = Modifier.heightIn(min = 56.dp)
            ) {
                Text(if (isRunning) "..." else "Send")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            OutlinedButton(
                onClick = { messages.clear() }
            ) {
                Text("Clear chat")
            }
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    val isUser = message.role == "User"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.78f)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isUser) "You" else "Assistant",
                    fontSize = 12.sp
                )

                Text(message.text)

                if (!message.routingInfo.isNullOrBlank()) {
                    Text(
                        text = message.routingInfo,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
