package com.kimjiahn.llmexperimentdemo.data

import android.content.Context
import android.util.Log
import org.json.JSONObject

object DatasetLoader {
    fun load(context: Context, path: String): List<DatasetItem> {
        return try {
            val items = context.assets.open(path).bufferedReader().useLines { lines ->
                lines
                    .filter { it.isNotBlank() }
                    .mapNotNull { line -> parseRow(line) }
                    .toList()
            }
            Log.d("DEBUG_DATASET_LOADED", "rows=${items.size} firstQueryId=${items.firstOrNull()?.queryId}")
            items
        } catch (e: Exception) {
            Log.e("DEBUG_DATASET_ERROR", "Failed to load dataset: ${e.message}", e)
            throw e
        }
    }

    private fun parseRow(line: String): DatasetItem? {
        return try {
            val json = JSONObject(line)
            DatasetItem(
                queryId = json.getString("query_id"),
                dataset = json.getString("dataset"),
                question = json.getString("question"),
                choices = if (json.isNull("choices")) null else {
                    val arr = json.getJSONArray("choices")
                    List(arr.length()) { arr.getString(it) }
                },
                goldAnswer = json.getString("gold_answer"),
                taskType = json.getString("task_type")
            )
        } catch (e: Exception) {
            Log.e("DEBUG_DATASET_PARSE_ERROR", "Failed to parse row: ${e.message} | line=$line")
            null
        }
    }
}