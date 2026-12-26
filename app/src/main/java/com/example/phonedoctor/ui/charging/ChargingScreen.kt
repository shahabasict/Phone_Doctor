package com.example.phonedoctor.ui.charging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.domain.battery.ChargerStats
import com.example.phonedoctor.ui.components.BarRow
import com.example.phonedoctor.ui.components.EmptyState
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.components.SegmentedTabs
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace

@Composable
fun ChargingScreen(onOpenSession: (Long) -> Unit, vm: ChargingViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    ChargingContent(
        state = state,
        onTab = vm::selectTab,
        onOpenSession = onOpenSession,
        onAddProfile = vm::addProfile,
        onUpdateProfile = vm::updateProfile,
        onArchiveProfile = vm::archiveProfile,
    )
}

@Composable
fun ChargingContent(
    state: ChargingUiState,
    onTab: (Int) -> Unit,
    onOpenSession: (Long) -> Unit,
    onAddProfile: (String, String) -> Unit,
    onUpdateProfile: (Long, String, String) -> Unit,
    onArchiveProfile: (Long) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ChargerProfileEntity?>(null) }
    val now = System.currentTimeMillis()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Charging", subtitle = "Sessions are recorded automatically")
        SegmentedTabs(listOf("Sessions", "Chargers"), state.tab, onTab, Modifier.padding(horizontal = PdSpace.page))
        Spacer(Modifier.height(PdSpace.sm))
        if (state.tab == 0) {
            if (state.loaded && state.sessions.isEmpty()) {
                EmptyState(
                    "No charging sessions yet",
                    "Plug in your charger. Each charge is recorded with power, temperature and speed.",
                    icon = Icons.Rounded.Bolt,
                )
            } else {
                val byDay = state.sessions.groupBy { Fmt.day(it.startTime) }
                LazyColumn(contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl)) {
                    byDay.forEach { (day, list) ->
                        item(key = "h_$day") { SectionLabel(day) }
                        item(key = "c_$day") {
                            PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 2.dp)) {
                                list.forEachIndexed { i, s ->
                                    if (i > 0) HorizontalDivider(color = PdColors.OutlineSoft)
                                    SessionRow(s, state.profiles, now) { onOpenSession(s.id) }
                                }
                            }
                        }
                    }
                    if (state.hiddenMicro > 0) {
                        item { InfoNote("${state.hiddenMicro} very short plug-ins hidden (change in Settings).", Modifier.padding(top = PdSpace.md)) }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl),
                verticalArrangement = Arrangement.spacedBy(PdSpace.md),
            ) {
                item {
                    SecondaryButton("Add charger", { showAdd = true }, Modifier.fillMaxWidth().testTag("add_charger"), icon = Icons.Rounded.Add)
                }
                item {
                    InfoNote("Android can't identify a charger or cable, only AC / USB / wireless. Name your chargers and tag sessions to compare them. Typical power uses the 20–60% range so different start levels compare fairly.")
                }
                val maxTypical = state.chargerStats.maxOfOrNull { it.typicalWatts ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
                val maxSpeed = state.chargerStats.maxOfOrNull { it.pctPerHour ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
                items(state.chargerStats, key = { it.key }) { stats ->
                    ChargerCard(
                        stats = stats,
                        profile = stats.profileId?.let { state.profiles[it] },
                        maxTypical = maxTypical,
                        maxSpeed = maxSpeed,
                        onEdit = { p -> editing = p },
                        onArchive = onArchiveProfile,
                    )
                }
                val unused = state.activeProfiles.filter { p -> state.chargerStats.none { it.profileId == p.id } }
                if (unused.isNotEmpty()) {
                    item { SectionLabel("No charges yet") }
                    items(unused, key = { "unused_${it.id}" }) { p ->
                        PdCard {
                            ProfileTitleRow(p.name, p.notes.ifBlank { "Tag a session to start comparing" }, p, { editing = it }, onArchiveProfile)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        ProfileDialog("New charger", onDismiss = { showAdd = false }, onConfirm = { n, notes -> onAddProfile(n, notes); showAdd = false })
    }
    editing?.let { p ->
        ProfileDialog(
            "Edit charger", initialName = p.name, initialNotes = p.notes,
            onDismiss = { editing = null },
            onConfirm = { n, notes -> onUpdateProfile(p.id, n, notes); editing = null },
        )
    }
}

@Composable
private fun ChargerCard(
    stats: ChargerStats,
    profile: ChargerProfileEntity?,
    maxTypical: Double,
    maxSpeed: Double,
    onEdit: (ChargerProfileEntity) -> Unit,
    onArchive: (Long) -> Unit,
) {
    val title = profile?.name ?: "Untagged · ${stats.plugType?.label ?: "Unknown"}"
    val subtitle = "${stats.sessions} charge${if (stats.sessions == 1) "" else "s"}" + (stats.lastUsed?.let { " · last ${Fmt.day(it)}" } ?: "")
    PdCard(modifier = Modifier.testTag("charger_${stats.key}")) {
        ProfileTitleRow(title, subtitle, profile, onEdit, onArchive)
        Spacer(Modifier.height(PdSpace.sm))
        BarRow("Typical power (20–60%)", Fmt.watts(stats.typicalWatts), ((stats.typicalWatts ?: 0.0) / maxTypical).toFloat())
        BarRow("Charge speed", Fmt.pctPerHour(stats.pctPerHour), ((stats.pctPerHour ?: 0.0) / maxSpeed).toFloat(), PdColors.Info)
        BarRow("Peak power", Fmt.watts(stats.peakWatts), ((stats.peakWatts ?: 0.0) / (maxTypical * 1.6)).toFloat(), PdColors.Good)
        BarRow("Peak temperature", Fmt.temp(stats.peakTempC), (((stats.peakTempC ?: 25.0) - 25.0) / 25.0).toFloat(), PdColors.Heat)
    }
}

@Composable
private fun ProfileTitleRow(
    title: String,
    subtitle: String,
    profile: ChargerProfileEntity?,
    onEdit: (ChargerProfileEntity) -> Unit,
    onArchive: (Long) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = PdColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
        }
        if (profile != null) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Charger options", tint = PdColors.TextTertiary)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = PdColors.SurfaceRaised) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onEdit(profile) })
                    DropdownMenuItem(text = { Text("Archive") }, onClick = { menu = false; onArchive(profile.id) })
                }
            }
        }
    }
}
