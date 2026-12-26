package com.example.phonedoctor.ui.checks.drain

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.data.repository.EventRepository
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.system.CpuLoadGenerator
import com.example.phonedoctor.diagnostics.system.SysfsBattery
import com.example.phonedoctor.domain.battery.CapacityTrend
import com.example.phonedoctor.domain.battery.DrainCalculator
import com.example.phonedoctor.domain.battery.DrainStats
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.lastTwo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

data class DrainUiState(
    val running: Boolean = false,
    val phase: String? = null,
    val progress: Float = 0f,
    val liveMa: Double? = null,
    val liveMv: Int? = null,
    val message: String? = null,
    val results: LastTwo = LastTwo(),
    val drain: DrainStats? = null,
    val predictionErrorMin: Double? = null,
    val predictionCount: Int = 0,
)

private data class LoadPoint(val drainMa: Double?, val mv: Int?)

@HiltViewModel
class DrainCheckViewModel @Inject constructor(
    private val sampler: BatterySampler,
    private val cpu: CpuLoadGenerator,
    private val checks: CheckRepository,
    private val settings: SettingsRepository,
    charging: ChargingRepository,
    events: EventRepository,
    clock: Clock,
) : ViewModel() {
    private val _state = MutableStateFlow(DrainUiState())
    val state: StateFlow<DrainUiState> = _state.asStateFlow()
    private var job: Job? = null
    private var capacityMah: Double? = null

    init {
        viewModelScope.launch {
            combine(
                checks.lastTwo(CheckType.DRAIN_LOAD),
                events.observeSince(clock.now() - 7 * 86_400_000L),
                charging.observeClosedSessions(),
            ) { r, ev, sessions -> Triple(r, ev, sessions) }.collect { (r, ev, sessions) ->
                val drain = DrainCalculator.compute(ev.map { it.toPowerEvent() })
                val withPrediction = sessions.filter { it.predictedFullAt != null && it.reachedFullAt != null }.takeLast(10)
                val err = withPrediction.map { abs(it.reachedFullAt!! - it.predictedFullAt!!) / 60_000.0 }.takeIf { it.isNotEmpty() }?.average()
                capacityMah = settings.current.designCapacityMah?.toDouble()
                    ?: CapacityTrend.summarize(sessions.mapNotNull { it.capacityEstimateMah }, null).currentMah
                _state.update { it.copy(results = r, drain = drain, predictionErrorMin = err, predictionCount = withPrediction.size) }
            }
        }
    }

    fun runLoadTest() {
        if (job?.isActive == true) return
        job = viewModelScope.launch(Dispatchers.Default) {
            val first = sampler.read(learn = false)
            if (first.isPlugged) {
                _state.update { it.copy(message = "Unplug the charger first: this test measures the battery under load.") }
                return@launch
            }
            if ((first.tempC ?: 0.0) >= 40.0) {
                _state.update { it.copy(message = "Battery is warm (${first.tempC} °C). Let it cool below 40 °C first.") }
                return@launch
            }
            _state.update { it.copy(running = true, message = null, progress = 0f) }
            val start = System.currentTimeMillis()
            try {
                val baseline = mutableListOf<LoadPoint>()
                sample(BASELINE_MS, "Measuring idle draw", 0f, 0.28f, baseline)
                val load = mutableListOf<LoadPoint>()
                var aborted = false
                val loadJob = launch {
                    cpu.run(LOAD_MS, windowMs = 1_000) { _, _ ->
                        val hot = (sampler.read(learn = false).tempC ?: 0.0) >= ABORT_TEMP_C
                        if (hot) aborted = true
                        !hot
                    }
                }
                sample(LOAD_MS, "Full CPU load", 0.28f, 0.86f, load) { !loadJob.isActive }
                loadJob.join()
                sample(RECOVERY_MS, "Recovering", 0.86f, 1f, mutableListOf())
                saveResult(baseline.drop(6), load.drop(load.size / 3), aborted, System.currentTimeMillis() - start)
            } finally {
                _state.update { it.copy(running = false, phase = null) }
            }
        }
    }

    private suspend fun sample(
        durationMs: Long, label: String, from: Float, to: Float,
        into: MutableList<LoadPoint>, stopWhen: () -> Boolean = { false },
    ) {
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < durationMs && !stopWhen()) {
            val r = sampler.read(learn = false)
            val mv = SysfsBattery.voltageMv() ?: r.voltageMv
            val drain = r.currentMa?.let { -it }
            into += LoadPoint(drain, mv)
            val frac = (System.currentTimeMillis() - t0).toFloat() / durationMs
            _state.update { it.copy(phase = label, progress = from + (to - from) * frac, liveMa = drain, liveMv = mv) }
            delay(500)
        }
    }

    private suspend fun saveResult(baseline: List<LoadPoint>, load: List<LoadPoint>, aborted: Boolean, durationMs: Long) {
        val baseMa = baseline.mapNotNull { it.drainMa }.takeIf { it.isNotEmpty() }?.average()
        val loadMa = load.mapNotNull { it.drainMa }.takeIf { it.isNotEmpty() }?.average()
        val baseMvs = baseline.mapNotNull { it.mv }
        val loadMvs = load.mapNotNull { it.mv }
        val baseMv = baseMvs.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
        val loadMv = loadMvs.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
        // Voltage only counts if it actually updated during the load phase (many phones update it rarely).
        val voltageLive = baseMv != null && (loadMvs.distinct().size > 1 || loadMvs.any { it != baseMv })
        val sag = if (voltageLive && loadMv != null && baseMv > loadMv) (baseMv - loadMv).toDouble() else null
        val dI = if (baseMa != null && loadMa != null) loadMa - baseMa else null
        val resistance = if (sag != null && dI != null && dI > 150) sag / dI * 1000.0 else null
        val loadPctH = loadMa?.let { ma -> capacityMah?.takeIf { it > 0 }?.let { ma / it * 100 } }

        val status = when {
            aborted -> CheckStatus.WARN
            resistance == null -> CheckStatus.INFO
            resistance >= 500 -> CheckStatus.WARN
            else -> CheckStatus.PASS
        }
        val summary = buildString {
            append("Load ${loadMa?.roundToInt() ?: "—"} mA")
            if (sag != null) append(String.format(Locale.US, " · sag %.0f mV", sag))
            if (resistance != null) append(String.format(Locale.US, " · %.0f mΩ", resistance))
            if (sag == null) append(" · voltage not live on this phone")
            if (aborted) append(" · stopped early (hot)")
        }
        checks.save(
            CheckType.DRAIN_LOAD, status, summary,
            CheckMetrics(
                values = mapOf(
                    "resistance_mohm" to resistance,
                    "sag_mv" to sag,
                    "baseline_ma" to baseMa,
                    "load_ma" to loadMa,
                    "load_drain_pct_h" to loadPctH,
                ),
                labels = buildMap {
                    put("Voltage source", if (SysfsBattery.voltageMv() != null) "Direct (sysfs)" else "System broadcast")
                    if (aborted) put("Stopped early", "Battery reached $ABORT_TEMP_C °C")
                },
            ),
            durationMs,
        )
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    companion object {
        const val BASELINE_MS = 15_000L
        const val LOAD_MS = 30_000L
        const val RECOVERY_MS = 8_000L
        const val ABORT_TEMP_C = 42.0
    }
}
