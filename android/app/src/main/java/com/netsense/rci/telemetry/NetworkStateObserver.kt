package com.netsense.rci.telemetry

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Observes active transport type (wifi vs cellular) without emitting handover instability
 * for Wi-Fi <-> cellular switches.
 */
class NetworkStateObserver(private val context: Context) {
    fun currentTransportType(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "unknown"
        val network = cm.activeNetwork ?: return "unknown"
        val caps = cm.getNetworkCapabilities(network) ?: return "unknown"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4g"
            else -> "unknown"
        }
    }
}
