package com.example.phonedoctor.diagnostics.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.sqrt

data class AxisStats(val mean: Double, val std: Double)

data class MotionResult(
    val name: String,
    val samples: Int,
    val axes: List<AxisStats>,
    val magnitudeMean: Double,
    val rateHz: Double,
) {
    /** Worst per-axis standard deviation: the resting noise. */
    val noise: Double get() = axes.maxOfOrNull { it.std } ?: 0.0
}

/** Short, foreground-only sensor sampling. Listeners are always unregistered afterwards. */
class SensorRunner @Inject constructor(@ApplicationContext context: Context) {
    private val sm = context.getSystemService(SensorManager::class.java)

    fun has(type: Int): Boolean = sm.getDefaultSensor(type) != null
    fun name(type: Int): String? = sm.getDefaultSensor(type)?.let { "${it.name} (${it.vendor})" }

    /** Samples a 3-axis sensor while the phone rests. */
    suspend fun sampleMotion(type: Int, durationMs: Long): MotionResult? {
        val sensor = sm.getDefaultSensor(type) ?: return null
        val values = mutableListOf<FloatArray>()
        collect(sensor, durationMs) { values += it.values.copyOf(3) }
        if (values.isEmpty()) return null
        val axes = (0 until 3).map { a ->
            val xs = values.map { it[a].toDouble() }
            val mean = xs.average()
            AxisStats(mean, sqrt(xs.map { (it - mean) * (it - mean) }.average()))
        }
        val mag = values.map { v -> sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble()) }.average()
        return MotionResult(sensor.name, values.size, axes, mag, values.size * 1000.0 / durationMs)
    }

    /** Watches a single-value sensor (proximity, light) and returns min/max seen, or null if absent. */
    suspend fun watchRange(type: Int, durationMs: Long, onValue: (Float) -> Unit = {}): Pair<Float, Float>? {
        val sensor = sm.getDefaultSensor(type) ?: return null
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        collect(sensor, durationMs) { e ->
            val v = e.values[0]
            if (v < min) min = v
            if (v > max) max = v
            onValue(v)
        }
        return if (min == Float.MAX_VALUE) null else min to max
    }

    fun maxRange(type: Int): Float? = sm.getDefaultSensor(type)?.maximumRange

    private suspend fun collect(sensor: Sensor, durationMs: Long, onEvent: (SensorEvent) -> Unit) = withContext(Dispatchers.Main) {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) = onEvent(event)
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        try {
            delay(durationMs)
        } finally {
            sm.unregisterListener(listener)
        }
    }
}
