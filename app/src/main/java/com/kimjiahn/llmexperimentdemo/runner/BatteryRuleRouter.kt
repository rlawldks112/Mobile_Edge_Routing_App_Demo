package com.kimjiahn.llmexperimentdemo.runner

enum class RouterMode {
    PERFORMANCE,
    BALANCED,
    POWER_SAVING
}

enum class RouterTarget {
    CLOUD,
    EDGE
}

data class RouterDecision(
    val mode: RouterMode,
    val target: RouterTarget,
    val questionLen: Int,
    val appliedThreshold: Int?,
    val batteryPercent: Float?,
    val normalizedDataset: String,
    val reason: String
)

object BatteryRuleRouter {
    fun decide(
        batteryPercent: Float?,
        dataset: String,
        queryFeatures: QueryFeatures,
        config: RouterConfig = RouterConfig()
    ): RouterDecision {
        val battery = batteryPercent ?: 50f
        val mode = selectModeByBattery(battery, config)
        val normalizedDataset = normalizeDatasetName(dataset)
        val questionLen = queryFeatures.questionLen

        return routeBackend(
            mode = mode,
            normalizedDataset = normalizedDataset,
            questionLen = questionLen,
            batteryPercent = batteryPercent,
            config = config
        )
    }

    private fun selectModeByBattery(
        battery: Float,
        config: RouterConfig
    ): RouterMode {
        return when {
            battery >= config.performanceBatteryThreshold -> RouterMode.PERFORMANCE
            battery < config.powerSavingBatteryThreshold -> RouterMode.POWER_SAVING
            else -> RouterMode.BALANCED
        }
    }

    private fun routeBackend(
        mode: RouterMode,
        normalizedDataset: String,
        questionLen: Int,
        batteryPercent: Float?,
        config: RouterConfig
    ): RouterDecision {
        return when (mode) {
            RouterMode.PERFORMANCE -> routePerformance(
                normalizedDataset = normalizedDataset,
                questionLen = questionLen,
                batteryPercent = batteryPercent,
                config = config
            )

            RouterMode.BALANCED -> routeBalanced(
                normalizedDataset = normalizedDataset,
                questionLen = questionLen,
                batteryPercent = batteryPercent
            )

            RouterMode.POWER_SAVING -> routePowerSaving(
                normalizedDataset = normalizedDataset,
                questionLen = questionLen,
                batteryPercent = batteryPercent,
                config = config
            )
        }
    }

    private fun routePerformance(
        normalizedDataset: String,
        questionLen: Int,
        batteryPercent: Float?,
        config: RouterConfig
    ): RouterDecision {
        return when (normalizedDataset) {
            "arc_easy", "arc_easy_100", "arc_easy_test" -> {
                makeDecision(
                    mode = RouterMode.PERFORMANCE,
                    target = RouterTarget.EDGE,
                    questionLen = questionLen,
                    appliedThreshold = null,
                    batteryPercent = batteryPercent,
                    normalizedDataset = normalizedDataset,
                    reason = "performance_arc_easy_always_edge"
                )
            }

            "mmlu", "mmlu_100", "mmlu_test" -> {
                val threshold = config.performanceMmluCloudQuestionLenThreshold
                if (questionLen < threshold) {
                    makeDecision(
                        mode = RouterMode.PERFORMANCE,
                        target = RouterTarget.CLOUD,
                        questionLen = questionLen,
                        appliedThreshold = threshold,
                        batteryPercent = batteryPercent,
                        normalizedDataset = normalizedDataset,
                        reason = "performance_mmlu_question_len_lt_$threshold"
                    )
                } else {
                    makeDecision(
                        mode = RouterMode.PERFORMANCE,
                        target = RouterTarget.EDGE,
                        questionLen = questionLen,
                        appliedThreshold = threshold,
                        batteryPercent = batteryPercent,
                        normalizedDataset = normalizedDataset,
                        reason = "performance_mmlu_question_len_ge_$threshold"
                    )
                }
            }

            "gsm8k", "gsm8k_100", "gsm8k_test" -> {
                val threshold = config.performanceGsm8kCloudQuestionLenThreshold
                if (questionLen < threshold) {
                    makeDecision(
                        mode = RouterMode.PERFORMANCE,
                        target = RouterTarget.CLOUD,
                        questionLen = questionLen,
                        appliedThreshold = threshold,
                        batteryPercent = batteryPercent,
                        normalizedDataset = normalizedDataset,
                        reason = "performance_gsm8k_question_len_lt_$threshold"
                    )
                } else {
                    makeDecision(
                        mode = RouterMode.PERFORMANCE,
                        target = RouterTarget.EDGE,
                        questionLen = questionLen,
                        appliedThreshold = threshold,
                        batteryPercent = batteryPercent,
                        normalizedDataset = normalizedDataset,
                        reason = "performance_gsm8k_question_len_ge_$threshold"
                    )
                }
            }

            else -> makeDecision(
                mode = RouterMode.PERFORMANCE,
                target = RouterTarget.EDGE,
                questionLen = questionLen,
                appliedThreshold = null,
                batteryPercent = batteryPercent,
                normalizedDataset = normalizedDataset,
                reason = "performance_unknown_dataset_default_edge"
            )
        }
    }

