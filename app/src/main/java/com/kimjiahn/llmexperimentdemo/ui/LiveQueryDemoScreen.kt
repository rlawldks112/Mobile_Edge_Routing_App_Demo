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
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.inference.GeminiCloudLocalEngine
import com.kimjiahn.llmexperimentdemo.inference.HttpEdgeEngine
import com.kimjiahn.llmexperimentdemo.inference.InferenceRequest
import com.kimjiahn.llmexperimentdemo.monitor.BatteryMonitor
import com.kimjiahn.llmexperimentdemo.runner.BatteryRuleRouter
import com.kimjiahn.llmexperimentdemo.runner.LiveQueryDatasetDetector
import com.kimjiahn.llmexperimentdemo.runner.QueryFeatureExtractor
import com.kimjiahn.llmexperimentdemo.runner.RouterTarget
import kotlinx.coroutines.launch

private data class ChatMessage(
    val role: String,
    val text: String,
    val routingMode: String? = null,
    val routingBackend: String? = null,
    val latencyMs: Long? = null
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
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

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

                    keyboardController?.hide()
                    focusManager.clearFocus()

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

                            messages.add(
                                ChatMessage(
                                    role = "Assistant",
                                    text = answerText,
                                    routingMode = decision.mode.name,
                                    routingBackend = decision.target.name,
                                    latencyMs = latencyMs
                                )
                            )
                        } catch (e: Exception) {
                            Log.e("DEBUG_LIVE_QUERY_ERROR", "Live query failed", e)
                            messages.add(
                                ChatMessage(
                                    role = "Assistant",
                                    text = "Error: ${e.message ?: "UNKNOWN_ERROR"}"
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
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isUser) "You" else "Assistant",
                    fontSize = 12.sp
                )

                Text(message.text)

                if (!message.routingMode.isNullOrBlank() && !message.routingBackend.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiveQueryTag(message.routingMode)
                        LiveQueryTag(message.routingBackend)
                    }

                    if (message.latencyMs != null) {
                        Text(
                            text = "latency = ${message.latencyMs}ms",
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveQueryTag(
    text: String
) {
    val normalized = text.uppercase()

    val containerColor = when {
        normalized.contains("CLOUD") -> Color(0xFFEAF2FF)
        normalized.contains("EDGE") -> Color(0xFFEAF8F1)
        normalized.contains("PERFORMANCE") -> Color(0xFFF1ECFF)
        normalized.contains("BALANCED") -> Color(0xFFFFF6E5)
        normalized.contains("POWER") -> Color(0xFFEAF8F1)
        else -> Color(0xFFF8FAFC)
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
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 11.sp,
            color = textColor
        )
    }
}
