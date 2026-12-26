package com.example.phonedoctor.domain.battery

import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.SamplePoint

/** Derived numbers for one charging session, computed from its samples. Pure and unit-tested. */
data class SessionSummary(
    val peakWatts: Double?,
    val avgWatts: Double?,
    /** Time-weighted mean power while the level was 20–60 %: the fairest number for comparing chargers. */
    val typicalWatts: Double?,
    val peakTempC: Double?,
    val avgPctPerHour: Double?,
    val throttleEvents: Int,
    val throttleTimestamps: List<Long>,
    val capacityEstimateMah: Double?,
)

object SessionStats {
    /** Samples further apart than this are treated as a gap (process killed, etc.). */
    const val MAX_GAP_MS = 5 * 60_000L
    const val THROTTLE_DROP_RATIO = 0.65
    const val THROTTLE_WINDOW_MS = 3 * 60_000L
    const val THROTTLE_MIN_PEAK_W = 3.0
    const val THROTTLE_MAX_LEVEL = 80
    const val MIN_LEVEL_DELTA_FOR_CAPACITY = 20

    fun compute(
        samples: List<SamplePoint>,
        startLevel: Int,
        startCounterUah: Long?,
        endLevel: Int?,
        endCounterUah: Long?,
    ): SessionSummary {
        val sorted = samples.sortedBy { it.timestamp }
        val charging = sorted.filter { it.status == ChargeStatus.CHARGING }
        val positiveWatts = charging.mapNotNull { it.watts }.filter { it > 0 }

        val throttle = throttleMarkers(charging)
        return SessionSummary(
            peakWatts = positiveWatts.maxOrNull(),
            avgWatts = timeWeightedMean(charging) { it.watts },
            typicalWatts = timeWeightedMean(charging.filter { it.levelPct in 20..60 }) { it.watts },
            peakTempC = sorted.mapNotNull { it.tempC }.maxOrNull(),
            avgPctPerHour = pctPerHour(charging, startLevel),
            throttleEvents = throttle.size,
            throttleTimestamps = throttle,
            capacityEstimateMah = capacityEstimate(startLevel, startCounterUah, endLevel, endCounterUah),
        )
    }

    /** Mean of [value] weighted by the time each sample represents; gaps longer than [MAX_GAP_MS] are ignored. */
    fun timeWeightedMean(points: List<SamplePoint>, value: (SamplePoint) -> Double?): Double? {
        val usable = points.filter { value(it) != null }
        if (usable.isEmpty()) return null
        if (usable.size == 1) return value(usable[0])
        var weighted = 0.0
        var totalMs = 0.0
        for (i in 0 until usable.size - 1) {
            val dt = (usable[i + 1].timestamp - usable[i].timestamp).toDouble()
            if (dt <= 0 || dt > MAX_GAP_MS) continue
            val avg = (value(usable[i])!! + value(usable[i + 1])!!) / 2.0
            weighted += avg * dt
            totalMs += dt
        }
        return if (totalMs > 0) weighted / totalMs else usable.mapNotNull(value).average()
    }

    fun pctPerHour(charging: List<SamplePoint>, startLevel: Int): Double? {
        if (charging.size < 2) return null
        val first = charging.first()
        val last = charging.last()
        val hours = (last.timestamp - first.timestamp) / 3_600_000.0
        if (hours < 5.0 / 60.0) return null // under 5 minutes is too noisy
        val gained = last.levelPct - minOf(startLevel, first.levelPct)
        return gained / hours
    }

    /**
     * A throttle event starts when power falls below 65 % of the best power in the previous
     * 3 minutes while the battery is under 80 % (so it is not the normal taper near full).
     */
    fun throttleMarkers(charging: List<SamplePoint>): List<Long> {
        val markers = mutableListOf<Long>()
        var inThrottle = false
        for ((i, s) in charging.withIndex()) {
            val w = s.watts ?: continue
            val windowMax = charging.subList(0, i)
                .filter { s.timestamp - it.timestamp <= THROTTLE_WINDOW_MS }
                .mapNotNull { it.watts }
                .maxOrNull()
            val throttled = windowMax != null && windowMax >= THROTTLE_MIN_PEAK_W &&
                w < windowMax * THROTTLE_DROP_RATIO && s.levelPct < THROTTLE_MAX_LEVEL
            if (throttled && !inThrottle) markers += s.timestamp
            inThrottle = throttled || (inThrottle && windowMax != null && w < windowMax * THROTTLE_DROP_RATIO)
        }
        return markers
    }

    /** Full capacity ≈ charge added ÷ percentage added × 100. Needs at least 20 points of level change. */
    fun capacityEstimate(startLevel: Int, startCounterUah: Long?, endLevel: Int?, endCounterUah: Long?): Double? {
        if (startCounterUah == null || endCounterUah == null || endLevel == null) return null
        val dLevel = endLevel - startLevel
        if (dLevel < MIN_LEVEL_DELTA_FOR_CAPACITY) return null
        val dUah = endCounterUah - startCounterUah
        if (dUah <= 0) return null
        val mah = dUah / 1000.0 / dLevel * 100.0
        return mah.takeIf { it in 500.0..20_000.0 }
    }
}
