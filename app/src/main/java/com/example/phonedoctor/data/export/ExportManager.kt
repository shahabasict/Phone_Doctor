package com.example.phonedoctor.data.export

import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.core.PdJson
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.domain.checks.CheckMetrics
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ExportBundle(
    val format: String = "phonedoctor-export",
    val version: Int = 1,
    val exportedAt: Long,
    val device: ExportDevice,
    val chargers: List<ExportCharger>,
    val sessions: List<ExportSession>,
    val events: List<ExportEvent>,
    val checks: List<ExportCheck>,
)

@Serializable data class ExportDevice(val manufacturer: String, val model: String, val sdk: Int)
@Serializable data class ExportCharger(val id: Long, val name: String, val notes: String, val createdAt: Long, val archived: Boolean)

@Serializable
data class ExportSession(
    val id: Long, val startTime: Long, val endTime: Long?, val startLevel: Int, val endLevel: Int?,
    val plugType: String, val chargerId: Long?, val typicalWatts: Double?, val avgWatts: Double?, val peakWatts: Double?,
    val peakTempC: Double?, val avgPctPerHour: Double?, val capacityEstimateMah: Double?, val throttleEvents: Int,
    val predictedFullAt: Long?, val reachedFullAt: Long?, val chargingStoppedAtLevel: Int?, val approximate: Boolean,
    val samples: List<ExportSample>,
)

@Serializable
data class ExportSample(
    val t: Long, val level: Int, val status: String, val mv: Int?, val ma: Double?, val w: Double?, val c: Double?, val screenOn: Boolean,
)

@Serializable
data class ExportEvent(val t: Long, val type: String, val level: Int, val counterUah: Long?, val charging: Boolean, val screenOn: Boolean)

@Serializable
data class ExportCheck(val id: Long, val type: String, val t: Long, val status: String, val summary: String, val metrics: CheckMetrics)

/** Writes everything to a user-chosen file (Storage Access Framework). Nothing leaves the device otherwise. */
@Singleton
class ExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: PhoneDoctorDatabase,
    private val clock: Clock,
) {
    suspend fun buildBundle(): ExportBundle = withContext(Dispatchers.IO) {
        val sampleDao = db.chargeSampleDao()
        ExportBundle(
            exportedAt = clock.now(),
            device = ExportDevice(Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT),
            chargers = db.chargerProfileDao().getAll().map { ExportCharger(it.id, it.name, it.notes, it.createdAt, it.archived) },
            sessions = db.chargingSessionDao().getAll().map { s ->
                ExportSession(
                    s.id, s.startTime, s.endTime, s.startLevel, s.endLevel, s.plugType.name, s.chargerProfileId,
                    s.typicalWatts, s.avgWatts, s.peakWatts, s.peakTempC, s.avgPctPerHour, s.capacityEstimateMah, s.throttleEvents,
                    s.predictedFullAt, s.reachedFullAt, s.chargingStoppedAtLevel, s.approximate,
                    sampleDao.forSession(s.id).map { p ->
                        ExportSample(p.timestamp, p.levelPct, p.status.name, p.voltageMv, p.currentMa, p.watts, p.tempC, p.screenOn)
                    },
                )
            },
            events = db.batteryEventDao().getAll().map { ExportEvent(it.timestamp, it.type.name, it.levelPct, it.chargeCounterUah, it.charging, it.screenOn) },
            checks = db.checkResultDao().getAll().map { ExportCheck(it.id, it.type.name, it.timestamp, it.status.name, it.summary, CheckRepository.decode(it)) },
        )
    }

    suspend fun exportJson(uri: Uri): Int = withContext(Dispatchers.IO) {
        val bundle = buildBundle()
        open(uri).use { it.write(PdJson.encodeToString(ExportBundle.serializer(), bundle).toByteArray()) }
        PdLog.i("export", "kind" to "json", "sessions" to bundle.sessions.size)
        bundle.sessions.size
    }

    suspend fun exportCsvZip(uri: Uri): Int = withContext(Dispatchers.IO) {
        val b = buildBundle()
        open(uri).use { out ->
            ZipOutputStream(out).use { zip ->
                zip.csv("chargers.csv", listOf("id", "name", "notes", "created_at", "archived"), b.chargers.map {
                    listOf(it.id, it.name, it.notes, it.createdAt, it.archived)
                })
                zip.csv(
                    "sessions.csv",
                    listOf("id", "start", "end", "start_level", "end_level", "plug", "charger_id", "typical_w", "avg_w", "peak_w", "peak_temp_c", "pct_per_h", "capacity_mah", "throttle_events", "approximate"),
                    b.sessions.map {
                        listOf(it.id, it.startTime, it.endTime, it.startLevel, it.endLevel, it.plugType, it.chargerId, it.typicalWatts, it.avgWatts, it.peakWatts, it.peakTempC, it.avgPctPerHour, it.capacityEstimateMah, it.throttleEvents, it.approximate)
                    },
                )
                zip.csv(
                    "samples.csv", listOf("session_id", "time", "level", "status", "voltage_mv", "current_ma", "watts", "temp_c", "screen_on"),
                    b.sessions.flatMap { s -> s.samples.map { p -> listOf(s.id, p.t, p.level, p.status, p.mv, p.ma, p.w, p.c, p.screenOn) } },
                )
                zip.csv("events.csv", listOf("time", "type", "level", "counter_uah", "charging", "screen_on"), b.events.map {
                    listOf(it.t, it.type, it.level, it.counterUah, it.charging, it.screenOn)
                })
                zip.csv("checks.csv", listOf("id", "type", "time", "status", "summary", "metrics_json"), b.checks.map {
                    listOf(it.id, it.type, it.t, it.status, it.summary, PdJson.encodeToString(CheckMetrics.serializer(), it.metrics))
                })
            }
        }
        PdLog.i("export", "kind" to "csv", "sessions" to b.sessions.size)
        b.sessions.size
    }

    private fun open(uri: Uri): OutputStream =
        context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open $uri for writing")

    private fun ZipOutputStream.csv(name: String, header: List<String>, rows: List<List<Any?>>) {
        putNextEntry(ZipEntry(name))
        val sb = StringBuilder()
        sb.append(header.joinToString(",")).append('\n')
        rows.forEach { row -> sb.append(row.joinToString(",") { csvCell(it) }).append('\n') }
        write(sb.toString().toByteArray())
        closeEntry()
    }

    companion object {
        fun csvCell(v: Any?): String {
            val s = v?.toString() ?: ""
            return if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
        }
    }
}
