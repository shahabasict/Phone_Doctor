package com.example.phonedoctor.ui.charging

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.phonedoctor.data.local.ChargeSampleEntity
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.data.local.ChargingSessionEntity
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.domain.battery.SessionStats
import com.example.phonedoctor.domain.battery.SessionSummary
import com.example.phonedoctor.ui.navigation.SessionDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SessionDetailUiState(
    val loaded: Boolean = false,
    val session: ChargingSessionEntity? = null,
    val samples: List<ChargeSampleEntity> = emptyList(),
    val profiles: List<ChargerProfileEntity> = emptyList(),
    val profileName: String? = null,
    /** Recomputed live from samples (needed while the session is still open). */
    val summary: SessionSummary? = null,
)

@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val charging: ChargingRepository,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<SessionDetailRoute>()
    val sessionId: Long = route.sessionId
    val openTagOnStart: Boolean = route.openTag

    val state: StateFlow<SessionDetailUiState> = combine(
        charging.observeSession(sessionId),
        charging.observeSamples(sessionId),
        charging.observeAllProfiles(),
    ) { s, samples, profiles ->
        val summary = s?.let {
            SessionStats.compute(
                samples.map { p -> p.toPoint() },
                it.startLevel,
                it.startChargeCounterUah,
                it.endLevel ?: samples.lastOrNull()?.levelPct,
                it.endChargeCounterUah,
            )
        }
        SessionDetailUiState(
            loaded = true,
            session = s,
            samples = samples,
            profiles = profiles.filter { !it.archived },
            profileName = s?.chargerProfileId?.let { id -> profiles.firstOrNull { it.id == id }?.name },
            summary = summary,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionDetailUiState())

    fun tag(profileId: Long?) {
        viewModelScope.launch { charging.tagSession(sessionId, profileId) }
    }

    fun addProfileAndTag(name: String, notes: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = charging.addProfile(name, notes)
            charging.tagSession(sessionId, id)
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            charging.deleteSession(sessionId)
            onDone()
        }
    }
}
