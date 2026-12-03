package com.netsense.rci.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

data class BatterySnapshot(
    val levelPct: Int,
    val isCharging: Boolean,
    val isPowerSaveMode: Boolean,
)

/**
 * Reads local device battery and power-saver state to constrain adaptive sampling.
 */
class BatteryMonitor(private val context: Context) {
    fun snapshot(): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale) else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = powerManager?.isPowerSaveMode == true

        return BatterySnapshot(
            levelPct = pct.coerceIn(0, 100),
            isCharging = charging,
            isPowerSaveMode = powerSave,
        )
    }
}
