package com.example.phonedoctor.domain.battery

import com.example.phonedoctor.domain.model.PowerEvent
import java.time.Instant
import java.time.ZoneId

data class DrainStats(
    val screenOnPctPerHour: Double?,
    val screenOffPctPerHour: Double?,
    val overnightPctPerHour: Double?,
    val screenOnHours: Double,
    val screenOffHours: Double,
    /** Average current in mA, from the charge counter (more precise than %), when the device reports it. */
    val screenOnMa: Double?,
    val screenOffMa: Double?,
)

/**
 * Computes screen-on vs screen-off drain from the event log alone (no polling).
 * Each pair of consecutive events while unplugged is a segment; its screen state is the
 * state recorded at the first event.
 */
object DrainCalculator {
    const val MIN_HOURS = 0.5
    const val MAX_SEGMENT_MS = 24 * 3_600_000L
    const val OVERNIGHT_MIN_MS = 3 * 3_600_000L

    fun compute(events: List<PowerEvent>, zone: ZoneId = ZoneId.systemDefault()): DrainStats {
        val sorted = events.sortedBy { it.timestamp }
        var onMs = 0L; var offMs = 0L; var overnightMs = 0L
        var onPct = 0.0; var offPct = 0.0; var overnightPct = 0.0
        var onUah = 0.0; var offUah = 0.0; var onCounterMs = 0L; var offCounterMs = 0L

        for (i in 0 until sorted.size - 1) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (a.charging || b.charging) continue
            val dt = b.timestamp - a.timestamp
            if (dt <= 0 || dt > MAX_SEGMENT_MS) continue
            val dPct = (a.levelPct - b.levelPct).toDouble()
            if (dPct < 0) continue // level rose without a charge event: unreliable segment
            val dUah = if (a.chargeCounterUah != null && b.chargeCounterUah != null) {
                (a.chargeCounterUah - b.chargeCounterUah).toDouble().takeIf { it >= 0 }
            } else null

            if (a.screenOn) {
                onMs += dt; onPct += dPct
                if (dUah != null) { onUah += dUah; onCounterMs += dt }
            } else {
                offMs += dt; offPct += dPct
                if (dUah != null) { offUah += dUah; offCounterMs += dt }
                if (dt >= OVERNIGHT_MIN_MS && coversNight(a.timestamp, b.timestamp, zone)) {
                    overnightMs += dt; overnightPct += dPct
                }
            }
        }
        fun rate(pct: Double, ms: Long) = if (ms / 3_600_000.0 >= MIN_HOURS) pct / (ms / 3_600_000.0) else null
        fun ma(uah: Double, ms: Long) = if (ms / 3_600_000.0 >= MIN_HOURS) uah / 1000.0 / (ms / 3_600_000.0) else null
        return DrainStats(
            screenOnPctPerHour = rate(onPct, onMs),
            screenOffPctPerHour = rate(offPct, offMs),
            overnightPctPerHour = rate(overnightPct, overnightMs),
            screenOnHours = onMs / 3_600_000.0,
            screenOffHours = offMs / 3_600_000.0,
            screenOnMa = ma(onUah, onCounterMs),
            screenOffMa = ma(offUah, offCounterMs),
        )
    }

    /** True when the segment includes 03:00 local time. */
    fun coversNight(start: Long, end: Long, zone: ZoneId): Boolean {
        val s = Instant.ofEpochMilli(start).atZone(zone)
        var probe = s.toLocalDate().atTime(3, 0).atZone(zone)
        if (probe.toInstant().toEpochMilli() < start) probe = probe.plusDays(1)
        return probe.toInstant().toEpochMilli() <= end
    }
}
