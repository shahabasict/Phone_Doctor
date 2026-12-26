package com.example.phonedoctor.receivers

import android.content.Context
import android.content.Intent
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.diagnostics.battery.MonitorNotifications
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Handles the one-tap charger buttons on the "Which charger is this?" notification. */
@AndroidEntryPoint
class ChargerTagReceiver : HiltBroadcastReceiver() {
    @Inject lateinit var charging: ChargingRepository
    @Inject lateinit var notifications: MonitorNotifications

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TAG) return
        val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
        val profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1)
        if (sessionId < 0 || profileId < 0) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                charging.tagSession(sessionId, profileId)
                notifications.cancelTagPrompt(sessionId)
                PdLog.i("session_tagged", "id" to sessionId, "profile" to profileId, "via" to "notification")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TAG = "com.example.phonedoctor.action.TAG_CHARGER"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_PROFILE_ID = "profile_id"
    }
}