    private fun routeBalanced(
        normalizedDataset: String,
        questionLen: Int,
        batteryPercent: Float?
    ): RouterDecision {
        return when (normalizedDataset) {
            "gsm8k", "gsm8k_100", "gsm8k_test" -> makeDecision(
                mode = RouterMode.BALANCED,
                target = RouterTarget.CLOUD,
                questionLen = questionLen,
                appliedThreshold = null,
                batteryPercent = batteryPercent,
                normalizedDataset = normalizedDataset,
                reason = "balanced_gsm8k_always_cloud"
            )

            "arc_easy", "arc_easy_100", "arc_easy_test",
            "mmlu", "mmlu_100", "mmlu_test" -> makeDecision(
                mode = RouterMode.BALANCED,
                target = RouterTarget.EDGE,
                questionLen = questionLen,
                appliedThreshold = null,
                batteryPercent = batteryPercent,
                normalizedDataset = normalizedDataset,
                reason = "balanced_arc_mmlu_always_edge"
            )

            else -> makeDecision(
                mode = RouterMode.BALANCED,
                target = RouterTarget.EDGE,
                questionLen = questionLen,
                appliedThreshold = null,
                batteryPercent = batteryPercent,
                normalizedDataset = normalizedDataset,
                reason = "balanced_unknown_dataset_default_edge"
            )
        }
    }

    private fun routePowerSaving(
        normalizedDataset: String,
        questionLen: Int,
        batteryPercent: Float?,
        config: RouterConfig
    ): RouterDecision {
        return when (normalizedDataset) {
            "gsm8k", "gsm8k_100", "gsm8k_test" -> {
                val threshold = config.powerSavingGsm8kCloudQuestionLenThreshold
                if (questionLen >= threshold) {
                    makeDecision(
                        mode = RouterMode.POWER_SAVING,
                        target = RouterTarget.CLOUD,
                        questionLen = questionLen,
                        appliedThreshold = threshold,
                        batteryPercent = batteryPercent,
                        normalizedDataset = normalizedDataset,
                        reason = "power_saving_gsm8k_question_len_ge_$threshold"
                    )
                } else {
                    makeDecision(
                        mode = RouterMode.POWER_SAVING,
                        target = RouterTarget.EDGE,
                        questionLen = questionLen,
                        appliedThreshold = threshold,
                        batteryPercent = batteryPercent,
                        normalizedDataset = normalizedDataset,
                        reason = "power_saving_gsm8k_question_len_lt_$threshold"
                    )
                }
            }

            "arc_easy", "arc_easy_100", "arc_easy_test",
            "mmlu", "mmlu_100", "mmlu_test" -> makeDecision(
                mode = RouterMode.POWER_SAVING,
                target = RouterTarget.EDGE,
                questionLen = questionLen,
                appliedThreshold = null,
                batteryPercent = batteryPercent,
                normalizedDataset = normalizedDataset,
                reason = "power_saving_arc_mmlu_always_edge"
            )

            else -> makeDecision(
                mode = RouterMode.POWER_SAVING,
                target = RouterTarget.EDGE,
                questionLen = questionLen,
                appliedThreshold = null,
                batteryPercent = batteryPercent,
                normalizedDataset = normalizedDataset,
                reason = "power_saving_unknown_dataset_default_edge"
            )
        }
    }

    private fun makeDecision(
        mode: RouterMode,
        target: RouterTarget,
        questionLen: Int,
        appliedThreshold: Int?,
        batteryPercent: Float?,
        normalizedDataset: String,
        reason: String
    ): RouterDecision {
        return RouterDecision(
            mode = mode,
            target = target,
            questionLen = questionLen,
            appliedThreshold = appliedThreshold,
            batteryPercent = batteryPercent,
            normalizedDataset = normalizedDataset,
            reason = reason
        )
    }

    fun normalizeDatasetName(dataset: String): String {
        return dataset
            .lowercase()
            .replace("-", "_")
            .replace(" ", "_")
            .removeSuffix(".jsonl")
            .trim()
    }
}
