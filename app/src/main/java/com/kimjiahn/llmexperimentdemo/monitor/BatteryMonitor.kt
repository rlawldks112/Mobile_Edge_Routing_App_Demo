package com.kimjiahn.llmexperimentdemo.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.util.Log

object BatteryMonitor {
    fun readBatterySnapshot(context: Context): DeviceStateSnapshot {
        val timestampMs = System.currentTimeMillis()
        return try {
            val intent: Intent? = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )

            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val batteryPercent = if (level >= 0 && scale > 0) level.toFloat() / scale * 100f else null

            val voltageRaw = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            val batteryVoltageMv = if (voltageRaw > 0) voltageRaw else null

            val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            val batteryTemperatureC = if (tempRaw >= 0) tempRaw / 10f else null

            val statusRaw = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging: Boolean? = when (statusRaw) {
                BatteryManager.BATTERY_STATUS_CHARGING,
                BatteryManager.BATTERY_STATUS_FULL -> true
                BatteryManager.BATTERY_STATUS_DISCHARGING,
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
                else -> null
            }

            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val currentRaw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            val batteryCurrentUa = if (currentRaw != Int.MIN_VALUE) currentRaw else null

            val counterRaw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE
            val batteryChargeCounterUah = if (counterRaw != Int.MIN_VALUE && counterRaw >= 0) counterRaw else null

            val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.currentThermalStatus
            } else null

            if (batteryPercent == null) {
                Log.d("DEBUG_BATTERY_UNAVAILABLE", "batteryPercent unavailable level=$level scale=$scale")
            }
            if (batteryCurrentUa == null) {
                Log.d("DEBUG_BATTERY_UNAVAILABLE", "batteryCurrentUa unavailable currentRaw=$currentRaw")
            }

            val snapshot = DeviceStateSnapshot(
                timestampMs = timestampMs,
                batteryPercent = batteryPercent,
                batteryVoltageMv = batteryVoltageMv,
                batteryCurrentUa = batteryCurrentUa,
                batteryChargeCounterUah = batteryChargeCounterUah,
                batteryTemperatureC = batteryTemperatureC,
                isCharging = isCharging,
                thermalStatus = thermalStatus,
                networkType = "UNKNOWN",
                isMetered = null,
                linkDownKbps = null,
                linkUpKbps = null,
                rxBytes = null,
                txBytes = null
            )

            Log.d(
                "DEBUG_BATTERY_SNAPSHOT",
                "percent=${snapshot.batteryPercent} voltage=${snapshot.batteryVoltageMv}mV " +
                "temp=${snapshot.batteryTemperatureC}C current=${snapshot.batteryCurrentUa}uA " +
                "chargeCounter=${snapshot.batteryChargeCounterUah}uAh " +
                "isCharging=${snapshot.isCharging} thermal=${snapshot.thermalStatus} " +
                "ts=${snapshot.timestampMs}"
            )

            snapshot
        } catch (e: Exception) {
            Log.e("DEBUG_BATTERY_ERROR", "Failed to read battery snapshot: ${e.message}", e)
            DeviceStateSnapshot(
                timestampMs = timestampMs,
                batteryPercent = null,
                batteryVoltageMv = null,
                batteryCurrentUa = null,
                batteryChargeCounterUah = null,
                batteryTemperatureC = null,
                isCharging = null,
                thermalStatus = null,
                networkType = "UNKNOWN",
                isMetered = null,
                linkDownKbps = null,
                linkUpKbps = null,
                rxBytes = null,
                txBytes = null
            )
        }
    }

    fun readFullDeviceSnapshot(context: Context): DeviceStateSnapshot {
        val battery = readBatterySnapshot(context)
        val network = NetworkMonitor.readNetworkSnapshot(context)
        val (rxBytes, txBytes) = TrafficMonitor.readTrafficSnapshot()

        val full = battery.copy(
            networkType = network.networkType,
            isMetered = network.isMetered,
            linkDownKbps = network.linkDownKbps,
            linkUpKbps = network.linkUpKbps,
            rxBytes = rxBytes,
            txBytes = txBytes
        )

        Log.d(
            "DEBUG_DEVICE_SNAPSHOT",
            "battery=${full.batteryPercent}% network=${full.networkType} " +
            "isMetered=${full.isMetered} downKbps=${full.linkDownKbps} upKbps=${full.linkUpKbps} " +
            "rxBytes=${full.rxBytes} txBytes=${full.txBytes} ts=${full.timestampMs}"
        )

        return full
    }
}