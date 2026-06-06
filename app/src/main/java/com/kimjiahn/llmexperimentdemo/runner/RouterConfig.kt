package com.kimjiahn.llmexperimentdemo.runner

data class RouterConfig(
    val performanceBatteryThreshold: Float = 70f,
    val powerSavingBatteryThreshold: Float = 15f,

    val performanceMmluCloudQuestionLenThreshold: Int = 92,
    val performanceGsm8kCloudQuestionLenThreshold: Int = 367,
    val powerSavingGsm8kCloudQuestionLenThreshold: Int = 234
)
