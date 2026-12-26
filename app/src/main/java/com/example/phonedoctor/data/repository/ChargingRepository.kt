package com.example.phonedoctor.data.repository

import androidx.room.withTransaction
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.data.local.ChargeSampleEntity
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.data.local.ChargingSessionEntity
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Charging sessions, their samples and the user's charger profiles. Room is the single source of truth. */
@Singleton
class ChargingRepository @Inject constructor(
    private val db: PhoneDoctorDatabase,
    private val clock: Clock,
) {
    private val sessions = db.chargingSessionDao()
    private val samples = db.chargeSampleDao()
    private val profiles = db.chargerProfileDao()

    // ---- Observed by the UI ----
    fun observeRecentSessions(limit: Int = 1000): Flow<List<ChargingSessionEntity>> = sessions.observeRecent(limit)
    fun observeClosedSessions(): Flow<List<ChargingSessionEntity>> = sessions.observeClosedChronological()
    fun observeSession(id: Long): Flow<ChargingSessionEntity?> = sessions.observe(id)
    fun observeOpenSession(): Flow<ChargingSessionEntity?> = sessions.observeOpen()
    fun observeSamples(sessionId: Long): Flow<List<ChargeSampleEntity>> = samples.observeForSession(sessionId)
    fun observeActiveProfiles(): Flow<List<ChargerProfileEntity>> = profiles.observeActive()
    fun observeAllProfiles(): Flow<List<ChargerProfileEntity>> = profiles.observeAll()

    // ---- Profiles ----
    suspend fun addProfile(name: String, notes: String = ""): Long =
        profiles.insert(ChargerProfileEntity(name = name.trim(), notes = notes.trim(), createdAt = clock.now()))

    suspend fun updateProfile(id: Long, name: String, notes: String) {
        val p = profiles.get(id) ?: return
        profiles.update(p.copy(name = name.trim(), notes = notes.trim()))
    }

    suspend fun setProfileArchived(id: Long, archived: Boolean) {
        val p = profiles.get(id) ?: return
        profiles.update(p.copy(archived = archived))
    }

    suspend fun recentProfiles(limit: Int): List<ChargerProfileEntity> = profiles.recent(limit)
    suspend fun getProfile(id: Long): ChargerProfileEntity? = profiles.get(id)

    suspend fun tagSession(sessionId: Long, profileId: Long?) = db.withTransaction {
        sessions.setProfile(sessionId, profileId)
        if (profileId != null) profiles.touch(profileId, clock.now())
    }

    suspend fun deleteSession(id: Long) = sessions.delete(id)

    // ---- Used by the session engine ----
    suspend fun getOpen(): ChargingSessionEntity? = sessions.getOpen()
    suspend fun getAllOpen(): List<ChargingSessionEntity> = sessions.getAllOpen()
    suspend fun getLastClosed(): ChargingSessionEntity? = sessions.getLastClosed()
    suspend fun getSession(id: Long): ChargingSessionEntity? = sessions.get(id)
    suspend fun insertSession(s: ChargingSessionEntity): Long = sessions.insert(s)
    suspend fun updateSession(s: ChargingSessionEntity) = sessions.update(s)
    suspend fun insertSample(s: ChargeSampleEntity): Long = samples.insert(s)
    suspend fun samplesFor(sessionId: Long): List<ChargeSampleEntity> = samples.forSession(sessionId)
    suspend fun lastSample(sessionId: Long): ChargeSampleEntity? = samples.lastForSession(sessionId)

    // ---- Export / debug ----
    suspend fun allSessions(): List<ChargingSessionEntity> = sessions.getAll()
    suspend fun allProfiles(): List<ChargerProfileEntity> = profiles.getAll()
    suspend fun sessionCount(): Int = sessions.count()
    suspend fun sampleCount(): Int = samples.count()
}
