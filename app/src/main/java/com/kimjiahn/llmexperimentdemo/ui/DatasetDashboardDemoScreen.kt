package com.kimjiahn.llmexperimentdemo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DatasetDashboardDemoScreen(
    loadedRows: Int,
    selectedDatasetName: String,
    onBackToSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Dataset Dashboard Demo", fontSize = 20.sp)
        Text("Dataset: $selectedDatasetName")
        Text("Loaded rows: $loadedRows")
        Text("This screen will run the full loaded dataset without stopping.")
        Text("Flow: 100 queries -> router decision per query -> dashboard update -> final CSV export")

        Button(
            onClick = onBackToSetup,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back to Setup")
        }
    }
}
