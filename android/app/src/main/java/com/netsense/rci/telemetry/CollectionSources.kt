package com.netsense.rci.telemetry

import com.netsense.rci.battery.BatterySnapshot

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
)

interface LocationSource {
    suspend fun currentFix(): LocationFix?
}

interface RadioEventListener {
    fun onSignalChanged()
    fun onNetworkTransition()
    fun onServiceLost(isNoService: Boolean)
}

interface RadioSource {
    fun currentMeasurement(): RadioMeasurement
    fun currentTransportType(): String
    fun register(listener: RadioEventListener)
    fun unregister()
}

interface BatterySource {
    fun currentSnapshot(): BatterySnapshot
}

enum class SamplingStrategy {
    ADAPTIVE,
    FIXED_INTERVAL,
}
