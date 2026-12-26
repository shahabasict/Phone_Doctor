package com.example.phonedoctor.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.domain.model.BatteryEventType
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.domain.model.PowerEvent
import com.example.phonedoctor.domain.model.SamplePoint
import com.example.phonedoctor.domain.model.SessionEndReason

/** A user-named charger + cable combination, e.g. "Anker 30W + braided cable". */
@Entity(tableName = "charger_profiles")
data class ChargerProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val notes: String = "",
    val createdAt: Long,
    val lastUsedAt: Long? = null,
    val archived: Boolean = false,
)

/** One plug-in → unplug period. endTime == null means the session is still open. */
@Entity(
    tableName = "charging_sessions",
    indices = [Index("startTime"), Index("chargerProfileId"), Index("endTime")],
    foreignKeys = [
        ForeignKey(
            entity = ChargerProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["chargerProfileId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
)
data class ChargingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long,
    val endTime: Long? = null,
    val startLevel: Int,
    val endLevel: Int? = null,
    val startChargeCounterUah: Long? = null,
    val endChargeCounterUah: Long? = null,
    val plugType: PlugType,
    val chargerProfileId: Long? = null,
    val peakWatts: Double? = null,
    val avgWatts: Double? = null,
    val typicalWatts: Double? = null,
    val peakTempC: Double? = null,
    val avgPctPerHour: Double? = null,
    val capacityEstimateMah: Double? = null,
    val throttleEvents: Int = 0,
    /** startTime + Android's computeChargeTimeRemaining() at the start (API 28+). */
    val predictedFullAt: Long? = null,
    /** When the battery reported FULL or 100 %. */
    val reachedFullAt: Long? = null,
    /** Level at which charging stopped while still plugged (FULL, or a protection cap such as Samsung's 80/85 %). */
    val chargingStoppedAtLevel: Int? = null,
    val endReason: SessionEndReason? = null,
    /** Closed or repaired by reconciliation after the app was killed: times are estimates. */
    val approximate: Boolean = false,
    /** Monitoring started while already plugged in, so the real start is earlier. */
    val partialStart: Boolean = false,
    /** Quick unplug/replug events merged into this session (loose cable or port). */
    val flapCount: Int = 0,
    val sampleCount: Int = 0,
    val lastSampleAt: Long? = null,
) {
    val isOpen: Boolean get() = endTime == null
    fun durationMs(now: Long): Long = (endTime ?: now) - startTime
    val levelGained: Int? get() = endLevel?.let { it - startLevel }
}

@Entity(
    tableName = "charge_samples",
    indices = [Index("sessionId"), Index("timestamp")],
    foreignKeys = [
        ForeignKey(
            entity = ChargingSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ChargeSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestamp: Long,
    val levelPct: Int,
    val status: ChargeStatus,
    val voltageMv: Int?,
    val currentMa: Double?,
    val watts: Double?,
    val tempC: Double?,
    val screenOn: Boolean,
) {
    fun toPoint() = SamplePoint(timestamp, levelPct, status, watts, currentMa, tempC)
}

/** Event log written only on state changes (screen on/off, plug in/out, boot). Drives drain stats and port stability. */
@Entity(tableName = "battery_events", indices = [Index("timestamp"), Index("type")])
data class BatteryEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val type: BatteryEventType,
    val levelPct: Int,
    val chargeCounterUah: Long?,
    val voltageMv: Int?,
    val tempC: Double?,
    val plugType: PlugType,
    val charging: Boolean,
    val screenOn: Boolean,
) {
    fun toPowerEvent() = PowerEvent(timestamp, type, levelPct, chargeCounterUah, charging, screenOn)
}

/** One run of a hardware check. Metrics are stored as JSON (see CheckMetrics) so each check can have its own fields. */
@Entity(tableName = "check_results", indices = [Index(value = ["type", "timestamp"])])
data class CheckResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: CheckType,
    val timestamp: Long,
    val status: CheckStatus,
    val summary: String,
    val metricsJson: String,
    val durationMs: Long? = null,
)
