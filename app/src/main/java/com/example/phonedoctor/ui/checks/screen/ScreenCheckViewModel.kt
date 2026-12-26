package com.example.phonedoctor.ui.checks.screen

import android.hardware.Sensor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.diagnostics.sensors.SensorRunner
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.lastTwo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

data class TouchResult(val coveragePct: Double, val maxPointers: Int, val durationS: Double)

data class ScreenUiState(
    val noDeadPixels: Boolean? = null,
    val uniform: Boolean? = null,
    val colorsShown: Boolean = false,
    val sensorsRunning: Boolean = false,
    val sensorPhase: String? = null,
    val sensorMessage: String? = null,
    val available: Map<String, Boolean> = emptyMap(),
    val display: LastTwo = LastTwo(),
    val touch: LastTwo = LastTwo(),
    val sensors: LastTwo = LastTwo(),
)

@HiltViewModel
class ScreenCheckViewModel @Inject constructor(
    private val sensorRunner: SensorRunner,
    private val checks: CheckRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(
        ScreenUiState(
            available = linkedMapOf(
                "Accelerometer" to sensorRunner.has(Sensor.TYPE_ACCELEROMETER),
                "Gyroscope" to sensorRunner.has(Sensor.TYPE_GYROSCOPE),
                "Magnetometer" to sensorRunner.has(Sensor.TYPE_MAGNETIC_FIELD),
                "Proximity" to sensorRunner.has(Sensor.TYPE_PROXIMITY),
                "Light" to sensorRunner.has(Sensor.TYPE_LIGHT),
                "Barometer" to sensorRunner.has(Sensor.TYPE_PRESSURE),
            ),
        ),
    )
    val state: StateFlow<ScreenUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { checks.lastTwo(CheckType.DISPLAY).collect { r -> _state.update { it.copy(display = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.TOUCH).collect { r -> _state.update { it.copy(touch = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.SENSORS).collect { r -> _state.update { it.copy(sensors = r) } } }
    }

    // ---- Display ----
    fun colorsFinished() = _state.update { it.copy(colorsShown = true) }
    fun answerDeadPixels(none: Boolean) = _state.update { it.copy(noDeadPixels = none) }
    fun answerUniform(yes: Boolean) = _state.update { it.copy(uniform = yes) }

    fun saveDisplay() = viewModelScope.launch {
        val s = _state.value
        val passed = listOf(s.noDeadPixels == true, s.uniform == true).count { it }
        val status = when (passed) { 2 -> CheckStatus.PASS; 1 -> CheckStatus.WARN; else -> CheckStatus.FAIL }
        checks.save(
            CheckType.DISPLAY, status,
            when {
                passed == 2 -> "No dead pixels, even colour"
                s.noDeadPixels == false -> "Dead or stuck pixels reported"
                else -> "Uneven colour / burn-in reported"
            },
            CheckMetrics(
                values = mapOf("score" to passed * 50.0),
                labels = mapOf(
                    "Dead/stuck pixels" to if (s.noDeadPixels == true) "None seen" else "Seen",
                    "Gray uniformity" to if (s.uniform == true) "Even" else "Banding / burn-in",
                ),
            ),
        )
        _state.update { it.copy(noDeadPixels = null, uniform = null, colorsShown = false) }
    }

    // ---- Touch ----
    fun saveTouch(r: TouchResult) = viewModelScope.launch {
        val status = when {
            r.coveragePct >= 99.9 -> CheckStatus.PASS
            r.coveragePct >= 95 -> CheckStatus.WARN
            else -> CheckStatus.FAIL
        }
        checks.save(
            CheckType.TOUCH, status,
            String.format(Locale.US, "%.0f%% of grid covered · up to %d fingers", r.coveragePct, r.maxPointers),
            CheckMetrics(values = mapOf("coverage_pct" to r.coveragePct, "max_pointers" to r.maxPointers.toDouble(), "duration_s" to r.durationS)),
            (r.durationS * 1000).toLong(),
        )
    }

    // ---- Sensors ----
    fun runSensors() {
        if (_state.value.sensorsRunning) return
        viewModelScope.launch {
            _state.update { it.copy(sensorsRunning = true, sensorMessage = null) }
            try {
                for (i in 3 downTo 1) {
                    _state.update { it.copy(sensorPhase = "Lay the phone flat on a table… $i") }
                    delay(1_000)
                }
                _state.update { it.copy(sensorPhase = "Measuring at rest. Don't touch the phone.") }
                val (accel, gyro, mag) = coroutineScope {
                    val a = async { sensorRunner.sampleMotion(Sensor.TYPE_ACCELEROMETER, 5_000) }
                    val g = async { sensorRunner.sampleMotion(Sensor.TYPE_GYROSCOPE, 5_000) }
                    val m = async { sensorRunner.sampleMotion(Sensor.TYPE_MAGNETIC_FIELD, 5_000) }
                    Triple(a.await(), g.await(), m.await())
                }
                _state.update { it.copy(sensorPhase = "Now cover the top of the screen with your hand, then uncover it.") }
                val (prox, light) = coroutineScope {
                    val p = async { sensorRunner.watchRange(Sensor.TYPE_PROXIMITY, 8_000) }
                    val l = async { sensorRunner.watchRange(Sensor.TYPE_LIGHT, 8_000) }
                    p.await() to l.await()
                }

                val outcomes = linkedMapOf<String, Boolean>()
                val labels = linkedMapOf<String, String>()
                accel?.let {
                    val err = abs(it.magnitudeMean - 9.81)
                    outcomes["Accelerometer"] = err < 0.6 && it.noise < 0.15
                    labels["Accelerometer"] = String.format(Locale.US, "|g| %.2f m/s², noise %.3f", it.magnitudeMean, it.noise)
                }
                gyro?.let {
                    val bias = it.axes.maxOf { a -> abs(a.mean) }
                    outcomes["Gyroscope"] = bias < 0.05 && it.noise < 0.05
                    labels["Gyroscope"] = String.format(Locale.US, "bias %.3f rad/s", bias)
                }
                mag?.let {
                    outcomes["Magnetometer"] = it.magnitudeMean in 15.0..90.0
                    labels["Magnetometer"] = String.format(Locale.US, "%.1f µT", it.magnitudeMean)
                }
                prox?.let { (mn, mx) ->
                    outcomes["Proximity"] = mx > mn
                    labels["Proximity"] = if (mx > mn) "Reacted to cover" else "No change seen"
                }
                light?.let { (mn, mx) ->
                    outcomes["Light"] = mx > 1f && mn < mx * 0.5f
                    labels["Light"] = String.format(Locale.US, "%.0f → %.0f lux", mx, mn)
                }
                if (outcomes.isEmpty()) {
                    checks.save(CheckType.SENSORS, CheckStatus.SKIPPED, "No sensors found", CheckMetrics())
                    return@launch
                }
                val passed = outcomes.values.count { it }
                val status = when {
                    passed == outcomes.size -> CheckStatus.PASS
                    passed * 2 >= outcomes.size -> CheckStatus.WARN
                    else -> CheckStatus.FAIL
                }
                val failed = outcomes.filterValues { !it }.keys
                checks.save(
                    CheckType.SENSORS, status,
                    if (failed.isEmpty()) "All ${outcomes.size} sensors OK" else "Check: ${failed.joinToString()}",
                    CheckMetrics(
                        values = mapOf(
                            "score" to passed * 100.0 / outcomes.size,
                            "accel_noise" to accel?.noise,
                            "accel_mag_err" to accel?.let { abs(it.magnitudeMean - 9.81) },
                            "gyro_bias" to gyro?.axes?.maxOf { abs(it.mean) },
                            "mag_field_ut" to mag?.magnitudeMean,
                        ),
                        labels = labels,
                    ),
                    16_000,
                )
            } finally {
                _state.update { it.copy(sensorsRunning = false, sensorPhase = null) }
            }
        }
    }
}
