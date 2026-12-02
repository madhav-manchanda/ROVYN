package com.rovyn.car.platform

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Health values. A null field means "unavailable on this device/OS"; it is never fabricated. */
data class DeviceHealth(
    val batteryPercent: Int?,
    val charging: Boolean?,
    val gpsEnabled: Boolean?,
    val lastFixMillis: Long?,
    val storageFreeBytes: Long?,
    val temperatureCelsius: Double?
)

/** Collects device health through supported Android APIs only. */
class HealthMonitor(private val context: Context) {
    private val _lastFix = MutableStateFlow<Long?>(null)
    val lastFix: StateFlow<Long?> = _lastFix.asStateFlow()

    fun recordFix(timeMillis: Long) {
        _lastFix.value = timeMillis
    }

    fun snapshot(): DeviceHealth {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val lm = context.getSystemService(LocationManager::class.java)
        val gps = lm?.let { LocationManagerCompat.isLocationEnabled(it) }
        val stat = runCatching {
            android.os.StatFs(context.filesDir.absolutePath).availableBytes
        }.getOrNull()
        return DeviceHealth(
            batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            charging = if (status >= 0) {
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            } else null,
            gpsEnabled = gps,
            lastFixMillis = _lastFix.value,
            storageFreeBytes = stat,
            temperatureCelsius = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0 else null
        )
    }
}
