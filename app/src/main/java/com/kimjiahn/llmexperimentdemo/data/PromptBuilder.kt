package com.kimjiahn.llmexperimentdemo.data

object PromptBuilder {
    fun build(item: DatasetItem): String = when {
        item.taskType == "math" || item.dataset == "gsm8k" -> buildGsm8kPrompt(item)
        item.taskType == "multiple_choice" || item.dataset == "mmlu" -> buildMmluPrompt(item)
        else -> buildDefaultPrompt(item)
    }

    private fun buildGsm8kPrompt(item: DatasetItem): String =
        "You are solving a grade-school math problem.\n" +
        "Return only the final numeric answer.\n\n" +
        "Question:\n${item.question}\n\n" +
        "Final answer:"

    private fun buildMmluPrompt(item: DatasetItem): String {
        val labels = listOf("A", "B", "C", "D")
        val choicesText = item.choices
            ?.mapIndexed { index, choice ->
                val trimmed = choice.trim()
                if (trimmed.matches(Regex("""^[A-Da-d][.)]\s+.*"""))) {
                    trimmed
                } else {
                    "${labels.getOrElse(index) { "Option ${index + 1}" }}. $trimmed"
                }
            }
            ?.joinToString("\n")
            ?: ""
        return "Answer the following multiple-choice question.\n" +
               "Return only one option: A, B, C, or D.\n\n" +
               "Question:\n${item.question}\n\n" +
               "Choices:\n$choicesText\n\n" +
               "Answer:"
    }

    private fun buildDefaultPrompt(item: DatasetItem): String =
        "Answer the following question.\n\n" +
        "Question:\n${item.question}\n\n" +
        "Answer:"
}
