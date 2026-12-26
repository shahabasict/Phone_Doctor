package com.example.phonedoctor

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.ChargingMonitorService
import com.example.phonedoctor.ui.navigation.DeepLink
import com.example.phonedoctor.ui.navigation.PhoneDoctorRoot
import com.example.phonedoctor.ui.theme.PhoneDoctorTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Single activity. FragmentActivity (not ComponentActivity) because BiometricPrompt needs it. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var settings: SettingsRepository

    private val deepLink = mutableStateOf<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            PhoneDoctorTheme {
                PhoneDoctorRoot(deepLink = deepLink.value, onDeepLinkConsumed = { deepLink.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        // The app is in the foreground here, so starting the foreground service is always allowed.
        if (settings.current.monitorEnabled && !ChargingMonitorService.isRunning.value) {
            ChargingMonitorService.start(this, ChargingMonitorService.REASON_APP)
        }
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val sessionId = intent.getLongExtra(EXTRA_OPEN_SESSION_ID, -1)
        if (sessionId > 0) {
            deepLink.value = DeepLink(sessionId, intent.getBooleanExtra(EXTRA_OPEN_TAG, false))
            intent.removeExtra(EXTRA_OPEN_SESSION_ID)
        }
        // Debug builds only: lets the device test scripts turn the monitor on without tapping.
        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_ENABLE_MONITOR, false)) {
            settings.update { it.copy(monitorEnabled = true) }
            ChargingMonitorService.start(this, ChargingMonitorService.REASON_APP)
        }
    }

    companion object {
        const val EXTRA_OPEN_SESSION_ID = "open_session_id"
        const val EXTRA_OPEN_TAG = "open_tag"
        const val EXTRA_DEBUG_ENABLE_MONITOR = "debug_enable_monitor"
    }
}
