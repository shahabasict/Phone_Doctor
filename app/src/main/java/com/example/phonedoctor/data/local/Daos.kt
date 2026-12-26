package com.example.phonedoctor.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.domain.model.BatteryEventType
import kotlinx.coroutines.flow.Flow

@Dao
interface ChargerProfileDao {
    @Insert suspend fun insert(profile: ChargerProfileEntity): Long
    @Update suspend fun update(profile: ChargerProfileEntity)

    @Query("SELECT * FROM charger_profiles WHERE id = :id")
    suspend fun get(id: Long): ChargerProfileEntity?

    @Query("SELECT * FROM charger_profiles WHERE archived = 0 ORDER BY (lastUsedAt IS NULL), lastUsedAt DESC, name COLLATE NOCASE")
    fun observeActive(): Flow<List<ChargerProfileEntity>>

    @Query("SELECT * FROM charger_profiles ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ChargerProfileEntity>>

    @Query("SELECT * FROM charger_profiles WHERE archived = 0 ORDER BY (lastUsedAt IS NULL), lastUsedAt DESC, createdAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<ChargerProfileEntity>

    @Query("SELECT * FROM charger_profiles ORDER BY id")
    suspend fun getAll(): List<ChargerProfileEntity>

    @Query("UPDATE charger_profiles SET lastUsedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)
}

@Dao
interface ChargingSessionDao {
    @Insert suspend fun insert(session: ChargingSessionEntity): Long
    @Update suspend fun update(session: ChargingSessionEntity)

    @Query("SELECT * FROM charging_sessions WHERE id = :id")
    suspend fun get(id: Long): ChargingSessionEntity?

    @Query("SELECT * FROM charging_sessions WHERE id = :id")
    fun observe(id: Long): Flow<ChargingSessionEntity?>

    @Query("SELECT * FROM charging_sessions WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    suspend fun getOpen(): ChargingSessionEntity?

    @Query("SELECT * FROM charging_sessions WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    fun observeOpen(): Flow<ChargingSessionEntity?>

    @Query("SELECT * FROM charging_sessions WHERE endTime IS NULL")
    suspend fun getAllOpen(): List<ChargingSessionEntity>

    @Query("SELECT * FROM charging_sessions WHERE endTime IS NOT NULL ORDER BY endTime DESC LIMIT 1")
    suspend fun getLastClosed(): ChargingSessionEntity?

    @Query("SELECT * FROM charging_sessions ORDER BY startTime DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ChargingSessionEntity>>

    @Query("SELECT * FROM charging_sessions WHERE endTime IS NOT NULL ORDER BY startTime ASC")
    fun observeClosedChronological(): Flow<List<ChargingSessionEntity>>

    @Query("SELECT * FROM charging_sessions ORDER BY startTime ASC")
    suspend fun getAll(): List<ChargingSessionEntity>

    @Query("UPDATE charging_sessions SET chargerProfileId = :profileId WHERE id = :id")
    suspend fun setProfile(id: Long, profileId: Long?)

    @Query("DELETE FROM charging_sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM charging_sessions")
    suspend fun count(): Int
}

@Dao
interface ChargeSampleDao {
    @Insert suspend fun insert(sample: ChargeSampleEntity): Long

    @Query("SELECT * FROM charge_samples WHERE sessionId = :sessionId ORDER BY timestamp")
    suspend fun forSession(sessionId: Long): List<ChargeSampleEntity>

    @Query("SELECT * FROM charge_samples WHERE sessionId = :sessionId ORDER BY timestamp")
    fun observeForSession(sessionId: Long): Flow<List<ChargeSampleEntity>>

    @Query("SELECT * FROM charge_samples WHERE sessionId = :sessionId ORDER BY timestamp DESC LIMIT 1")
    suspend fun lastForSession(sessionId: Long): ChargeSampleEntity?

    @Query("SELECT COUNT(*) FROM charge_samples")
    suspend fun count(): Int
}

@Dao
interface BatteryEventDao {
    @Insert suspend fun insert(event: BatteryEventEntity): Long

    @Query("SELECT * FROM battery_events WHERE timestamp >= :since ORDER BY timestamp")
    suspend fun since(since: Long): List<BatteryEventEntity>

    @Query("SELECT * FROM battery_events WHERE timestamp >= :since ORDER BY timestamp")
    fun observeSince(since: Long): Flow<List<BatteryEventEntity>>

    @Query("SELECT * FROM battery_events WHERE type IN (:types) AND timestamp >= :since ORDER BY timestamp")
    suspend fun byTypesSince(types: List<BatteryEventType>, since: Long): List<BatteryEventEntity>

    @Query("SELECT * FROM battery_events ORDER BY timestamp DESC LIMIT 1")
    suspend fun latest(): BatteryEventEntity?

    @Query("SELECT * FROM battery_events ORDER BY timestamp")
    suspend fun getAll(): List<BatteryEventEntity>

    @Query("DELETE FROM battery_events WHERE timestamp < :before")
    suspend fun deleteBefore(before: Long): Int

    @Query("SELECT COUNT(*) FROM battery_events")
    suspend fun count(): Int
}

@Dao
interface CheckResultDao {
    @Insert suspend fun insert(result: CheckResultEntity): Long

    @Query("SELECT * FROM check_results WHERE type = :type ORDER BY timestamp DESC")
    fun observeByType(type: CheckType): Flow<List<CheckResultEntity>>

    @Query("SELECT * FROM check_results WHERE type = :type ORDER BY timestamp DESC LIMIT 1")
    suspend fun latest(type: CheckType): CheckResultEntity?

    /** Latest result for every check type. */
    @Query(
        "SELECT * FROM check_results r WHERE r.timestamp = " +
            "(SELECT MAX(r2.timestamp) FROM check_results r2 WHERE r2.type = r.type)",
    )
    fun observeLatestPerType(): Flow<List<CheckResultEntity>>

    @Query("SELECT type, COUNT(*) AS runs FROM check_results GROUP BY type")
    fun observeCounts(): Flow<List<CheckRunCount>>

    @Query("SELECT * FROM check_results ORDER BY timestamp")
    suspend fun getAll(): List<CheckResultEntity>

    @Query("DELETE FROM check_results WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM check_results")
    suspend fun count(): Int
}

data class CheckRunCount(val type: CheckType, val runs: Int)
