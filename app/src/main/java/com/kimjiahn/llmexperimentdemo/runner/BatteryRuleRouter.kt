package com.kimjiahn.llmexperimentdemo.runner

enum class BatteryRuleName {
    HIGH_BATTERY_RULE,
    MID_BATTERY_RULE,
    LOW_BATTERY_RULE
}

enum class RouterTarget {
    CLOUD,
    EDGE
}

data class RouterDecision(
    val ruleName: BatteryRuleName,
    val target: RouterTarget,
    val featureScore: Double,
    val featureThreshold: Double,
    val batteryPercent: Float?,
    val networkGood: Boolean,
    val networkLatencyMs: Long?,
    val reason: String
)

object BatteryRuleRouter {
    fun decide(
        batteryPercent: Float?,
        queryFeatures: QueryFeatures,
        networkLatencyMs: Long?,
        config: RouterConfig = RouterConfig()
    ): RouterDecision {
        val battery = batteryPercent ?: 50f
        val networkGood = networkLatencyMs == null || networkLatencyMs < config.goodNetworkLatencyMs

        val ruleName: BatteryRuleName
        val featureThreshold: Double

        if (battery >= config.highBatteryThreshold) {
            ruleName = BatteryRuleName.HIGH_BATTERY_RULE
            featureThreshold = config.highBatteryCloudFeatureThreshold
        } else if (battery >= config.lowBatteryThreshold) {
            ruleName = BatteryRuleName.MID_BATTERY_RULE
            featureThreshold = config.midBatteryCloudFeatureThreshold
        } else {
            ruleName = BatteryRuleName.LOW_BATTERY_RULE
            featureThreshold = config.lowBatteryCloudFeatureThreshold
        }

        val target = if (queryFeatures.score >= featureThreshold && networkGood) {
            RouterTarget.CLOUD
        } else {
            RouterTarget.EDGE
        }

        val reason = buildString {
            append("battery=$battery% -> $ruleName; ")
            append("feature=${"%.2f".format(queryFeatures.score)} ")
            append("threshold=${"%.2f".format(featureThreshold)}; ")
            append("networkGood=$networkGood; ")
            append("selected=$target")
        }

        return RouterDecision(
            ruleName = ruleName,
            target = target,
            featureScore = queryFeatures.score,
            featureThreshold = featureThreshold,
            batteryPercent = batteryPercent,
            networkGood = networkGood,
            networkLatencyMs = networkLatencyMs,
            reason = reason
        )
    }
}
