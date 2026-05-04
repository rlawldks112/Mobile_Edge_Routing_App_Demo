package com.kimjiahn.llmexperimentdemo.monitor

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log

data class NetworkSnapshot(
    val networkType: String,
    val isMetered: Boolean?,
    val linkDownKbps: Int?,
    val linkUpKbps: Int?
)

object NetworkMonitor {
    fun readNetworkSnapshot(context: Context): NetworkSnapshot {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm == null) {
                Log.e("DEBUG_NETWORK_ERROR", "ConnectivityManager unavailable")
                return NetworkSnapshot(networkType = "UNKNOWN", isMetered = null, linkDownKbps = null, linkUpKbps = null)
            }

            val activeNetwork = cm.activeNetwork
            if (activeNetwork == null) {
                Log.d("DEBUG_NETWORK_SNAPSHOT", "No active network — type=NONE")
                return NetworkSnapshot(networkType = "NONE", isMetered = null, linkDownKbps = null, linkUpKbps = null)
            }

            val capabilities = cm.getNetworkCapabilities(activeNetwork)

            val networkType = when {
                capabilities == null -> "UNKNOWN"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
                else -> "UNKNOWN"
            }

            val isMetered: Boolean? = try { cm.isActiveNetworkMetered } catch (e: Exception) { null }
            val linkDownKbps: Int? = capabilities?.linkDownstreamBandwidthKbps
            val linkUpKbps: Int? = capabilities?.linkUpstreamBandwidthKbps

            val snapshot = NetworkSnapshot(
                networkType = networkType,
                isMetered = isMetered,
                linkDownKbps = linkDownKbps,
                linkUpKbps = linkUpKbps
            )

            Log.d(
                "DEBUG_NETWORK_SNAPSHOT",
                "type=$networkType isMetered=$isMetered " +
                "downKbps=$linkDownKbps upKbps=$linkUpKbps"
            )

            snapshot
        } catch (e: Exception) {
            Log.e("DEBUG_NETWORK_ERROR", "Failed to read network snapshot: ${e.message}", e)
            NetworkSnapshot(networkType = "UNKNOWN", isMetered = null, linkDownKbps = null, linkUpKbps = null)
        }
    }
}
