package com.gamespace.redmi14c

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** Reads only public, non-root device telemetry. */
internal class PerformanceMonitor(private val context: Context) {

    private var previousCpuTotal = 0L
    private var previousCpuIdle = 0L

    fun readSnapshot(): Snapshot {
        val memory = ActivityManager.MemoryInfo()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        activityManager.getMemoryInfo(memory)

        val totalRamMb = (memory.totalMem / MEBIBYTE).toInt().coerceAtLeast(0)
        val availableRamMb = (memory.availMem / MEBIBYTE).toInt().coerceIn(0, totalRamMb)
        val usedRamMb = (totalRamMb - availableRamMb).coerceAtLeast(0)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val rawTemperature = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val batteryTemperatureC = if (rawTemperature > 0) rawTemperature / 10f else null

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalStatusLabel(powerManager.currentThermalStatus)
        } else {
            "Không hỗ trợ trên Android này"
        }

        return Snapshot(
            usedRamMb = usedRamMb,
            totalRamMb = totalRamMb,
            cpuPercent = readCpuUsage(),
            batteryTemperatureC = batteryTemperatureC,
            thermalStatus = thermalStatus
        )
    }

    private fun readCpuUsage(): Int? {
        return try {
            val values = java.io.File("/proc/stat").bufferedReader().use { reader ->
                val firstLine = reader.readLine() ?: return null
                val parts = firstLine.trim().split(Regex("\\s+"))
                if (parts.size < 5 || parts[0] != "cpu") return null
                parts.drop(1).map { it.toLongOrNull() ?: return null }
            }
            if (values.size < 8) return null
            val idle = values[3] + values[4]
            val total = values.take(8).sum()
            val totalDelta = total - previousCpuTotal
            val idleDelta = idle - previousCpuIdle
            previousCpuTotal = total
            previousCpuIdle = idle
            if (totalDelta <= 0L || idleDelta < 0L) null
            else (((totalDelta - idleDelta).toDouble() / totalDelta.toDouble()) * 100.0)
                .toInt().coerceIn(0, 100)
        } catch (_: Exception) {
            null
        }
    }

    private fun thermalStatusLabel(status: Int): String = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> "Bình thường"
        PowerManager.THERMAL_STATUS_LIGHT -> "Ấm nhẹ"
        PowerManager.THERMAL_STATUS_MODERATE -> "Ấm"
        PowerManager.THERMAL_STATUS_SEVERE -> "Nóng"
        PowerManager.THERMAL_STATUS_CRITICAL,
        PowerManager.THERMAL_STATUS_EMERGENCY,
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Quá nóng"
        else -> "Chưa rõ"
    }

    data class Snapshot(
        val usedRamMb: Int,
        val totalRamMb: Int,
        val cpuPercent: Int?,
        val batteryTemperatureC: Float?,
        val thermalStatus: String
    )

    private companion object {
        const val MEBIBYTE = 1024L * 1024L
    }
}
