package com.example.phonedoctor.debug

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.data.repository.EventRepository
import com.example.phonedoctor.data.settings.EngineStateStore
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.battery.ChargingMonitorService
import com.example.phonedoctor.receivers.HiltBroadcastReceiver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Debug-only. Used by testing/scripts:
 *   adb shell am broadcast -n com.example.phonedoctor/.debug.DebugReceiver -a com.example.phonedoctor.debug.DUMP
 *   adb shell "am broadcast -n com.example.phonedoctor/.debug.DebugReceiver -a com.example.phonedoctor.debug.ADD_PROFILE --es name 'Test 25W'"
 *   ... -a com.example.phonedoctor.debug.RESET_CALIBRATION   (forget learned current units/sign)
 *   ... -a com.example.phonedoctor.debug.CLEAR_DATA          (wipe DB after simulated tests)
 * Output goes to logcat under the PDTEST tag as `dump_*` lines.
 */
@AndroidEntryPoint
class DebugReceiver : HiltBroadcastReceiver() {
    @Inject lateinit var charging: ChargingRepository
    @Inject lateinit var events: EventRepository
    @Inject lateinit var checks: CheckRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var sampler: BatterySampler
    @Inject lateinit var engineStore: EngineStateStore
    @Inject lateinit var db: PhoneDoctorDatabase

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_RESET_CALIBRATION -> {
                        engineStore.resetCalibration()
                        PdLog.i("dump_calibration_reset")
                    }
                    ACTION_CLEAR_DATA -> {
                        db.clearAllTables()
                        engineStore.lastKnown = null
                        engineStore.resetCalibration()
                        PdLog.i("dump_data_cleared")
                    }
                    ACTION_ADD_PROFILE -> {
                        val id = charging.addProfile(intent.getStringExtra("name") ?: "Test charger")
                        PdLog.i("dump_profile_added", "id" to id)
                    }
                    else -> dump(context)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dump(context: Context) {
        val open = charging.getOpen()
        val last = charging.getLastClosed()
        val r = sampler.read(learn = false)
        val ev = events.all()
        PdLog.i(
            "dump_state",
            "monitorEnabled" to settings.current.monitorEnabled,
            "serviceRunning" to ChargingMonitorService.isRunning.value,
            "sessions" to charging.sessionCount(),
            "samples" to charging.sampleCount(),
            "events" to ev.size,
            "checks" to checks.count(),
            "profiles" to charging.allProfiles().size,
            "interactive" to context.getSystemService(PowerManager::class.java).isInteractive,
        )
        PdLog.i("dump_battery", "level" to r.levelPct, "status" to r.status, "plug" to r.plugType, "ma" to r.currentMa, "mv" to r.voltageMv, "w" to r.watts, "t" to r.tempC, "counter" to r.chargeCounterUah)
        PdLog.i("dump_open", "id" to open?.id, "samples" to open?.sampleCount, "start" to open?.startLevel, "peakW" to open?.peakWatts, "stoppedAt" to open?.chargingStoppedAtLevel, "flaps" to open?.flapCount, "profile" to open?.chargerProfileId)
        PdLog.i("dump_last", "id" to last?.id, "reason" to last?.endReason, "start" to last?.startLevel, "end" to last?.endLevel, "samples" to last?.sampleCount, "approx" to last?.approximate, "profile" to last?.chargerProfileId)
        PdLog.i("dump_events", *ev.groupingBy { it.type.name }.eachCount().map { it.key to it.value }.toTypedArray())
        PdLog.i("dump_calibration", "summary" to sampler.calibrationSummary().replace(' ', '_'))
        checks.all().groupBy { it.type }.forEach { (type, list) ->
            PdLog.i("dump_check", "type" to type, "runs" to list.size, "last" to list.maxByOrNull { it.timestamp }?.status)
        }
        PdLog.i("dump_end")
    }

    companion object {
        const val ACTION_ADD_PROFILE = "com.example.phonedoctor.debug.ADD_PROFILE"
        const val ACTION_RESET_CALIBRATION = "com.example.phonedoctor.debug.RESET_CALIBRATION"
        const val ACTION_CLEAR_DATA = "com.example.phonedoctor.debug.CLEAR_DATA"
    }
}
