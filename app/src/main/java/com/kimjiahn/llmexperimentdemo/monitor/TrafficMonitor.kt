package com.kimjiahn.llmexperimentdemo.monitor

import android.net.TrafficStats
import android.os.Process
import android.util.Log

object TrafficMonitor {
    fun readTrafficSnapshot(): Pair<Long?, Long?> {
        return try {
            val uid = Process.myUid()
            val unsupported = TrafficStats.UNSUPPORTED.toLong()

            val rxRaw = TrafficStats.getUidRxBytes(uid)
            val txRaw = TrafficStats.getUidTxBytes(uid)

            val rxBytes: Long? = if (rxRaw == unsupported) {
                Log.d("DEBUG_TRAFFIC_UNAVAILABLE", "rxBytes unsupported for uid=$uid")
                null
            } else rxRaw

            val txBytes: Long? = if (txRaw == unsupported) {
                Log.d("DEBUG_TRAFFIC_UNAVAILABLE", "txBytes unsupported for uid=$uid")
                null
            } else txRaw

            Log.d("DEBUG_TRAFFIC_SNAPSHOT", "uid=$uid rxBytes=$rxBytes txBytes=$txBytes")

            Pair(rxBytes, txBytes)
        } catch (e: Exception) {
            Log.e("DEBUG_TRAFFIC_UNAVAILABLE", "Failed to read traffic: ${e.message}", e)
            Pair(null, null)
        }
    }
}
