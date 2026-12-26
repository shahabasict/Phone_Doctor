package com.example.phonedoctor.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.data.local.ChargingSessionEntity
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.data.repository.EventRepository
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.battery.ChargingMonitorService
import com.example.phonedoctor.domain.battery.CapacitySummary
import com.example.phonedoctor.domain.battery.CapacityTrend
import com.example.phonedoctor.domain.battery.DrainCalculator
import com.example.phonedoctor.domain.battery.DrainStats
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.domain.health.HealthInputs
import com.example.phonedoctor.domain.health.HealthScore
import com.example.phonedoctor.domain.health.HealthScoreCalculator
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.ui.charging.isMicro
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeDerived(
    val health: HealthScore = HealthScoreCalculator.compute(HealthInputs(null, emptyList(), null, null, emptyMap())),
    val lastSession: ChargingSessionEntity? = null,
    val openSession: ChargingSessionEntity? = null,
    val profiles: Map<Long, ChargerProfileEntity> = emptyMap(),
    val capacity: CapacitySummary = CapacityTrend.summarize(emptyList(), null),
    val capacityHistory: List<Double> = emptyList(),
    val drain: DrainStats? = null,
    val dueModules: List<CheckModule> = emptyList(),
)

data class HomeUiState(
    val monitorEnabled: Boolean = false,
    val monitorRunning: Boolean = false,
    val live: BatteryReading? = null,
    val derived: HomeDerived = HomeDerived(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val sampler: BatterySampler,
    charging: ChargingRepository,
    events: EventRepository,
    checks: CheckRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {

    /** Live reading every 2 s, only while the screen is visible (stops 5 s after the UI stops collecting). */
    private val live = flow {
        while (true) {
            emit(sampler.read())
            delay(2_000)
        }
    }.flowOn(Dispatchers.Default)

    private val drain = events.observeSince(clock.now() - 7 * DAY_MS)
        .map { list -> DrainCalculator.compute(list.map { it.toPowerEvent() }) }

    private val derived = combine(
        settings.settings,
        charging.observeClosedSessions(),
        charging.observeAllProfiles(),
        charging.observeOpenSession(),
        combine(drain, checks.observeLatestPerType()) { d, l -> d to l },
    ) { s, closed, profiles, open, (drainStats, latest) ->
        val estimates = closed.mapNotNull { it.capacityEstimateMah }
        val capacity = CapacityTrend.summarize(estimates, s.designCapacityMah)
        val peakTemps = closed.filter { (it.endTime ?: 0) - it.startTime >= 10 * 60_000 }.mapNotNull { it.peakTempC }
        val resistance = latest[CheckType.DRAIN_LOAD]?.let { CheckRepository.decode(it).values["resistance_mohm"] }
        val health = HealthScoreCalculator.compute(
            HealthInputs(
                capacityRatio = capacity.ratio,
                recentPeakTempsC = peakTemps,
                screenOffDrainPctPerHour = drainStats.screenOffPctPerHour,
                latestResistanceMohm = resistance,
                latestCheckStatuses = latest.mapValues { it.value.status },
            ),
        )
        val now = clock.now()
        val due = CheckModule.entries.filter { m ->
            CheckType.forModule(m).all { t -> latest[t]?.let { now - it.timestamp > 30 * DAY_MS } ?: true }
        }
        HomeDerived(
            health = health,
            lastSession = closed.lastOrNull { !it.isMicro() },
            openSession = open,
            profiles = profiles.associateBy { it.id },
            capacity = capacity,
            capacityHistory = estimates.takeLast(20),
            drain = drainStats,
            dueModules = due,
        )
    }

    val state: StateFlow<HomeUiState> = combine(
        settings.settings, ChargingMonitorService.isRunning, live, derived,
    ) { s, running, r, d ->
        HomeUiState(monitorEnabled = s.monitorEnabled, monitorRunning = running, live = r, derived = d)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun enableMonitor(start: () -> Unit) {
        settings.update { it.copy(monitorEnabled = true) }
        start()
    }

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}
