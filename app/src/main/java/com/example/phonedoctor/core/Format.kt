package com.example.phonedoctor.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Display formatting. Every function renders null as an em dash ("—"). */
object Fmt {
    const val NONE = "—"

    fun num(v: Double?, decimals: Int = 1): String =
        if (v == null || v.isNaN() || v.isInfinite()) NONE else String.format(Locale.US, "%.${decimals}f", v)

    fun watts(v: Double?): String = if (v == null) NONE else "${num(v, 1)} W"
    fun milliAmps(v: Double?): String = if (v == null) NONE else "${num(v, 0)} mA"
    fun volts(mv: Int?): String = if (mv == null) NONE else "${num(mv / 1000.0, 2)} V"
    fun temp(c: Double?): String = if (c == null) NONE else "${num(c, 1)} °C"
    fun pct(v: Int?): String = if (v == null) NONE else "$v%"
    fun pctPerHour(v: Double?): String = if (v == null) NONE else "${num(v, 1)} %/h"
    fun mah(v: Double?): String = if (v == null) NONE else "${String.format(Locale.US, "%,d", v.roundToInt())} mAh"

    fun signedDelta(v: Double, decimals: Int = 1): String =
        (if (v > 0) "+" else if (v < 0) "−" else "±") + num(abs(v), decimals)

    fun duration(ms: Long?): String {
        if (ms == null || ms < 0) return NONE
        val totalMin = ms / 60_000
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 -> "${h} h ${m} m"
            totalMin > 0 -> "${m} m"
            else -> "${ms / 1000} s"
        }
    }

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
    private val fullFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)

    fun time(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        timeFmt.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun full(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        fullFmt.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** "Today", "Yesterday" or "Mon 12 Dec". */
    fun day(epochMs: Long, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): String {
        val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> dayFmt.format(date)
        }
    }

    fun dayTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = "${day(epochMs, zone)}, ${time(epochMs, zone)}"

    fun ago(epochMs: Long, now: Long = System.currentTimeMillis()): String {
        val d = now - epochMs
        return when {
            d < 60_000 -> "just now"
            d < 3_600_000 -> "${d / 60_000} min ago"
            d < 86_400_000 -> "${d / 3_600_000} h ago"
            else -> "${d / 86_400_000} d ago"
        }
    }
}
