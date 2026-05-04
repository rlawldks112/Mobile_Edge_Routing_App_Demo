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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kimjiahn.llmexperimentdemo.data.DatasetLoader

private val POLICIES = listOf("ALWAYS_LOCAL", "ALWAYS_EDGE", "ALWAYS_HYBRID")

@Composable
fun SetupScreen(
    context: Context,
    loadedRows: Int,
    onGoToBatchRun: (policy: String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        Log.d("DEBUG_SETUP_SCREEN_READY", "SetupScreen ready")
    }

    var selectedPolicy by remember { mutableStateOf(POLICIES[0]) }
    var datasetStatus by remember { mutableStateOf("Loaded dataset rows: $loadedRows") }
    var serverStatus by remember { mutableStateOf("") }
    var configSummary by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Debug header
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
        Text("server_url: http://192.168.0.2:8000")
        Text("dataset_selection: test.jsonl")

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
                val result = runCatching { DatasetLoader.load(context, "datasets/test.jsonl") }
                datasetStatus = result.fold(
                    onSuccess = { "Loaded dataset rows: ${it.size}" },
                    onFailure = { "Dataset load failed: ${it.message}" }
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Load Dataset") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Test Server")
                serverStatus = "Server test skipped in Step 3"
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Test Server") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Save Config")
                configSummary = "policy=$selectedPolicy dataset=test.jsonl numQueries=2"
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save Config") }

        Button(
            onClick = {
                Log.d("DEBUG_BUTTON_CLICK", "Go to Batch Run")
                Log.d("DEBUG_SCREEN_CHANGE", "SETUP_TO_BATCH")
                onGoToBatchRun(selectedPolicy)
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