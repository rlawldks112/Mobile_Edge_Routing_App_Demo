package com.kimjiahn.llmexperimentdemo.ui

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.data.DatasetLoader
import com.kimjiahn.llmexperimentdemo.inference.CloudModelServerClient
import com.kimjiahn.llmexperimentdemo.inference.DummyLocalEngine
import kotlinx.coroutines.launch

private val POLICIES = listOf("ALWAYS_LOCAL", "ALWAYS_EDGE", "ALWAYS_HYBRID")
private const val DEFAULT_POLICY = "ALWAYS_EDGE"
private val DATASETS = listOf(
    "gsm8k_test.jsonl" to "datasets/gsm8k_test.jsonl",
    "mmlu_test.jsonl" to "datasets/mmlu_test.jsonl",
    "test.jsonl" to "datasets/test.jsonl"
)

@Composable
fun SetupScreen(
    context: Context,
    loadedRows: Int,
    selectedDatasetPath: String,
    initialServerUrl: String,
    initialApiKey: String,
    onDatasetSelected: (String) -> Unit,
    onGoToBatchRun: (policy: String, datasetPath: String, serverUrl: String, apiKey: String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        Log.d("DEBUG_SETUP_SCREEN_READY", "SetupScreen ready")
    }

    val scope = rememberCoroutineScope()
    var selectedPolicy by remember { mutableStateOf(DEFAULT_POLICY) }
    var selectedDataset by remember(selectedDatasetPath) { mutableStateOf(selectedDatasetPath) }
    var datasetStatus by remember(loadedRows) { mutableStateOf("Loaded dataset rows: $loadedRows") }
    var serverUrl by remember(initialServerUrl) { mutableStateOf(initialServerUrl) }
    var apiKey by remember(initialApiKey) { mutableStateOf(initialApiKey) }
    var serverStatus by remember { mutableStateOf("") }
    var configSummary by remember { mutableStateOf("") }
    var isTestingServer by remember { mutableStateOf(false) }
    var modelStatus by remember {
        mutableStateOf(DummyLocalEngine.currentModelName?.let { "Local model: $it" } ?: "Local model: not selected")
    }
    var isModelLoading by remember { mutableStateOf(false) }
    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            modelStatus = "Local model selection cancelled"
            return@rememberLauncherForActivityResult
        }

        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.onFailure {
            Log.w("DEBUG_MODEL_PICKER", "Could not persist model URI permission", it)
        }

        isModelLoading = true
        modelStatus = "Local model: copying and loading..."
        scope.launch {
            val result = DummyLocalEngine.loadModelFromUri(context.applicationContext, uri)
            modelStatus = result.fold(
                onSuccess = { "Local model loaded: $it" },
                onFailure = { "Local model load failed: ${it.message}" }
            )
            isModelLoading = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("LLM Experiment Demo Ready", fontSize = 20.sp)
        Text("Step 3: UI skeleton ready")
        Text("Current Screen: Setup")
        Text(datasetStatus)
        Text("Router enabled: false")
        Text("Available policies: ALWAYS_LOCAL, ALWAYS_EDGE, ALWAYS_HYBRID")

        Spacer(Modifier.height(8.dp))
        Text("--- Setup Config ---", fontSize = 16.sp)

        Text("experiment_name: demo_experiment")
        Text("device_label: test_device")
        Text("dataset_selection: ${selectedDataset.substringAfterLast("/")}")
        Text(modelStatus)

        Spacer(Modifier.height(4.dp))
        Text("dataset_selection:")
        DATASETS.forEach { (label, path) ->
            Button(
                onClick = {
                    selectedDataset = path
                    onDatasetSelected(path)
                    datasetStatus = runCatching { DatasetLoader.load(context, path).size }.fold(
                        onSuccess = { "Loaded dataset rows: $it" },
                        onFailure = { "Dataset load failed: ${it.message}" }
                    )
                    Log.d("DEBUG_DATASET_SELECTED", path)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (path == selectedDataset) "[SELECTED] $label" else label,
                    fontSize = 12.sp
                )
            }
        }

        TextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("server_url") },
            placeholder = { Text("https://<random>.trycloudflare.com") }
        )

        TextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("api_key") },
            visualTransformation = PasswordVisualTransformation()
        )

        Spacer(Modifier.height(4.dp))
        Text("policy_selection:")
        POLICIES.forEach { policy ->
            Button(
                onClick = {
                    selectedPolicy = policy
                    Log.d("DEBUG_POLICY_SELECTED", policy)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (policy == selectedPolicy) "[SELECTED] $policy" else policy,
                    fontSize = 12.sp
                )
            }
        }
        Text("Selected: $selectedPolicy")

        Text("confidence_threshold: 0.6")
        Text("max_tokens: 128")
        Text("temperature: 0.0")
        Text("num_queries: 2")

        Spacer(Modifier.height(8.dp))
        Text("--- Actions ---", fontSize = 16.sp)

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Load Dataset")
                val result = runCatching { DatasetLoader.load(context, selectedDataset) }
                datasetStatus = result.fold(
                    onSuccess = { "Loaded dataset rows: ${it.size}" },
                    onFailure = { "Dataset load failed: ${it.message}" }
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Load Dataset") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Select Local Model")
                modelPicker.launch(arrayOf("*/*"))
            },
            enabled = !isModelLoading,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (isModelLoading) "Loading Local Model..." else "Select Local GGUF Model") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Test Server")
                if (isTestingServer) return@Button
                isTestingServer = true
                serverStatus = "Testing server..."
                scope.launch {
                    val result = CloudModelServerClient.checkServer(
                        serverUrl = serverUrl,
                        apiKey = apiKey
                    )
                    serverStatus = if (result.success) {
                        "reachable health=${result.healthStatus ?: "N/A"} " +
                            "model=${result.modelId ?: "N/A"} status=${result.modelStatus ?: "N/A"} " +
                            "loaded=${result.modelLoaded ?: "N/A"} latency=${result.latencyMs}ms"
                    } else {
                        "failed error=${result.errorType ?: "UNKNOWN_ERROR"} " +
                            "message=${result.errorMessage ?: "N/A"} latency=${result.latencyMs}ms"
                    }
                    isTestingServer = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (isTestingServer) "Testing..." else "Test Server") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Save Config")
                configSummary = "policy=$selectedPolicy " +
                    "dataset=${selectedDataset.substringAfterLast("/")} " +
                    "rows=$loadedRows model=${DummyLocalEngine.currentModelName ?: "N/A"} " +
                    "serverUrl=${serverUrl.trim()} apiKeySet=${apiKey.isNotBlank()}"
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save Config") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Go to Batch Run")
                Log.d("DEBUG_SCREEN_CHANGE", "SETUP_TO_BATCH")
                onGoToBatchRun(selectedPolicy, selectedDataset, serverUrl.trim(), apiKey.trim())
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Go to Batch Run") }

        if (serverStatus.isNotEmpty()) {
            Text("Server: $serverStatus")
        }
        if (configSummary.isNotEmpty()) {
            Text("Config: $configSummary")
        }
    }
}
