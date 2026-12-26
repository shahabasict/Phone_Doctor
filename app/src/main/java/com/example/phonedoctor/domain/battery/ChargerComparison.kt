package com.example.phonedoctor.domain.battery

import com.example.phonedoctor.domain.model.PlugType

/** The facts about one finished session that matter for comparing chargers. */
data class SessionFacts(
    val profileId: Long?,
    val plugType: PlugType,
    val startTime: Long,
    val typicalWatts: Double?,
    val avgWatts: Double?,
    val peakWatts: Double?,
    val pctPerHour: Double?,
    val peakTempC: Double?,
)

data class ChargerStats(
    /** "p:<id>" for a profile, "u:<plug>" for untagged sessions of one plug type. */
    val key: String,
    val profileId: Long?,
    val plugType: PlugType?,
    val sessions: Int,
    /** Median of each session's 20–60 % power (falls back to average power). */
    val typicalWatts: Double?,
    val peakWatts: Double?,
    val pctPerHour: Double?,
    val peakTempC: Double?,
    val lastUsed: Long?,
)

object ChargerComparison {
    fun compute(sessions: List<SessionFacts>): List<ChargerStats> =
        sessions.groupBy { it.profileId?.let { id -> "p:$id" } ?: "u:${it.plugType.name}" }
            .map { (key, group) ->
                ChargerStats(
                    key = key,
                    profileId = group.first().profileId,
                    plugType = if (group.first().profileId == null) group.first().plugType else null,
                    sessions = group.size,
                    typicalWatts = median(group.mapNotNull { it.typicalWatts ?: it.avgWatts }),
                    peakWatts = median(group.mapNotNull { it.peakWatts }),
                    pctPerHour = group.mapNotNull { it.pctPerHour }.takeIf { it.isNotEmpty() }?.average(),
                    peakTempC = median(group.mapNotNull { it.peakTempC }),
                    lastUsed = group.maxOfOrNull { it.startTime },
                )
            }
            .sortedWith(compareByDescending<ChargerStats> { it.profileId != null }.thenByDescending { it.typicalWatts ?: 0.0 })

    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
    }
}
