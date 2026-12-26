package com.example.phonedoctor.ui.history

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.data.local.CheckResultEntity
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.domain.checks.CheckDefinitions
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.components.ChartPoint
import com.example.phonedoctor.ui.components.EmptyState
import com.example.phonedoctor.ui.components.LineChart
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.components.StatusPill
import com.example.phonedoctor.ui.navigation.CheckHistoryRoute
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryRow(val type: CheckType, val latest: CheckResultEntity?, val runs: Int)

@HiltViewModel
class HistoryViewModel @Inject constructor(checks: CheckRepository) : ViewModel() {
    val rows: StateFlow<List<HistoryRow>?> = combine(checks.observeLatestPerType(), checks.observeCounts()) { latest, counts ->
        val byType = counts.associate { it.type to it.runs }
        CheckType.entries.map { HistoryRow(it, latest[it], byType[it] ?: 0) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun HistoryScreen(onOpenType: (CheckType) -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("History", subtitle = "Every check run, with trends")
        val list = rows ?: return@Column
        if (list.none { it.runs > 0 }) {
            EmptyState("No history yet", "Run a check from the Checks tab. Each run is kept so you can spot changes over time.", icon = Icons.Rounded.History)
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl)) {
            val groups = CheckModule.entries.map { m -> m.title to list.filter { it.type.module == m } } +
                listOf("Background" to list.filter { it.type == CheckType.DAILY_SNAPSHOT })
            groups.forEach { (title, items) ->
                item(key = "h_$title") { SectionLabel(title) }
                item(key = "c_$title") {
                    PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 2.dp)) {
                        items.forEachIndexed { i, row ->
                            if (i > 0) HorizontalDivider(color = PdColors.OutlineSoft)
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = row.runs > 0) { onOpenType(row.type) }
                                    .padding(vertical = 12.dp).testTag("history_row_${row.type.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.type.title, style = MaterialTheme.typography.titleSmall, color = if (row.runs > 0) PdColors.TextPrimary else PdColors.TextTertiary)
                                    Text(
                                        if (row.runs == 0) "Not run yet" else "${row.runs} run${if (row.runs == 1) "" else "s"} · last ${Fmt.ago(row.latest!!.timestamp)}",
                                        style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary,
                                    )
                                }
                                if (row.latest != null) StatusPill(row.latest.status)
                                if (row.runs > 0) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = PdColors.TextTertiary)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- One check type ----

data class CheckHistoryUiState(val type: CheckType, val results: List<CheckResultEntity> = emptyList(), val loaded: Boolean = false)

@HiltViewModel
class CheckHistoryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val checks: CheckRepository,
) : ViewModel() {
    val type: CheckType = CheckType.valueOf(savedStateHandle.toRoute<CheckHistoryRoute>().type)
    val state: StateFlow<CheckHistoryUiState> = combine(checks.observeByType(type), checks.observeCounts()) { r, _ ->
        CheckHistoryUiState(type, r, true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CheckHistoryUiState(type))

    fun delete(id: Long) { viewModelScope.launch { checks.delete(id) } }
}

@Composable
fun CheckHistoryScreen(onBack: () -> Unit, vm: CheckHistoryViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val primary = CheckDefinitions.primary(state.type)
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(state.type.title, subtitle = "${state.results.size} runs", onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl),
            verticalArrangement = Arrangement.spacedBy(PdSpace.md),
        ) {
            if (primary != null) {
                val points = state.results.reversed().mapNotNull { r ->
                    CheckRepository.decode(r).values[primary.key]?.let { ChartPoint(r.timestamp, it) }
                }
                item {
                    SectionLabel("${primary.label} over time")
                    PdCard {
                        LineChart(points, unit = primary.unit, decimals = primary.decimals, yFloor = null, gapMs = Long.MAX_VALUE, xLabel = { Fmt.day(it) })
                    }
                }
            }
            if (state.results.isNotEmpty()) item { SectionLabel("Runs") }
            items(state.results, key = { it.id }) { r ->
                var expanded by remember { mutableStateOf(false) }
                val idx = state.results.indexOf(r)
                if (expanded) {
                    Column(Modifier.animateContentSize()) {
                        ResultCard(state.type, LastTwo(r, state.results.getOrNull(idx + 1)))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { expanded = false }) { Text("Collapse", color = PdColors.TextSecondary) }
                            TextButton(onClick = { vm.delete(r.id) }) { Text("Delete run", color = PdColors.Bad) }
                        }
                    }
                } else {
                    PdCard(onClick = { expanded = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.summary, style = MaterialTheme.typography.titleSmall, color = PdColors.TextPrimary)
                                Text(Fmt.dayTime(r.timestamp), style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
                            }
                            Spacer(Modifier.width(8.dp))
                            StatusPill(r.status)
                        }
                    }
                }
            }
            if (state.loaded && state.results.isEmpty()) item { Spacer(Modifier.height(8.dp)); Text("No runs yet.", color = PdColors.TextSecondary, modifier = Modifier.padding(8.dp)) }
        }
    }
}
