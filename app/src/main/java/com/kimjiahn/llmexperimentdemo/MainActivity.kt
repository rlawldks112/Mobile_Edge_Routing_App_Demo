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
import com.kimjiahn.llmexperimentdemo.ui.AppScreen
import com.kimjiahn.llmexperimentdemo.ui.BatchRunScreen
import com.kimjiahn.llmexperimentdemo.ui.SetupScreen
import com.kimjiahn.llmexperimentdemo.ui.theme.LLMExperimentDemoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Log.d("DEBUG_STEP_10", "Step 10 started")

        val datasetResult = runCatching { DatasetLoader.load(this, "datasets/test.jsonl") }
        val items = datasetResult.getOrNull()
        val loadedRows = items?.size ?: 0
        val firstItem = items?.firstOrNull()
        val firstQueryId = firstItem?.queryId ?: "N/A"

        enableEdgeToEdge()
        setContent {
            LLMExperimentDemoTheme {
                var currentScreen by remember { mutableStateOf(AppScreen.SETUP) }
                var selectedPolicy by remember { mutableStateOf("ALWAYS_LOCAL") }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    when (currentScreen) {
                        AppScreen.SETUP -> SetupScreen(
                            context = this@MainActivity,
                            loadedRows = loadedRows,
                            onGoToBatchRun = { policy ->
                                selectedPolicy = policy
                                currentScreen = AppScreen.BATCH_RUN
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                        AppScreen.BATCH_RUN -> BatchRunScreen(
                            context = this@MainActivity,
                            selectedPolicy = selectedPolicy,
                            loadedRows = loadedRows,
                            firstQueryId = firstQueryId,
                            firstItem = firstItem,
                            items = items ?: emptyList(),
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
}
