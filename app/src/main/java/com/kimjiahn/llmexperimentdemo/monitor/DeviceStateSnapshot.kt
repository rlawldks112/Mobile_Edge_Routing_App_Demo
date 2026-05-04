package com.kimjiahn.llmexperimentdemo.monitor

data class DeviceStateSnapshot(
    val timestampMs: Long,
    val batteryPercent: Float?,
    val batteryVoltageMv: Int?,
    val batteryCurrentUa: Int?,
    val batteryChargeCounterUah: Int?,
    val batteryTemperatureC: Float?,
    val isCharging: Boolean?,
    val thermalStatus: Int?,
    val networkType: String,
    val isMetered: Boolean?,
    val linkDownKbps: Int?,
    val linkUpKbps: Int?,
    val rxBytes: Long?,
    val txBytes: Long?
)