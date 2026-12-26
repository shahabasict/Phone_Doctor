package com.example.phonedoctor.receivers

import android.content.Context
import android.content.Intent
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.ChargingMonitorService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Restarts the monitor after a reboot or an app update. These two broadcasts are among the few
 * that may still start a foreground service from the background on Android 12+.
 */
@AndroidEntryPoint
class BootReceiver : HiltBroadcastReceiver() {
    @Inject lateinit var settings: SettingsRepository

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val reason = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> ChargingMonitorService.REASON_BOOT
            Intent.ACTION_MY_PACKAGE_REPLACED -> ChargingMonitorService.REASON_UPDATED
            else -> return
        }
        PdLog.i("boot_receiver", "action" to intent.action, "enabled" to settings.current.monitorEnabled)
        if (settings.current.monitorEnabled) ChargingMonitorService.start(context, reason)
    }
}
