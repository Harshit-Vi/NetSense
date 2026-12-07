package com.netsense.rci.telemetry

import android.content.Context
import android.provider.Settings
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.SignalStrength
import android.telephony.TelephonyManager

data class RadioMeasurement(
    val signalDbm: Double?,
    val rsrp: Int?,
    val rssi: Int?,
    val sinr: Int?,
    val isRadioIntentionallyDisabled: Boolean,
)

/**
 * Extracts supported radio measurements without inventing missing values.
 * Guards against emitting no_service/network_loss when airplane mode is on or SIM is absent.
 */
class RadioObserver(private val context: Context) {
    fun isRadioIntentionallyDisabled(): Boolean {
        val airplaneModeOn = Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.AIRPLANE_MODE_ON,
            0,
        ) != 0
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val simAbsent = tm?.simState == TelephonyManager.SIM_STATE_ABSENT
        return airplaneModeOn || simAbsent
    }

    fun extractFromSignalStrength(signalStrength: SignalStrength?): RadioMeasurement {
        val disabled = isRadioIntentionallyDisabled()
        if (signalStrength == null || disabled) {
            return RadioMeasurement(null, null, null, null, disabled)
        }

        val lte = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            signalStrength.getCellSignalStrengths(CellSignalStrengthLte::class.java).firstOrNull()
        } else {
            null
        }
        val nr = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            signalStrength.getCellSignalStrengths(CellSignalStrengthNr::class.java).firstOrNull()
        } else {
            null
        }

        val rsrp = nr?.ssRsrp?.takeIf { it in -140..-40 }
            ?: lte?.rsrp?.takeIf { it in -140..-40 }
        val sinr = nr?.ssSinr?.takeIf { it in -30..50 }
            ?: lte?.rssnr?.takeIf { it in -30..50 }
        val rssi = lte?.rssi?.takeIf { it in -140..0 }
        val signalDbm = (rsrp ?: rssi)?.toDouble()

        return RadioMeasurement(
            signalDbm = signalDbm,
            rsrp = rsrp,
            rssi = rssi,
            sinr = sinr,
            isRadioIntentionallyDisabled = false,
        )
    }
}
