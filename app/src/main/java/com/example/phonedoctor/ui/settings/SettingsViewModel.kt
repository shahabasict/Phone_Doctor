package com.example.phonedoctor.ui.settings

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.data.export.ExportManager
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.data.settings.AppSettings
import com.example.phonedoctor.data.settings.EngineStateStore
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.battery.ChargingMonitorService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val monitorRunning: Boolean = false,
    val calibration: String = "",
    val unrestricted: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SettingsRepository,
    private val sampler: BatterySampler,
    private val engineStore: EngineStateStore,
    private val export: ExportManager,
    private val db: PhoneDoctorDatabase,
) : ViewModel() {
    private val extras = MutableStateFlow(Triple(sampler.calibrationSummary(), isUnrestricted(), null as String?))

    val state: StateFlow<SettingsUiState> = combine(repo.settings, ChargingMonitorService.isRunning, extras) { s, running, (cal, unr, msg) ->
        SettingsUiState(s, running, cal, unr, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun refresh() { extras.value = Triple(sampler.calibrationSummary(), isUnrestricted(), extras.value.third) }
    fun clearMessage() { extras.value = extras.value.copy(third = null) }
    private fun message(m: String) { extras.value = extras.value.copy(third = m) }

    fun setMonitor(enabled: Boolean) {
        repo.update { it.copy(monitorEnabled = enabled) }
        if (enabled) ChargingMonitorService.start(context, ChargingMonitorService.REASON_APP) else ChargingMonitorService.stop(context)
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        repo.update(transform)
        refresh()
    }

    fun resetCalibration() {
        engineStore.resetCalibration()
        refresh()
        message("Calibration reset. It will re-learn over the next readings.")
    }

    fun exportJson(uri: Uri) = viewModelScope.launch {
        runCatching { export.exportJson(uri) }
            .onSuccess { message("Exported $it sessions as JSON.") }
            .onFailure { message("Export failed: ${it.message}") }
    }

    fun exportCsv(uri: Uri) = viewModelScope.launch {
        runCatching { export.exportCsvZip(uri) }
            .onSuccess { message("Exported $it sessions as CSV (zip).") }
            .onFailure { message("Export failed: ${it.message}") }
    }

    fun deleteAll() = viewModelScope.launch {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        engineStore.lastKnown = null
        if (repo.current.monitorEnabled) {
            // Restart so an in-progress charge gets a fresh session.
            ChargingMonitorService.stop(context)
            ChargingMonitorService.start(context, ChargingMonitorService.REASON_APP)
        }
        message("All data deleted.")
    }

    private fun isUnrestricted(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
}
