package com.netsense.rci.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.netsense.rci.battery.BatteryMonitor
import com.netsense.rci.battery.BatterySnapshot
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume

class PlatformLocationSource(private val context: Context) : LocationSource {
    @SuppressLint("MissingPermission")
    override suspend fun currentFix(): LocationFix? {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        val provider = when {
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return null
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            suspendCancellableCoroutine { cont ->
                lm.getCurrentLocation(
                    provider,
                    null,
                    Executors.newSingleThreadExecutor(),
                ) { loc: Location? ->
                    if (cont.isActive) {
                        cont.resume(loc?.let { LocationFix(it.latitude, it.longitude) })
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val loc = lm.getLastKnownLocation(provider)
            loc?.let { LocationFix(it.latitude, it.longitude) }
        }
    }
}

class PlatformRadioSource(private val context: Context) : RadioSource {
    private val radioObserver = RadioObserver(context)
    private val networkObserver = NetworkStateObserver(context)
    private val telephonyManager =
        context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    @Volatile
    private var latestSignal: SignalStrength? = null
    @Volatile
    private var lastTransport: String? = null
    @Volatile
    private var isOutOfService: Boolean = false
    private var callback31: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null

    override fun currentMeasurement(): RadioMeasurement =
        radioObserver.extractFromSignalStrength(latestSignal)

    override fun currentTransportType(): String =
        if (isOutOfService) "unknown" else networkObserver.currentTransportType()

    override fun register(listener: RadioEventListener) {
        val tm = telephonyManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(),
                TelephonyCallback.SignalStrengthsListener,
                TelephonyCallback.ServiceStateListener {
                override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                    latestSignal = signalStrength
                    listener.onSignalChanged()
                }

                override fun onServiceStateChanged(serviceState: ServiceState) {
                    handleServiceState(serviceState, listener)
                }
            }
            callback31 = cb
            tm.registerTelephonyCallback(Executors.newSingleThreadExecutor(), cb)
        } else {
            @Suppress("DEPRECATION")
            val legacy = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                    latestSignal = signalStrength
                    listener.onSignalChanged()
                }

                @Deprecated("Deprecated in Java")
                override fun onServiceStateChanged(serviceState: ServiceState?) {
                    if (serviceState != null) handleServiceState(serviceState, listener)
                }
            }
            legacyListener = legacy
            @Suppress("DEPRECATION")
            tm.listen(
                legacy,
                PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_SERVICE_STATE,
            )
        }
    }

    override fun unregister() {
        val tm = telephonyManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (callback31 as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
            callback31 = null
        } else {
            @Suppress("DEPRECATION")
            legacyListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
            legacyListener = null
        }
    }

    private fun handleServiceState(serviceState: ServiceState, listener: RadioEventListener) {
        if (serviceState.state == ServiceState.STATE_OUT_OF_SERVICE ||
            serviceState.state == ServiceState.STATE_EMERGENCY_ONLY
        ) {
            isOutOfService = true
            listener.onServiceLost(isNoService = serviceState.state == ServiceState.STATE_OUT_OF_SERVICE)
            return
        }
        isOutOfService = false
        val current = networkObserver.currentTransportType()
        val prev = lastTransport
        lastTransport = current
        if (prev != null && prev != current) {
            listener.onNetworkTransition()
        }
    }
}

class PlatformBatterySource(context: Context) : BatterySource {
    private val monitor = BatteryMonitor(context)
    override fun currentSnapshot(): BatterySnapshot = monitor.snapshot()
}
