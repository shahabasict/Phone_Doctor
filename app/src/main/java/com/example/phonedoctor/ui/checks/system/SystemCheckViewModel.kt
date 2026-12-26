package com.example.phonedoctor.ui.checks.system

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.system.CpuLoadGenerator
import com.example.phonedoctor.diagnostics.system.MemorySnapshot
import com.example.phonedoctor.diagnostics.system.StorageBenchmark
import com.example.phonedoctor.diagnostics.system.StorageInfo
import com.example.phonedoctor.diagnostics.system.SystemReaders
import com.example.phonedoctor.domain.checks.CheckDefinitions
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.lastTwo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.max

data class SystemUiState(
    val storage: StorageInfo? = null,
    val memory: MemorySnapshot? = null,
    val thermalStatus: Int? = null,
    val headroom: Float? = null,
    val cores: Int = 0,
    val benchRunning: Boolean = false,
    val benchStage: String? = null,
    val benchProgress: Float = 0f,
    val benchMessage: String? = null,
    val thermalRunning: Boolean = false,
    val thermalProgress: Float = 0f,
    val thermalLive: String? = null,
    val thermalMessage: String? = null,
    val storageResults: LastTwo = LastTwo(),
    val thermalResults: LastTwo = LastTwo(),
)

@HiltViewModel
class SystemCheckViewModel @Inject constructor(
    private val system: SystemReaders,
    private val bench: StorageBenchmark,
    private val cpu: CpuLoadGenerator,
    private val sampler: BatterySampler,
    private val checks: CheckRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(SystemUiState())
    val state: StateFlow<SystemUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { checks.lastTwo(CheckType.STORAGE).collect { r -> _state.update { it.copy(storageResults = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.THERMAL).collect { r -> _state.update { it.copy(thermalResults = r) } } }
    }

    fun refresh() = _state.update {
        it.copy(storage = system.storage(), memory = system.memory(), thermalStatus = system.thermalStatus(), headroom = system.thermalHeadroom(), cores = system.cpuCores())
    }

    fun runStorage() {
        if (_state.value.benchRunning) return
        viewModelScope.launch {
            _state.update { it.copy(benchRunning = true, benchMessage = null, benchProgress = 0f) }
            val t0 = System.currentTimeMillis()
            try {
                val r = bench.run { stage, f -> _state.update { it.copy(benchStage = stage, benchProgress = f) } }
                val storage = system.storage()
                val mem = system.memory()
                val status = when {
                    storage.usedPct >= 95 -> CheckStatus.WARN
                    r.seqWriteMBps < 50 -> CheckStatus.WARN
                    else -> CheckStatus.PASS
                }
                checks.save(
                    CheckType.STORAGE, status,
                    String.format(Locale.US, "Write %.0f MB/s · read %.0f MB/s · %.0f%% used", r.seqWriteMBps, r.seqReadMBps, storage.usedPct),
                    CheckMetrics(
                        values = mapOf(
                            "seq_write_mbps" to r.seqWriteMBps,
                            "seq_read_mbps" to r.seqReadMBps,
                            "rand_write_iops" to r.randWriteIops,
                            "rand_read_iops" to r.randReadIops,
                            "storage_used_pct" to storage.usedPct,
                            "ram_avail_pct" to mem.availPct,
                        ),
                        labels = mapOf(
                            "Test file" to "${r.fileMb} MB (deleted)",
                            "RAM" to String.format(Locale.US, "%.1f of %.1f GB free", mem.availBytes / 1e9, mem.totalBytes / 1e9),
                        ),
                    ),
                    System.currentTimeMillis() - t0,
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(benchMessage = "Benchmark failed: ${e.message}") }
            } finally {
                _state.update { it.copy(benchRunning = false, benchStage = null) }
                refresh()
            }
        }
    }

    fun runThermal() {
        if (_state.value.thermalRunning) return
        viewModelScope.launch(Dispatchers.Default) {
            val start = sampler.read(learn = false)
            val startTemp = start.tempC
            if ((startTemp ?: 0.0) >= START_LIMIT_C) {
                _state.update { it.copy(thermalMessage = "Battery is ${startTemp} °C. Let it cool below $START_LIMIT_C °C first.") }
                return@launch
            }
            _state.update { it.copy(thermalRunning = true, thermalMessage = null, thermalProgress = 0f) }
            var peak = startTemp
            var maxStatus = system.thermalStatus()
            var aborted = false
            var lastHeadroomAt = 0L
            var minHeadroom: Float? = null
            val t0 = System.currentTimeMillis()
            try {
                val windows = cpu.run(DURATION_MS, windowMs = WINDOW_MS) { idx, ops ->
                    val r = sampler.read(learn = false)
                    val status = system.thermalStatus()
                    if (r.tempC != null) peak = max(peak ?: r.tempC, r.tempC)
                    if (status != null) maxStatus = max(maxStatus ?: status, status)
                    val now = System.currentTimeMillis()
                    if (now - lastHeadroomAt >= 10_000) {
                        lastHeadroomAt = now
                        system.thermalHeadroom()?.let { h -> minHeadroom = minHeadroom?.let { m -> maxOf(m, h) } ?: h }
                    }
                    _state.update {
                        it.copy(
                            thermalProgress = (idx + 1f) * WINDOW_MS / DURATION_MS,
                            thermalLive = String.format(Locale.US, "%.1f °C · status %s · %.0f M ops/s", r.tempC ?: Double.NaN, CheckDefinitions.thermalStatusLabel(status), ops / 1e6),
                        )
                    }
                    val tooHot = (r.tempC ?: 0.0) >= ABORT_C || (status ?: 0) >= 3
                    if (tooHot) aborted = true
                    !tooHot
                }
                val first = windows.firstOrNull()
                val lastAvg = windows.takeLast(2).takeIf { it.isNotEmpty() }?.average()
                val drop = if (first != null && lastAvg != null && first > 0) ((first - lastAvg) / first * 100).coerceAtLeast(0.0) else null
                val rise = if (peak != null && startTemp != null) peak!! - startTemp else null
                val status = when {
                    aborted -> CheckStatus.WARN
                    (rise ?: 0.0) >= 8 || (drop ?: 0.0) >= 35 -> CheckStatus.WARN
                    else -> CheckStatus.PASS
                }
                checks.save(
                    CheckType.THERMAL, status,
                    String.format(Locale.US, "+%.1f °C · CPU slowdown %.0f%%%s", rise ?: 0.0, drop ?: 0.0, if (aborted) " · stopped (hot)" else ""),
                    CheckMetrics(
                        values = mapOf(
                            "temp_rise_c" to rise,
                            "peak_temp_c" to peak,
                            "throughput_drop_pct" to drop,
                            "max_thermal_status" to maxStatus?.toDouble(),
                        ),
                        labels = buildMap {
                            put("Max thermal status", CheckDefinitions.thermalStatusLabel(maxStatus))
                            minHeadroom?.let { put("Thermal headroom (peak)", String.format(Locale.US, "%.2f (1.0 = throttling)", it)) }
                            put("Charging during test", if (start.isPlugged) "Yes" else "No")
                        },
                    ),
                    System.currentTimeMillis() - t0,
                )
            } finally {
                _state.update { it.copy(thermalRunning = false, thermalLive = null) }
                refresh()
            }
        }
    }

    companion object {
        const val DURATION_MS = 45_000L
        const val WINDOW_MS = 5_000L
        const val START_LIMIT_C = 40.0
        const val ABORT_C = 42.0
    }
}
