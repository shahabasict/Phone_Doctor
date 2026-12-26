package com.example.phonedoctor.data.repository

import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.core.PdJson
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.local.CheckResultEntity
import com.example.phonedoctor.data.local.CheckRunCount
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CheckRepository @Inject constructor(
    db: PhoneDoctorDatabase,
    private val clock: Clock,
) {
    private val dao = db.checkResultDao()

    suspend fun save(
        type: CheckType,
        status: CheckStatus,
        summary: String,
        metrics: CheckMetrics,
        durationMs: Long? = null,
    ): Long {
        val id = dao.insert(
            CheckResultEntity(
                type = type,
                timestamp = clock.now(),
                status = status,
                summary = summary,
                metricsJson = PdJson.encodeToString(CheckMetrics.serializer(), metrics),
                durationMs = durationMs,
            ),
        )
        PdLog.i("check_saved", "type" to type, "status" to status, "id" to id)
        return id
    }

    fun observeLatestPerType(): Flow<Map<CheckType, CheckResultEntity>> =
        dao.observeLatestPerType().map { list -> list.associateBy { it.type } }

    fun observeByType(type: CheckType): Flow<List<CheckResultEntity>> = dao.observeByType(type)
    fun observeCounts(): Flow<List<CheckRunCount>> = dao.observeCounts()
    suspend fun latest(type: CheckType): CheckResultEntity? = dao.latest(type)
    suspend fun all(): List<CheckResultEntity> = dao.getAll()
    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun count(): Int = dao.count()

    companion object {
        fun decode(entity: CheckResultEntity): CheckMetrics =
            runCatching { PdJson.decodeFromString(CheckMetrics.serializer(), entity.metricsJson) }.getOrDefault(CheckMetrics())
    }
}
