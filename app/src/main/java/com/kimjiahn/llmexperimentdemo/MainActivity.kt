package com.kimjiahn.llmexperimentdemo

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.kimjiahn.llmexperimentdemo.data.DatasetLoader
import com.kimjiahn.llmexperimentdemo.inference.DummyLocalEngine
import com.kimjiahn.llmexperimentdemo.ui.AppScreen
import com.kimjiahn.llmexperimentdemo.ui.BatchRunScreen
import com.kimjiahn.llmexperimentdemo.ui.DatasetDashboardDemoScreen
import com.kimjiahn.llmexperimentdemo.ui.LiveQueryDemoScreen
import com.kimjiahn.llmexperimentdemo.ui.SetupScreen
import com.kimjiahn.llmexperimentdemo.ui.theme.LLMExperimentDemoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Log.d("DEBUG_STEP_10", "Step 10 started")

        enableEdgeToEdge()
        setContent {
            LLMExperimentDemoTheme {
                var currentScreen by remember { mutableStateOf(AppScreen.SETUP) }
                var selectedPolicy by remember { mutableStateOf("ALWAYS_EDGE") }
                var selectedDatasetPath by remember { mutableStateOf("datasets/gsm8k_test.jsonl") }
                var serverUrl by remember { mutableStateOf("") }
                var apiKey by remember { mutableStateOf("") }

                val items = remember(selectedDatasetPath) {
                    runCatching { DatasetLoader.load(this@MainActivity, selectedDatasetPath) }
                        .getOrElse {
                            Log.e("DEBUG_DATASET_ERROR", "Failed to load selected dataset: $selectedDatasetPath", it)
                            emptyList()
                        }
                }
                val loadedRows = items.size
                val firstItem = items.firstOrNull()
                val firstQueryId = firstItem?.queryId ?: "N/A"

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    when (currentScreen) {
                        AppScreen.SETUP -> SetupScreen(
                            context = this@MainActivity,
                            loadedRows = loadedRows,
                            selectedDatasetPath = selectedDatasetPath,
                            initialServerUrl = serverUrl,
                            initialApiKey = apiKey,
                            onDatasetSelected = { datasetPath ->
                                selectedDatasetPath = datasetPath
                            },
                            onGoToBatchRun = { policy, datasetPath, configuredServerUrl, configuredApiKey ->
                                selectedPolicy = policy
                                selectedDatasetPath = datasetPath
                                serverUrl = configuredServerUrl
                                apiKey = configuredApiKey
                                currentScreen = AppScreen.BATCH_RUN
                            },
                            onGoToLiveQueryDemo = { configuredServerUrl, configuredApiKey ->
                                serverUrl = configuredServerUrl
                                apiKey = configuredApiKey
                                currentScreen = AppScreen.LIVE_QUERY_DEMO
                            },
                            onGoToDatasetDashboardDemo = { datasetPath, configuredServerUrl, configuredApiKey ->
                                selectedPolicy = "BATTERY_RULE_ROUTER"
                                selectedDatasetPath = datasetPath
                                serverUrl = configuredServerUrl
                                apiKey = configuredApiKey
                                currentScreen = AppScreen.DATASET_DASHBOARD_DEMO
                            },
                            modifier = Modifier.padding(innerPadding)
                        )

                        AppScreen.BATCH_RUN -> BatchRunScreen(
                            context = this@MainActivity,
                            selectedPolicy = selectedPolicy,
                            selectedDatasetName = selectedDatasetPath.substringAfterLast("/"),
                            loadedRows = loadedRows,
                            firstQueryId = firstQueryId,
                            firstItem = firstItem,
                            items = items,
                            serverUrl = serverUrl,
                            apiKey = apiKey,
                            onBackToSetup = {
                                currentScreen = AppScreen.SETUP
                            },
                            modifier = Modifier.padding(innerPadding)
                        )

                        AppScreen.LIVE_QUERY_DEMO -> LiveQueryDemoScreen(
                            context = this@MainActivity,
                            serverUrl = serverUrl,
                            apiKey = apiKey,
                            onBackToSetup = {
                                currentScreen = AppScreen.SETUP
                            },
                            modifier = Modifier.padding(innerPadding)
                        )

                        AppScreen.DATASET_DASHBOARD_DEMO -> DatasetDashboardDemoScreen(
                            context = this@MainActivity,
                            items = items,
                            loadedRows = loadedRows,
                            selectedDatasetName = selectedDatasetPath.substringAfterLast("/"),
                            serverUrl = serverUrl,
                            apiKey = apiKey,
                            onBackToSetup = {
                                currentScreen = AppScreen.SETUP
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        DummyLocalEngine.destroy()
        super.onDestroy()
    }
}
