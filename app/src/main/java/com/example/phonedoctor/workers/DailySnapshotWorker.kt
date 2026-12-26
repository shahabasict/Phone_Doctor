package com.example.phonedoctor.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.data.repository.EventRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.system.SystemReaders
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Once a day, only while charging (so it never costs battery): records storage, memory and
 * thermal state for the history, and prunes very old events.
 * Replaces the README's 15-minute sweep, which would wake the phone ~96 times a day.
 */
@HiltWorker
class DailySnapshotWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val system: SystemReaders,
    private val sampler: BatterySampler,
    private val checks: CheckRepository,
    private val events: EventRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val storage = system.storage()
        val mem = system.memory()
        val battery = sampler.read(learn = false)
        val thermal = system.thermalStatus()
        val freeGb = storage.freeBytes / 1e9
        val metrics = CheckMetrics(
            values = mapOf(
                "storage_free_gb" to freeGb,
                "ram_avail_pct" to mem.availPct,
                "battery_temp_c" to battery.tempC,
                "cycle_count" to battery.cycleCount?.toDouble(),
                "thermal_status" to thermal?.toDouble(),
            ),
        )
        checks.save(
            CheckType.DAILY_SNAPSHOT, CheckStatus.INFO,
            String.format(Locale.US, "%.1f GB free · %.0f%% RAM free", freeGb, mem.availPct), metrics,
        )
        val pruned = events.pruneBefore(System.currentTimeMillis() - RETENTION_MS)
        PdLog.i("daily_snapshot", "pruned" to pruned)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "daily_snapshot"
        private const val RETENTION_MS = 365L * 24 * 3_600_000

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DailySnapshotWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
