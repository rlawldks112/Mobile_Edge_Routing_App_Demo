package com.kimjiahn.llmexperimentdemo.runner

data class QueryFeatures(
    val score: Double,
    val charCount: Int,
    val wordCount: Int,
    val numberCount: Int,
    val hasMathSymbol: Boolean,
    val hasMultipleChoicePattern: Boolean
)

object QueryFeatureExtractor {
    fun extract(query: String): QueryFeatures {
        val charCount = query.length
        val wordCount = query
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .size

        val numberCount = Regex("\\d+").findAll(query).count()
        val hasMathSymbol = Regex("[+\\-*/=<>]").containsMatchIn(query)
        val hasMultipleChoicePattern =
            query.contains("A.") ||
            query.contains("B.") ||
            query.contains("C.") ||
            query.contains("D.")

        var score = 0.0
        score += (wordCount / 80.0).coerceAtMost(0.4)
        score += (numberCount * 0.08).coerceAtMost(0.25)
        if (hasMathSymbol) score += 0.2
        if (hasMultipleChoicePattern) score += 0.15

        return QueryFeatures(
            score = score.coerceIn(0.0, 1.0),
            charCount = charCount,
            wordCount = wordCount,
            numberCount = numberCount,
            hasMathSymbol = hasMathSymbol,
            hasMultipleChoicePattern = hasMultipleChoicePattern
        )
    }
}
