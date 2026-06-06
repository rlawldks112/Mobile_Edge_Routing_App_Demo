package com.kimjiahn.llmexperimentdemo.runner

data class LiveQueryDatasetDetection(
    val dataset: String,
    val reason: String
)

object LiveQueryDatasetDetector {
    fun detect(query: String): LiveQueryDatasetDetection {
        val q = query.lowercase()

        val hasMultipleChoice =
            Regex("""\b(a|b|c|d)\s*[\).:]""").containsMatchIn(q) ||
            q.contains("which of the following") ||
            q.contains("choose the best") ||
            q.contains("select the correct")

        val numberCount = Regex("""\d+""").findAll(q).count()
        val hasMathOperator = Regex("""[+\-*/=<>]""").containsMatchIn(q)
        val mathWords = listOf(
            "calculate", "solve", "total", "sum", "difference", "product",
            "each", "per", "left", "remaining", "altogether", "dollars",
            "cost", "price", "how many", "how much", "spent", "earned"
        )
        val mathWordHit = mathWords.any { q.contains(it) }

        val academicWords = listOf(
            "theory", "hypothesis", "principle", "analysis", "economic",
            "philosophy", "psychology", "biology", "chemical", "historical",
            "legal", "medical", "political", "sociology", "anthropology",
            "definition", "concept", "primarily", "indicates", "derived"
        )
        val academicHit = academicWords.any { q.contains(it) }

        return when {
            numberCount >= 2 && (mathWordHit || hasMathOperator) -> {
                LiveQueryDatasetDetection(
                    dataset = "gsm8k",
                    reason = "detected_math_word_problem"
                )
            }

            hasMultipleChoice && academicHit -> {
                LiveQueryDatasetDetection(
                    dataset = "mmlu",
                    reason = "detected_academic_multiple_choice"
                )
            }

            hasMultipleChoice -> {
                LiveQueryDatasetDetection(
                    dataset = "arc_easy",
                    reason = "detected_simple_multiple_choice"
                )
            }

            academicHit || query.length >= 160 -> {
                LiveQueryDatasetDetection(
                    dataset = "mmlu",
                    reason = "detected_academic_or_long_query"
                )
            }

            else -> {
                LiveQueryDatasetDetection(
                    dataset = "arc_easy",
                    reason = "default_simple_query_arc_easy"
                )
            }
        }
    }
}
