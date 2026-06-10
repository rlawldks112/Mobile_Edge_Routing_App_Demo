package com.kimjiahn.llmexperimentdemo.runner

data class LiveQueryDatasetDetection(
    val dataset: String,
    val reason: String
)

object LiveQueryDatasetDetector {
    fun detect(query: String): LiveQueryDatasetDetection {
        val q = query.lowercase()

        val hasOptionLines =
            Regex("""(?m)^\s*[a-d]\s*[\).:]\s+""").containsMatchIn(q)

        val hasMultipleChoice =
            hasOptionLines ||
                    q.contains("choices:") ||
                    q.contains("options:") ||
                    q.contains("return only one option") ||
                    q.contains("which of the following") ||
                    q.contains("choose the best") ||
                    q.contains("select the correct")

        val numberCount = Regex("""\d+""").findAll(q).count()
        val hasMathOperator = Regex("""[+\-*/=<>]""").containsMatchIn(q)

        val mathWords = listOf(
            "calculate", "solve", "total", "sum", "difference", "product",
            "each", "per", "left", "remaining", "altogether", "dollars",
            "cost", "price", "how many", "how much", "spent", "earned",
            "times", "percent", "average", "ratio"
        )
        val mathWordHit = mathWords.any { q.contains(it) }

        // GSM8K는 보통 open-ended math이므로, multiple-choice는 먼저 ARC/MMLU로 보낸다.
        if (!hasMultipleChoice && numberCount >= 2 && (mathWordHit || hasMathOperator)) {
            return LiveQueryDatasetDetection(
                dataset = "gsm8k",
                reason = "detected_open_ended_math_word_problem"
            )
        }

        if (hasMultipleChoice) {
            var mmluScore = 0
            var arcScore = 0

            val strongMmluWords = listOf(
                "according to", "moral", "ethical", "ordinary moral standards",
                "state prohibition", "public health", "philosophy", "rawls",
                "hobbes", "huemer", "law", "legal", "constitutional",
                "fiduciary", "jurisdiction", "medical", "patient", "diagnosis",
                "symptom", "treatment", "psychology", "defense mechanism",
                "cognitive", "economics", "macroeconomics", "audit",
                "accounting", "bayesian", "algorithm", "graph", "theorem",
                "protein", "enzyme", "molecule", "oxygen", "regression",
                "variance", "distribution"
            )

            val weakMmluWords = listOf(
                "theory", "hypothesis", "principle", "analysis",
                "definition", "concept", "primarily", "indicates", "derived",
                "most appropriate", "best describes", "must be true",
                "which statement", "which of these two scenarios"
            )

            val arcWords = listOf(
                "plant", "animal", "water", "soil", "rock", "sunlight",
                "weather", "ocean", "earth", "moon", "eclipse", "magnet",
                "food chain", "seed", "habitat", "survive", "student",
                "teacher", "classroom", "investigation", "measure changes"
            )

            if (strongMmluWords.any { q.contains(it) }) {
                mmluScore += 2
            }

            if (weakMmluWords.any { q.contains(it) }) {
                mmluScore += 1
            }

            if (arcWords.any { q.contains(it) }) {
                arcScore += 1
            }

            if (
                q.contains("true, true") ||
                q.contains("false, false") ||
                q.contains("wrong, wrong") ||
                q.contains("not wrong")
            ) {
                mmluScore += 2
            }

            if (Regex("""\b(i|ii|iii|iv)\b""").containsMatchIn(q)) {
                mmluScore += 1
            }

            if (query.length >= 450) {
                mmluScore += 2
            } else if (query.length >= 220) {
                mmluScore += 1
            }

            val optionTexts = extractOptionTexts(query)
            if (optionTexts.isNotEmpty()) {
                val wordCounts = optionTexts.map { option ->
                    option.trim()
                        .split(Regex("""\s+"""))
                        .filter { it.isNotBlank() }
                        .size
                }

                val avgChoiceWords = wordCounts.average()
                val rangeChoiceWords = wordCounts.maxOrNull()!! - wordCounts.minOrNull()!!

                // 보기가 길거나 uneven하면 MMLU 가능성 증가. 단독 결정 근거는 아니므로 +1만.
                if (avgChoiceWords >= 5.0 || rangeChoiceWords >= 5) {
                    mmluScore += 1
                }

                // S, Se, I, Ga 같은 짧은 symbolic choice는 MMLU 쪽.
                val symbolicChoiceCount = optionTexts.count { option ->
                    val trimmed = option.trim()
                    trimmed.length <= 4 || Regex("""^[A-Z][a-z]?$""").matches(trimmed)
                }

                if (symbolicChoiceCount >= 2) {
                    mmluScore += 2
                }
            }

            if (
                q.trim().startsWith("which of these") ||
                q.trim().startsWith("which best")
            ) {
                arcScore += 1
            }

            return if (mmluScore - arcScore >= 2) {
                LiveQueryDatasetDetection(
                    dataset = "mmlu",
                    reason = "detected_mmlu_score_${mmluScore}_arc_${arcScore}"
                )
            } else {
                LiveQueryDatasetDetection(
                    dataset = "arc_easy",
                    reason = "detected_arc_easy_score_${arcScore}_mmlu_${mmluScore}"
                )
            }
        }

        val fallbackMmluWords = listOf(
            "according to", "moral", "ethical", "philosophy",
            "law", "legal", "medical", "psychology", "economics",
            "algorithm", "theory", "principle", "definition"
        )

        return if (fallbackMmluWords.any { q.contains(it) } || query.length >= 180) {
            LiveQueryDatasetDetection(
                dataset = "mmlu",
                reason = "detected_academic_or_long_query"
            )
        } else {
            LiveQueryDatasetDetection(
                dataset = "arc_easy",
                reason = "default_simple_query_arc_easy"
            )
        }
    }

    private fun extractOptionTexts(query: String): List<String> {
        return Regex("""(?m)^\s*[A-Da-d]\s*[\).:]\s*(.+)$""")
            .findAll(query)
            .map { it.groupValues[1] }
            .toList()
    }
}