package com.example.phonedoctor.ui.charging

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.data.local.ChargingSessionEntity
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.domain.battery.ChargerComparison
import com.example.phonedoctor.domain.battery.ChargerStats
import com.example.phonedoctor.domain.battery.SessionFacts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChargingUiState(
    val tab: Int = 0,
    val sessions: List<ChargingSessionEntity> = emptyList(),
    val hiddenMicro: Int = 0,
    val profiles: Map<Long, ChargerProfileEntity> = emptyMap(),
    val activeProfiles: List<ChargerProfileEntity> = emptyList(),
    val chargerStats: List<ChargerStats> = emptyList(),
    val loaded: Boolean = false,
)

@HiltViewModel
class ChargingViewModel @Inject constructor(
    private val charging: ChargingRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val tab = MutableStateFlow(0)

    val state: StateFlow<ChargingUiState> = combine(
        tab,
        charging.observeRecentSessions(),
        charging.observeAllProfiles(),
        settings.settings,
    ) { t, sessions, profiles, s ->
        val visible = if (s.hideMicroSessions) sessions.filter { !it.isMicro() } else sessions
        val facts = sessions.filter { !it.isOpen && !it.isMicro() }.map {
            SessionFacts(it.chargerProfileId, it.plugType, it.startTime, it.typicalWatts, it.avgWatts, it.peakWatts, it.avgPctPerHour, it.peakTempC)
        }
        ChargingUiState(
            tab = t,
            sessions = visible,
            hiddenMicro = sessions.size - visible.size,
            profiles = profiles.associateBy { it.id },
            activeProfiles = profiles.filter { !it.archived },
            chargerStats = ChargerComparison.compute(facts),
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChargingUiState())

    fun selectTab(i: Int) { tab.value = i }

    fun addProfile(name: String, notes: String) {
        if (name.isBlank()) return
        viewModelScope.launch { charging.addProfile(name, notes) }
    }

    fun updateProfile(id: Long, name: String, notes: String) {
        if (name.isBlank()) return
        viewModelScope.launch { charging.updateProfile(id, name, notes) }
    }

    fun archiveProfile(id: Long) {
        viewModelScope.launch { charging.setProfileArchived(id, true) }
    }
}
