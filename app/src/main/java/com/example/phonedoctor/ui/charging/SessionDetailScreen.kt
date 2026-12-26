package com.example.phonedoctor.ui.charging

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.ui.components.ChartPoint
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.LineChart
import com.example.phonedoctor.ui.components.MetricGrid
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(onBack: () -> Unit, vm: SessionDetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showTagSheet by rememberSaveable { mutableStateOf(false) }
    var showNewProfile by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (vm.openTagOnStart) showTagSheet = true }

    val s = state.session
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = when {
                s == null -> "Session"
                else -> state.profileName ?: "Untagged · ${s.plugType.label}"
            },
            subtitle = s?.let { Fmt.full(it.startTime) },
            onBack = onBack,
        ) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Session options", tint = PdColors.TextSecondary) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = PdColors.SurfaceRaised) {
                    DropdownMenuItem(text = { Text("Delete session") }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        if (s == null) {
            if (state.loaded) Text("This session no longer exists.", color = PdColors.TextSecondary, modifier = Modifier.padding(PdSpace.page))
            return@Column
        }
        val sum = state.summary
        val now = System.currentTimeMillis()
        LazyColumn(
            contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl),
            verticalArrangement = Arrangement.spacedBy(PdSpace.md),
        ) {
            item {
                PdCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Charger", style = MaterialTheme.typography.labelMedium, color = PdColors.TextSecondary)
                            Text(state.profileName ?: "Not tagged", style = MaterialTheme.typography.titleMedium, color = PdColors.TextPrimary)
                            Text("Detected: ${s.plugType.label}", style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
                        }
                        SecondaryButton(if (state.profileName == null) "Tag" else "Change", { showTagSheet = true }, Modifier.testTag("tag_session"))
                    }
                }
            }
            item {
                PdCard {
                    val endLevel = s.endLevel ?: state.samples.lastOrNull()?.levelPct
                    MetricGrid(
                        listOf(
                            Triple("Gained", endLevel?.let { "+${it - s.startLevel}" } ?: "—", "%"),
                            Triple("Duration", Fmt.duration(s.durationMs(now)), null),
                            Triple("Typical power", Fmt.num(sum?.typicalWatts, 1), "W"),
                            Triple("Peak power", Fmt.num(sum?.peakWatts ?: s.peakWatts, 1), "W"),
                            Triple("Speed", Fmt.num(sum?.avgPctPerHour, 1), "%/h"),
                            Triple("Peak temp", Fmt.num(sum?.peakTempC ?: s.peakTempC, 1), "°C"),
                            Triple("Capacity est.", sum?.capacityEstimateMah?.let { "%,d".format(it.roundToInt()) } ?: "—", "mAh"),
                            Triple("Throttle events", (sum?.throttleEvents ?: s.throttleEvents).toString(), null),
                        ),
                    )
                    if (s.isOpen) {
                        Spacer(Modifier.height(PdSpace.sm))
                        InfoNote("Still charging. Numbers update as samples arrive.")
                    }
                }
            }
            val charging = state.samples
            item {
                SectionLabel("Power into battery")
                PdCard {
                    LineChart(
                        points = charging.mapNotNull { p -> p.watts?.let { ChartPoint(p.timestamp, it) } },
                        unit = "W",
                        markers = sum?.throttleTimestamps.orEmpty(),
                    )
                    if ((sum?.throttleEvents ?: 0) > 0) InfoNote("Dashed lines mark sudden power drops below 80% (often heat throttling).")
                }
            }
            item {
                SectionLabel("Battery temperature")
                PdCard {
                    LineChart(
                        points = charging.mapNotNull { p -> p.tempC?.let { ChartPoint(p.timestamp, it) } },
                        unit = "°C", color = PdColors.Heat, yFloor = null,
                    )
                }
            }
            item {
                SectionLabel("Battery level")
                PdCard {
                    LineChart(
                        points = charging.map { ChartPoint(it.timestamp, it.levelPct.toDouble()) },
                        unit = "%", color = PdColors.Info, decimals = 0, yFloor = null,
                    )
                }
            }
            item {
                SectionLabel("Details")
                PdCard {
                    KeyValueRow("Start → end", "${s.startLevel}% → ${s.endLevel?.let { "$it%" } ?: "now"}")
                    KeyValueRow("Average power", Fmt.watts(sum?.avgWatts))
                    KeyValueRow("Android predicted full at", s.predictedFullAt?.let { Fmt.time(it) } ?: "—")
                    KeyValueRow("Actually full at", s.reachedFullAt?.let { Fmt.time(it) } ?: "—")
                    if (s.predictedFullAt != null && s.reachedFullAt != null) {
                        val diffMin = (s.reachedFullAt - s.predictedFullAt) / 60_000.0
                        KeyValueRow("Prediction error", "${if (diffMin >= 0) "+" else "−"}${abs(diffMin).roundToInt()} min")
                    }
                    s.chargingStoppedAtLevel?.let { lvl ->
                        KeyValueRow("Charging stopped at", "$lvl%")
                        if (lvl < 100) InfoNote("Stopped below 100% while plugged in: usually a battery-protection limit (e.g. Samsung's 80/85% cap).")
                    }
                    KeyValueRow("Samples", "${state.samples.size}")
                    if (state.samples.any { it.status == ChargeStatus.DISCHARGING }) {
                        InfoNote("Some samples show the battery draining while plugged in: the phone used more power than the charger supplied.")
                    }
                    if (s.flapCount > 0) InfoNote("${s.flapCount} quick unplug/replug events were merged into this session. Check the cable and port.")
                    if (s.approximate) InfoNote("Approximate: the app was not running for part of this session, so times are estimates.")
                    if (s.partialStart) InfoNote("Monitoring started while already plugged in, so the real start was earlier.")
                }
            }
        }
    }

    if (showTagSheet) {
        ModalBottomSheet(onDismissRequest = { showTagSheet = false }, containerColor = PdColors.SurfaceRaised) {
            TagSheetContent(
                profiles = state.profiles,
                selectedId = s?.chargerProfileId,
                onSelect = { vm.tag(it); showTagSheet = false },
                onNew = { showTagSheet = false; showNewProfile = true },
            )
        }
    }
    if (showNewProfile) {
        ProfileDialog(
            "New charger", confirmLabel = "Save & tag",
            onDismiss = { showNewProfile = false },
            onConfirm = { n, notes -> vm.addProfileAndTag(n, notes); showNewProfile = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = PdColors.SurfaceRaised,
            title = { Text("Delete this session?") },
            text = { Text("Its samples are deleted too. This can't be undone.", color = PdColors.TextSecondary) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text("Delete", color = PdColors.Bad) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = PdColors.TextSecondary) } },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TagSheetContent(
    profiles: List<ChargerProfileEntity>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onNew: () -> Unit,
) {
    Column(Modifier.semantics { testTagsAsResourceId = true }.fillMaxWidth().padding(horizontal = PdSpace.page).navigationBarsPadding().padding(bottom = PdSpace.lg)) {
        Text("Which charger was this?", style = MaterialTheme.typography.titleLarge, color = PdColors.TextPrimary)
        Spacer(Modifier.height(PdSpace.md))
        profiles.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(p.id) }.padding(vertical = 14.dp).testTag("pick_profile_${p.id}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary, modifier = Modifier.weight(1f))
                if (p.id == selectedId) Icon(Icons.Rounded.Check, null, tint = PdColors.Accent)
            }
        }
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onNew).padding(vertical = 14.dp).testTag("new_profile"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Add, null, tint = PdColors.Accent)
            Spacer(Modifier.width(PdSpace.sm))
            Text("New charger…", style = MaterialTheme.typography.bodyLarge, color = PdColors.Accent)
        }
        if (selectedId != null) {
            Row(Modifier.fillMaxWidth().clickable { onSelect(null) }.padding(vertical = 14.dp)) {
                Text("Remove tag", style = MaterialTheme.typography.bodyLarge, color = PdColors.TextSecondary)
            }
        }
    }
}
