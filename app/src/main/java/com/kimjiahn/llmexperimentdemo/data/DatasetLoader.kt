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
            val choices = parseChoices(json)
            val dataset = when {
                json.has("dataset") -> json.getString("dataset")
                choices != null -> "mmlu"
                else -> "gsm8k"
            }
            val taskType = when {
                json.has("task_type") -> json.getString("task_type")
                choices != null -> "multiple_choice"
                else -> "math"
            }
            DatasetItem(
                queryId = json.optString("query_id", json.optString("id")),
                dataset = dataset,
                question = json.getString("question"),
                choices = choices,
                goldAnswer = parseGoldAnswer(json, dataset),
                taskType = taskType
            )
        } catch (e: Exception) {
            Log.e("DEBUG_DATASET_PARSE_ERROR", "Failed to parse row: ${e.message} | line=$line")
            null
        }
    }

    private fun parseChoices(json: JSONObject): List<String>? {
        if (!json.has("choices") || json.isNull("choices")) return null
        val arr = json.getJSONArray("choices")
        return List(arr.length()) { arr.getString(it) }
    }

    private fun parseGoldAnswer(json: JSONObject, dataset: String): String {
        if (json.has("gold_answer")) return json.getString("gold_answer")

        val answer = json.getString("answer")
        return if (dataset == "gsm8k") {
            Regex("""####\s*(-?[\d,]+(?:\.\d+)?)""")
                .find(answer)
                ?.groupValues
                ?.get(1)
                ?.replace(",", "")
                ?: answer.trim()
        } else {
            answer.trim()
        }
    }
}
