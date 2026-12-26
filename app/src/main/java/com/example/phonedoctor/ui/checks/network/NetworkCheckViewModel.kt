package com.example.phonedoctor.ui.checks.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.diagnostics.network.GpsProgress
import com.example.phonedoctor.diagnostics.network.GpsTester
import com.example.phonedoctor.diagnostics.network.WifiReader
import com.example.phonedoctor.diagnostics.network.WifiSnapshot
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.lastTwo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.sqrt

data class NetworkUiState(
    val wifi: WifiSnapshot = WifiSnapshot(false),
    val wifiRunning: Boolean = false,
    val wifiProgress: Float = 0f,
    val gpsEnabled: Boolean = false,
    val hasGps: Boolean = true,
    val coldStart: Boolean = false,
    val gpsRunning: Boolean = false,
    val gps: GpsProgress? = null,
    val gpsMessage: String? = null,
    val wifiResults: LastTwo = LastTwo(),
    val gpsResults: LastTwo = LastTwo(),
)

@HiltViewModel
class NetworkCheckViewModel @Inject constructor(
    private val wifiReader: WifiReader,
    private val gpsTester: GpsTester,
    private val checks: CheckRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(NetworkUiState())
    val state: StateFlow<NetworkUiState> = _state.asStateFlow()
    private var gpsJob: Job? = null

    init {
        refresh()
        viewModelScope.launch { checks.lastTwo(CheckType.WIFI).collect { r -> _state.update { it.copy(wifiResults = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.GPS).collect { r -> _state.update { it.copy(gpsResults = r) } } }
    }

    fun refresh() = _state.update { it.copy(wifi = wifiReader.read(), gpsEnabled = gpsTester.isGpsEnabled(), hasGps = gpsTester.hasGps()) }
    fun setColdStart(v: Boolean) = _state.update { it.copy(coldStart = v) }

    /** Samples RSSI once a second for 10 s to measure level and stability. */
    fun runWifi() {
        if (_state.value.wifiRunning) return
        viewModelScope.launch {
            _state.update { it.copy(wifiRunning = true, wifiProgress = 0f) }
            val samples = mutableListOf<WifiSnapshot>()
            try {
                repeat(SAMPLES) { i ->
                    val w = wifiReader.read()
                    samples += w
                    _state.update { it.copy(wifi = w, wifiProgress = (i + 1f) / SAMPLES) }
                    delay(1_000)
                }
                val connected = samples.filter { it.connected && it.rssiDbm != null }
                if (connected.isEmpty()) {
                    checks.save(CheckType.WIFI, CheckStatus.SKIPPED, "Not connected to Wi-Fi", CheckMetrics())
                    return@launch
                }
                val rssis = connected.map { it.rssiDbm!!.toDouble() }
                val mean = rssis.average()
                val std = sqrt(rssis.map { (it - mean) * (it - mean) }.average())
                val last = connected.last()
                val status = when {
                    mean >= -67 -> CheckStatus.PASS
                    mean >= -80 -> CheckStatus.WARN
                    else -> CheckStatus.FAIL
                }
                checks.save(
                    CheckType.WIFI, status,
                    String.format(Locale.US, "%.0f dBm · %s · %s", mean, WifiReader.band(last.freqMhz), last.linkMbps?.let { "$it Mbps" } ?: "—"),
                    CheckMetrics(
                        values = mapOf(
                            "rssi_dbm" to mean,
                            "rssi_std" to std,
                            "link_mbps" to connected.mapNotNull { it.linkMbps?.toDouble() }.takeIf { it.isNotEmpty() }?.average(),
                            "freq_mhz" to last.freqMhz?.toDouble(),
                        ),
                        labels = buildMap {
                            put("Band", WifiReader.band(last.freqMhz))
                            last.standard?.let { put("Standard", it) }
                            if (last.txMbps != null || last.rxMbps != null) put("Tx / Rx link", "${last.txMbps ?: "—"} / ${last.rxMbps ?: "—"} Mbps")
                        },
                    ),
                    SAMPLES * 1000L,
                )
            } finally {
                _state.update { it.copy(wifiRunning = false) }
            }
        }
    }

    fun runGps() {
        if (gpsJob?.isActive == true) return
        if (!gpsTester.isGpsEnabled()) {
            _state.update { it.copy(gpsEnabled = false, gpsMessage = "Turn on Location first.") }
            return
        }
        gpsJob = viewModelScope.launch {
            val cold = _state.value.coldStart
            _state.update { it.copy(gpsRunning = true, gpsMessage = null, gps = null) }
            try {
                val r = gpsTester.run(cold) { p -> _state.update { it.copy(gps = p) } }
                val ttff = r.ttffMs?.div(1000.0)
                val status = when {
                    ttff == null -> CheckStatus.FAIL
                    ttff <= (if (cold) 60.0 else 30.0) && (r.bestAccuracyM ?: 99f) <= 15f -> CheckStatus.PASS
                    else -> CheckStatus.WARN
                }
                checks.save(
                    CheckType.GPS, status,
                    if (ttff == null) "No fix in 2 min (try outdoors)" else String.format(Locale.US, "Fix in %.1f s · ±%.0f m · %d sats", ttff, r.bestAccuracyM ?: Float.NaN, r.satellitesUsed),
                    CheckMetrics(
                        values = mapOf(
                            "ttff_s" to ttff,
                            "best_acc_m" to r.bestAccuracyM?.toDouble(),
                            "median_acc_m" to r.medianAccuracyM?.toDouble(),
                            "sats_used" to r.satellitesUsed.toDouble(),
                            "avg_cn0" to r.avgCn0,
                        ),
                        labels = mapOf(
                            "Start type" to if (cold) "Cold (assistance cleared)" else "Warm",
                            "Satellites visible" to "${r.satellitesVisible}",
                            "Constellations" to "${r.constellations}",
                        ),
                    ),
                    r.ttffMs,
                )
            } catch (e: SecurityException) {
                _state.update { it.copy(gpsMessage = "Location permission is needed.") }
            } finally {
                _state.update { it.copy(gpsRunning = false) }
            }
        }
    }

    fun cancelGps() {
        gpsJob?.cancel()
        _state.update { it.copy(gpsRunning = false, gpsMessage = "Cancelled") }
    }

    fun locationDenied() = _state.update { it.copy(gpsMessage = "Location permission is needed for the GPS test.") }

    companion object {
        const val SAMPLES = 10
    }
}
