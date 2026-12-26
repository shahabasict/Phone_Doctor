package com.example.phonedoctor.diagnostics.network

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class WifiSnapshot(
    val connected: Boolean,
    val rssiDbm: Int? = null,
    val linkMbps: Int? = null,
    val txMbps: Int? = null,
    val rxMbps: Int? = null,
    val freqMhz: Int? = null,
    val standard: String? = null,
)

/** Reads the current Wi-Fi link. No SSID/BSSID is read or stored. */
class WifiReader @Inject constructor(@ApplicationContext private val context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val wm = context.applicationContext.getSystemService(WifiManager::class.java)

    @Suppress("DEPRECATION")
    fun read(): WifiSnapshot {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return WifiSnapshot(false)
        val info: WifiInfo = (if (Build.VERSION.SDK_INT >= 29) caps.transportInfo as? WifiInfo else null)
            ?: wm.connectionInfo ?: return WifiSnapshot(true)
        return WifiSnapshot(
            connected = true,
            rssiDbm = info.rssi.takeIf { it in -126..-1 },
            linkMbps = info.linkSpeed.takeIf { it > 0 },
            txMbps = if (Build.VERSION.SDK_INT >= 29) info.txLinkSpeedMbps.takeIf { it > 0 } else null,
            rxMbps = if (Build.VERSION.SDK_INT >= 29) info.rxLinkSpeedMbps.takeIf { it > 0 } else null,
            freqMhz = info.frequency.takeIf { it > 0 },
            standard = if (Build.VERSION.SDK_INT >= 30) standardName(info.wifiStandard) else null,
        )
    }

    companion object {
        fun band(freqMhz: Int?): String = when (freqMhz) {
            null -> "—"
            in 2400..2500 -> "2.4 GHz"
            in 4900..5900 -> "5 GHz"
            in 5925..7125 -> "6 GHz"
            else -> "$freqMhz MHz"
        }

        fun standardName(v: Int): String? = when (v) {
            1 -> "Legacy (a/b/g)"
            4 -> "Wi-Fi 4 (n)"
            5 -> "Wi-Fi 5 (ac)"
            6 -> "Wi-Fi 6 (ax)"
            7 -> "WiGig (ad)"
            8 -> "Wi-Fi 7 (be)"
            else -> null
        }
    }
}

data class GpsProgress(
    val elapsedMs: Long,
    val satellitesVisible: Int,
    val satellitesUsed: Int,
    val avgCn0: Double?,
    val hasFix: Boolean,
    val accuracyM: Float?,
    val ttffMs: Long?,
)

data class GpsResult(
    val ttffMs: Long?,
    val bestAccuracyM: Float?,
    val medianAccuracyM: Float?,
    val satellitesVisible: Int,
    val satellitesUsed: Int,
    val avgCn0: Double?,
    val constellations: Int,
    val coldStart: Boolean,
)

/**
 * Measures time-to-first-fix with the raw GPS provider (no Google Play Services, works offline).
 * Coordinates are never stored: only timing, accuracy and satellite statistics.
 */
class GpsTester @Inject constructor(@ApplicationContext private val context: Context) {
    private val lm = context.getSystemService(LocationManager::class.java)

    fun isGpsEnabled(): Boolean = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    fun hasGps(): Boolean = lm.allProviders.contains(LocationManager.GPS_PROVIDER)

    @SuppressLint("MissingPermission") // the screen requests ACCESS_FINE_LOCATION first
    suspend fun run(
        coldStart: Boolean,
        timeoutMs: Long = 120_000,
        settleMs: Long = 15_000,
        onProgress: (GpsProgress) -> Unit,
    ): GpsResult = withContext(Dispatchers.Main) {
        if (coldStart) runCatching { lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "delete_aiding_data", null) }
        val start = SystemClock.elapsedRealtime()
        var firstFixAt: Long? = null
        val accuracies = mutableListOf<Float>()
        var visible = 0
        var used = 0
        var cn0: Double? = null
        var constellations = 0

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (firstFixAt == null) firstFixAt = SystemClock.elapsedRealtime()
                if (location.hasAccuracy()) accuracies += location.accuracy
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        val statusCallback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                visible = status.satelliteCount
                val usedIdx = (0 until status.satelliteCount).filter { status.usedInFix(it) }
                used = usedIdx.size
                cn0 = usedIdx.map { status.getCn0DbHz(it).toDouble() }.takeIf { it.isNotEmpty() }?.average()
                constellations = (0 until status.satelliteCount).map { status.getConstellationType(it) }.distinct().size
            }
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            if (Build.VERSION.SDK_INT >= 30) {
                lm.registerGnssStatusCallback(ContextCompat.getMainExecutor(context), statusCallback)
            } else {
                @Suppress("DEPRECATION")
                lm.registerGnssStatusCallback(statusCallback, Handler(Looper.getMainLooper()))
            }
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val elapsed = now - start
                onProgress(GpsProgress(elapsed, visible, used, cn0, firstFixAt != null, accuracies.lastOrNull(), firstFixAt?.minus(start)))
                val fix = firstFixAt
                if (fix == null && elapsed >= timeoutMs) break
                if (fix != null && now - fix >= settleMs) break
                delay(500)
            }
        } finally {
            lm.removeUpdates(listener)
            lm.unregisterGnssStatusCallback(statusCallback)
        }
        val sortedAcc = accuracies.sorted()
        GpsResult(
            ttffMs = firstFixAt?.minus(start),
            bestAccuracyM = sortedAcc.firstOrNull(),
            medianAccuracyM = sortedAcc.getOrNull(sortedAcc.size / 2),
            satellitesVisible = visible,
            satellitesUsed = used,
            avgCn0 = cn0,
            constellations = constellations,
            coldStart = coldStart,
        )
    }
}
