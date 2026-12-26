package com.example.phonedoctor.domain.battery

import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.RawBatteryState
import kotlinx.serialization.Serializable
import kotlin.math.abs

enum class CurrentUnit { AUTO, MICROAMPS, MILLIAMPS }
enum class CurrentSign { AUTO, NORMAL, INVERTED }

/**
 * Devices disagree about BATTERY_PROPERTY_CURRENT_NOW: Android says µA with
 * positive = charging, but some kernels report mA and/or flip the sign.
 * We learn both from readings whose direction is known, then normalise.
 * The user can override both in Settings.
 */
object CurrentNormalizer {
    /** |raw| below this while the phone is clearly active means the value is in mA (20 mA in µA would be implausible). */
    const val UNIT_THRESHOLD = 20_000
    private const val UNIT_SAMPLES_NEEDED = 8
    private const val MAX_UNIT_SAMPLES = 15
    private const val SIGN_SAMPLES_NEEDED = 6
    private const val MAX_SIGN_COUNT = 40

    @Serializable
    data class Calibration(
        val unitSamples: List<Int> = emptyList(),
        val decidedUnit: CurrentUnit? = null,
        val signAgree: Int = 0,
        val signDisagree: Int = 0,
    ) {
        /** Once both unit and sign are settled we stop learning (and stop writing prefs). */
        val isSettled: Boolean get() = decidedUnit != null && signAgree + signDisagree >= MAX_SIGN_COUNT
    }

    fun learn(cal: Calibration, raw: RawBatteryState): Calibration {
        if (cal.isSettled) return cal
        val value = raw.currentNowRaw ?: return cal
        if (value == 0) return cal
        var next = cal

        val activeForUnit = (raw.status == ChargeStatus.CHARGING && raw.levelPct < 90) ||
            raw.status == ChargeStatus.DISCHARGING
        if (next.decidedUnit == null && activeForUnit) {
            val samples = (next.unitSamples + abs(value)).takeLast(MAX_UNIT_SAMPLES)
            val decided = if (samples.size >= UNIT_SAMPLES_NEEDED) {
                if (median(samples) < UNIT_THRESHOLD) CurrentUnit.MILLIAMPS else CurrentUnit.MICROAMPS
            } else null
            next = next.copy(unitSamples = if (decided != null) emptyList() else samples, decidedUnit = decided)
        }

        val expectPositive: Boolean? = when {
            raw.status == ChargeStatus.CHARGING && raw.plugType.isPlugged && raw.levelPct < 95 -> true
            raw.status == ChargeStatus.DISCHARGING && !raw.plugType.isPlugged -> false
            else -> null
        }
        if (expectPositive != null && next.signAgree + next.signDisagree < MAX_SIGN_COUNT) {
            next = if ((value > 0) == expectPositive) next.copy(signAgree = next.signAgree + 1)
            else next.copy(signDisagree = next.signDisagree + 1)
        }
        return next
    }

    fun effectiveUnit(cal: Calibration, override: CurrentUnit): CurrentUnit = when (override) {
        CurrentUnit.AUTO -> cal.decidedUnit ?: CurrentUnit.MICROAMPS
        else -> override
    }

    fun effectiveInverted(cal: Calibration, override: CurrentSign): Boolean = when (override) {
        CurrentSign.NORMAL -> false
        CurrentSign.INVERTED -> true
        CurrentSign.AUTO -> cal.signAgree + cal.signDisagree >= SIGN_SAMPLES_NEEDED && cal.signDisagree > cal.signAgree
    }

    fun normalize(raw: RawBatteryState, unit: CurrentUnit, inverted: Boolean): BatteryReading {
        val toMa = if (unit == CurrentUnit.MILLIAMPS) 1.0 else 0.001
        val sign = if (inverted) -1.0 else 1.0
        val voltageMv = raw.voltageRaw?.let { v ->
            when {
                v <= 0 -> null
                v < 100 -> v * 1000 // reported in volts
                else -> v
            }
        }
        val counterUah = raw.chargeCounterRaw?.let { c ->
            when {
                c <= 0 -> null
                c < 100_000 && raw.levelPct > 5 -> c * 1000L // reported in mAh
                else -> c.toLong()
            }
        }
        val tempC = raw.tempTenths?.let { it / 10.0 }?.takeIf { it in -30.0..90.0 }
        return BatteryReading(
            timestamp = raw.timestamp,
            levelPct = raw.levelPct,
            status = raw.status,
            plugType = raw.plugType,
            voltageMv = voltageMv,
            currentMa = raw.currentNowRaw?.let { it * toMa * sign },
            chargeCounterUah = counterUah,
            tempC = tempC,
            cycleCount = raw.cycleCount,
            chargeTimeRemainingMs = raw.chargeTimeRemainingMs,
            health = raw.health,
            technology = raw.technology,
        )
    }

    fun median(values: List<Int>): Int {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
