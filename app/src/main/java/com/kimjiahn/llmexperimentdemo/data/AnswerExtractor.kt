package com.kimjiahn.llmexperimentdemo.data

import android.util.Log
import kotlin.math.abs

data class AnswerExtractionResult(
    val extractedAnswer: String?,
    val isCorrect: Boolean
)

object AnswerExtractor {

    fun evaluate(item: DatasetItem, responseText: String?): AnswerExtractionResult {
        return try {
            when {
                item.taskType == "math" || item.dataset == "gsm8k" ->
                    evaluateMath(item, responseText)
                item.taskType == "multiple_choice" || item.dataset == "mmlu" ->
                    evaluateMultipleChoice(item, responseText)
                else ->
                    evaluateDefault(item, responseText)
            }
        } catch (e: Exception) {
            Log.e("DEBUG_ANSWER_EXTRACTOR_ERROR", "Error during evaluation: ${e.message}", e)
            AnswerExtractionResult(extractedAnswer = null, isCorrect = false)
        }
    }

    private fun evaluateMath(item: DatasetItem, responseText: String?): AnswerExtractionResult {
        if (responseText == null) return AnswerExtractionResult(null, false)
        // Match numbers including commas (e.g. 1,234), decimals, and negatives
        val numbers = Regex("""-?[\d,]+(?:\.\d+)?""")
            .findAll(responseText)
            .map { it.value.replace(",", "") }
            .filter { it.matches(Regex("""-?\d+(?:\.\d+)?""")) }
            .toList()
        val lastNumber = numbers.lastOrNull()
            ?: return AnswerExtractionResult(null, false)
        val extractedValue = lastNumber.toDoubleOrNull()
            ?: return AnswerExtractionResult(lastNumber, false)
        val goldCleaned = item.goldAnswer.replace(",", "").trim()
        val goldValue = goldCleaned.toDoubleOrNull()
            ?: return AnswerExtractionResult(lastNumber, false)
        val isCorrect = abs(extractedValue - goldValue) < 1e-3
        return AnswerExtractionResult(lastNumber, isCorrect)
    }

    private fun evaluateMultipleChoice(item: DatasetItem, responseText: String?): AnswerExtractionResult {
        if (responseText == null) return AnswerExtractionResult(null, false)
        val upper = responseText.uppercase()
        // Prefer "ANSWER: A" pattern
        val extracted = Regex("""ANSWER:\s*([A-D])""").find(upper)?.groupValues?.get(1)
            ?: Regex("""\b([A-D])\b""").find(upper)?.groupValues?.get(1)
            ?: return AnswerExtractionResult(null, false)
        val isCorrect = extracted.equals(item.goldAnswer.trim(), ignoreCase = true)
        return AnswerExtractionResult(extracted, isCorrect)
    }

    private fun evaluateDefault(item: DatasetItem, responseText: String?): AnswerExtractionResult {
        if (responseText == null) return AnswerExtractionResult(null, false)
        val extracted = responseText.trim().ifEmpty { return AnswerExtractionResult(null, false) }
        val isCorrect = extracted == item.goldAnswer.trim()
        return AnswerExtractionResult(extracted, isCorrect)
    }
}
