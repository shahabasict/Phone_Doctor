package com.example.phonedoctor.data.settings

import android.content.Context
import androidx.core.content.edit
import com.example.phonedoctor.domain.battery.CurrentSign
import com.example.phonedoctor.domain.battery.CurrentUnit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class AppSettings(
    val monitorEnabled: Boolean = false,
    val askTagOnPlug: Boolean = true,
    val heatAlerts: Boolean = true,
    val heatAlertC: Int = 42,
    /** Sampling interval for the first 10 minutes of a charge (catches peak power). */
    val fastSampleSec: Int = 5,
    /** Sampling interval after that. */
    val slowSampleSec: Int = 30,
    val designCapacityMah: Int? = null,
    val currentUnit: CurrentUnit = CurrentUnit.AUTO,
    val currentSign: CurrentSign = CurrentSign.AUTO,
    /** Hide sessions shorter than a minute with no level change (plug wiggles). */
    val hideMicroSessions: Boolean = true,
)

/** User preferences in SharedPreferences, exposed as a StateFlow. */
@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    val settings: StateFlow<AppSettings> = state.asStateFlow()
    val current: AppSettings get() = state.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(state.value)
        save(next)
        state.value = next
    }

    private fun load() = AppSettings(
        monitorEnabled = prefs.getBoolean(K_MONITOR, false),
        askTagOnPlug = prefs.getBoolean(K_ASK_TAG, true),
        heatAlerts = prefs.getBoolean(K_HEAT, true),
        heatAlertC = prefs.getInt(K_HEAT_C, 42),
        fastSampleSec = prefs.getInt(K_FAST, 5),
        slowSampleSec = prefs.getInt(K_SLOW, 30),
        designCapacityMah = prefs.getInt(K_DESIGN, 0).takeIf { it > 0 },
        currentUnit = enumOr(prefs.getString(K_UNIT, null), CurrentUnit.AUTO),
        currentSign = enumOr(prefs.getString(K_SIGN, null), CurrentSign.AUTO),
        hideMicroSessions = prefs.getBoolean(K_HIDE_MICRO, true),
    )

    private fun save(s: AppSettings) = prefs.edit {
        putBoolean(K_MONITOR, s.monitorEnabled)
        putBoolean(K_ASK_TAG, s.askTagOnPlug)
        putBoolean(K_HEAT, s.heatAlerts)
        putInt(K_HEAT_C, s.heatAlertC)
        putInt(K_FAST, s.fastSampleSec)
        putInt(K_SLOW, s.slowSampleSec)
        putInt(K_DESIGN, s.designCapacityMah ?: 0)
        putString(K_UNIT, s.currentUnit.name)
        putString(K_SIGN, s.currentSign.name)
        putBoolean(K_HIDE_MICRO, s.hideMicroSessions)
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default

    private companion object {
        const val K_MONITOR = "monitor_enabled"
        const val K_ASK_TAG = "ask_tag_on_plug"
        const val K_HEAT = "heat_alerts"
        const val K_HEAT_C = "heat_alert_c"
        const val K_FAST = "fast_sample_sec"
        const val K_SLOW = "slow_sample_sec"
        const val K_DESIGN = "design_capacity_mah"
        const val K_UNIT = "current_unit"
        const val K_SIGN = "current_sign"
        const val K_HIDE_MICRO = "hide_micro_sessions"
    }
}
