package com.kimjiahn.llmexperimentdemo.runner

data class RouterConfig(
    val highBatteryThreshold: Float = 70f,
    val lowBatteryThreshold: Float = 30f,

    val highBatteryCloudFeatureThreshold: Double = 0.75,
    val midBatteryCloudFeatureThreshold: Double = 0.60,
    val lowBatteryCloudFeatureThreshold: Double = 0.90,

    val goodNetworkLatencyMs: Long = 1000L
)
