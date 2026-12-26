package com.example.phonedoctor.data.repository

import com.example.phonedoctor.data.local.BatteryEventEntity
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.domain.model.BatteryEventType
import com.example.phonedoctor.domain.model.BatteryReading
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** The state-change event log (screen, plug, boot). Never written on a timer. */
@Singleton
class EventRepository @Inject constructor(db: PhoneDoctorDatabase) {
    private val dao = db.batteryEventDao()

    suspend fun record(type: BatteryEventType, r: BatteryReading, screenOn: Boolean, charging: Boolean = r.isPlugged): Long =
        dao.insert(
            BatteryEventEntity(
                timestamp = r.timestamp,
                type = type,
                levelPct = r.levelPct,
                chargeCounterUah = r.chargeCounterUah,
                voltageMv = r.voltageMv,
                tempC = r.tempC,
                plugType = r.plugType,
                charging = charging,
                screenOn = screenOn,
            ),
        )

    suspend fun since(since: Long): List<BatteryEventEntity> = dao.since(since)
    fun observeSince(since: Long): Flow<List<BatteryEventEntity>> = dao.observeSince(since)
    suspend fun byTypesSince(types: List<BatteryEventType>, since: Long) = dao.byTypesSince(types, since)
    suspend fun latest(): BatteryEventEntity? = dao.latest()
    suspend fun all(): List<BatteryEventEntity> = dao.getAll()
    suspend fun pruneBefore(before: Long): Int = dao.deleteBefore(before)
    suspend fun count(): Int = dao.count()
}
