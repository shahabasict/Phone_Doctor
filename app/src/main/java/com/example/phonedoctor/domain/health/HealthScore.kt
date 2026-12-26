package com.example.phonedoctor.domain.health

import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import kotlin.math.roundToInt

data class HealthInputs(
    /** capacity / reference (design or best observed), e.g. 0.92 */
    val capacityRatio: Double?,
    /** Peak battery temperature of recent charging sessions. */
    val recentPeakTempsC: List<Double>,
    val screenOffDrainPctPerHour: Double?,
    val latestResistanceMohm: Double?,
    val latestCheckStatuses: Map<CheckType, CheckStatus>,
)

data class HealthComponent(
    val key: String,
    val label: String,
    /** 0–100, or null when there is not enough data yet. */
    val score: Int?,
    val weight: Double,
    val detail: String,
)

data class HealthScore(
    val score: Int?,
    val grade: String,
    val components: List<HealthComponent>,
)

/**
 * Weighted 0–100 score. Components without data are left out and the remaining
 * weights are renormalised, so a new install still gets a score from what it knows.
 */
object HealthScoreCalculator {
    const val W_CAPACITY = 0.35
    const val W_HEAT = 0.15
    const val W_STANDBY = 0.15
    const val W_RESISTANCE = 0.10
    const val W_CHECKS = 0.25

    fun compute(input: HealthInputs): HealthScore {
        val components = listOf(
            capacity(input.capacityRatio),
            heat(input.recentPeakTempsC),
            standby(input.screenOffDrainPctPerHour),
            resistance(input.latestResistanceMohm),
            checks(input.latestCheckStatuses),
        )
        val scored = components.filter { it.score != null }
        val totalWeight = scored.sumOf { it.weight }
        val score = if (scored.isEmpty() || totalWeight <= 0) null
        else (scored.sumOf { it.score!! * it.weight } / totalWeight).roundToInt().coerceIn(0, 100)
        return HealthScore(score, grade(score), components)
    }

    fun grade(score: Int?): String = when {
        score == null -> "Not enough data"
        score >= 85 -> "Excellent"
        score >= 70 -> "Good"
        score >= 50 -> "Fair"
        else -> "Poor"
    }

    /** 100 % capacity → 100, 80 % → 50, 60 % or less → 0. */
    fun capacity(ratio: Double?): HealthComponent {
        val s = ratio?.let { linear(it, 0.60, 1.00) }
        val detail = ratio?.let { "${(it * 100).roundToInt()}% of reference capacity" } ?: "Needs a charge of 20%+ with charge counter"
        return HealthComponent("capacity", "Battery capacity", s, W_CAPACITY, detail)
    }

    /** Average peak charging temperature: ≤ 35 °C → 100, ≥ 45 °C → 0. */
    fun heat(peaks: List<Double>): HealthComponent {
        val recent = peaks.takeLast(5)
        val avg = recent.takeIf { it.isNotEmpty() }?.average()
        val s = avg?.let { 100 - linear(it, 35.0, 45.0) }
        val detail = avg?.let { "Avg peak ${"%.1f".format(it)} °C over ${recent.size} charges" } ?: "No charging sessions yet"
        return HealthComponent("heat", "Charging heat", s, W_HEAT, detail)
    }

    /** Screen-off drain: ≤ 0.5 %/h → 100, ≥ 3 %/h → 0. */
    fun standby(pctPerHour: Double?): HealthComponent {
        val s = pctPerHour?.let { 100 - linear(it, 0.5, 3.0) }
        val detail = pctPerHour?.let { "${"%.1f".format(it)} %/h with screen off" } ?: "Needs 30+ min of screen-off time"
        return HealthComponent("standby", "Standby drain", s, W_STANDBY, detail)
    }

    /** Internal resistance: ≤ 150 mΩ → 100, ≥ 450 mΩ → 0. */
    fun resistance(mohm: Double?): HealthComponent {
        val s = mohm?.let { 100 - linear(it, 150.0, 450.0) }
        val detail = mohm?.let { "${it.roundToInt()} mΩ from the load test" } ?: "Run the load test"
        return HealthComponent("resistance", "Internal resistance", s, W_RESISTANCE, detail)
    }

    /** PASS = 100, INFO = 100, WARN = 60, FAIL = 0, averaged over the checks you have run. */
    fun checks(latest: Map<CheckType, CheckStatus>): HealthComponent {
        val relevant = latest.filterKeys { it.isUserCheck }.filterValues { it != CheckStatus.SKIPPED }
        val s = if (relevant.isEmpty()) null else relevant.values.map {
            when (it) {
                CheckStatus.PASS, CheckStatus.INFO -> 100
                CheckStatus.WARN -> 60
                else -> 0
            }
        }.average().roundToInt()
        val fails = relevant.count { it.value == CheckStatus.FAIL }
        val detail = if (relevant.isEmpty()) "No checks run yet" else "${relevant.size} checks, $fails failing"
        return HealthComponent("checks", "Hardware checks", s, W_CHECKS, detail)
    }

    /** Maps [v] from [lo]..[hi] onto 0..100, clamped. */
    fun linear(v: Double, lo: Double, hi: Double): Int = (((v - lo) / (hi - lo)) * 100).roundToInt().coerceIn(0, 100)
}
