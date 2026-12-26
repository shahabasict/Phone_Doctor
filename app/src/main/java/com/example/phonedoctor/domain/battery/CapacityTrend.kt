package com.example.phonedoctor.domain.battery

data class CapacitySummary(
    /** Median of the latest estimates: robust against one odd session. */
    val currentMah: Double?,
    val bestMah: Double?,
    val designMah: Int?,
    /** current / design when a design capacity is set, otherwise current / best observed. */
    val ratio: Double?,
    val sampleCount: Int,
)

object CapacityTrend {
    const val WINDOW = 5

    /** [estimates] must be in chronological order. */
    fun summarize(estimates: List<Double>, designMah: Int?): CapacitySummary {
        if (estimates.isEmpty()) return CapacitySummary(null, null, designMah, null, 0)
        val current = median(estimates.takeLast(WINDOW))
        val rolling = estimates.indices.map { i -> median(estimates.subList(maxOf(0, i - WINDOW + 1), i + 1)) }
        val best = rolling.maxOrNull()
        val reference = designMah?.toDouble()?.takeIf { it > 0 } ?: best
        return CapacitySummary(
            currentMah = current,
            bestMah = best,
            designMah = designMah,
            ratio = if (reference != null && reference > 0) current / reference else null,
            sampleCount = estimates.size,
        )
    }

    fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
    }
}
