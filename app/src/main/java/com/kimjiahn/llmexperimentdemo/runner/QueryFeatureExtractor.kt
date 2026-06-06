package com.kimjiahn.llmexperimentdemo.runner

data class QueryFeatures(
    val questionText: String,
    val questionLen: Int
)

object QueryFeatureExtractor {
    fun extract(prompt: String): QueryFeatures {
        val questionText = extractQuestionText(prompt)
        return QueryFeatures(
            questionText = questionText,
            questionLen = questionText.length
        )
    }

    fun extractQuestionText(prompt: String): String {
        var text = prompt.replace("\r\n", "\n")

        if (text.contains("Question:")) {
            text = text.substringAfter("Question:")
        }
        if (text.contains("Choices:")) {
            text = text.substringBefore("Choices:")
        }
        if (text.contains("Final answer:")) {
            text = text.substringBefore("Final answer:")
        }
        if (text.contains("Answer:")) {
            text = text.substringBefore("Answer:")
        }

        return text.trim()
    }
}
