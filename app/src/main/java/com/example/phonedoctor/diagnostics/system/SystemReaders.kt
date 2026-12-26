package com.example.phonedoctor.diagnostics.system

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

data class StorageInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedPct: Double get() = if (totalBytes > 0) (totalBytes - freeBytes) * 100.0 / totalBytes else 0.0
}

data class MemorySnapshot(val totalBytes: Long, val availBytes: Long, val thresholdBytes: Long, val lowMemory: Boolean) {
    val availPct: Double get() = if (totalBytes > 0) availBytes * 100.0 / totalBytes else 0.0
}

/** Cheap one-shot reads of storage, memory and thermal state. */
class SystemReaders @Inject constructor(@ApplicationContext private val context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val activity = context.getSystemService(ActivityManager::class.java)

    fun storage(): StorageInfo {
        val fs = StatFs(Environment.getDataDirectory().path)
        return StorageInfo(fs.totalBytes, fs.availableBytes)
    }

    fun memory(): MemorySnapshot {
        val mi = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(mi)
        return MemorySnapshot(mi.totalMem, mi.availMem, mi.threshold, mi.lowMemory)
    }

    /** PowerManager.THERMAL_STATUS_* (0 = none … 6 = shutdown), null below Android 10. */
    fun thermalStatus(): Int? = if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else null

    /**
     * Fraction of the throttling threshold (1.0 = throttling starts), null when unsupported.
     * Android rate-limits this call; do not call it more than about once every 10 s.
     */
    fun thermalHeadroom(): Float? =
        if (Build.VERSION.SDK_INT >= 30) power.getThermalHeadroom(10).takeIf { !it.isNaN() } else null

    fun cpuCores(): Int = Runtime.getRuntime().availableProcessors()
}
