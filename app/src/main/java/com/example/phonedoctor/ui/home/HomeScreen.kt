package com.example.phonedoctor.ui.home

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.diagnostics.battery.ChargingMonitorService
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.ui.charging.SessionRow
import com.example.phonedoctor.ui.components.HealthRing
import com.example.phonedoctor.ui.components.IconBubble
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.MetricGrid
import com.example.phonedoctor.ui.components.MetricTile
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.PrimaryButton
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.components.Sparkline
import com.example.phonedoctor.ui.theme.NumericStyle
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onOpenModule: (CheckModule) -> Unit,
    onOpenCharging: () -> Unit,
    vm: HomeViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val startMonitor = { vm.enableMonitor { ChargingMonitorService.start(context, ChargingMonitorService.REASON_APP) } }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startMonitor() }
    val onEnable = {
        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else startMonitor()
    }
    HomeContent(state, onEnable, onOpenSettings, onOpenSession, onOpenModule, onOpenCharging)
}

@Composable
fun HomeContent(
    state: HomeUiState,
    onEnableMonitor: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onOpenModule: (CheckModule) -> Unit,
    onOpenCharging: () -> Unit,
) {
    val d = state.derived
    val now = state.live?.timestamp ?: System.currentTimeMillis()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Phone Doctor", subtitle = "Hardware health locker") {
            IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("open_settings")) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = PdColors.TextSecondary)
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl),
            verticalArrangement = Arrangement.spacedBy(PdSpace.md),
        ) {
            if (!state.monitorEnabled) {
                item { SetupCard(onEnableMonitor) }
            }
            item { HealthCard(state) }
            item { LiveCard(state.live) }
            d.openSession?.let { open ->
                item {
                    PdCard(onClick = { onOpenSession(open.id) }) {
                        Text("Charging now", style = MaterialTheme.typography.labelMedium, color = PdColors.Accent)
                        SessionRow(open, d.profiles, now) { onOpenSession(open.id) }
                    }
                }
            }
            item {
                SectionLabel("Last charge", action = { Text("All", color = PdColors.Accent, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable(onClick = onOpenCharging)) })
                PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 4.dp)) {
                    val last = d.lastSession
                    if (last == null) {
                        Text(
                            if (state.monitorEnabled) "Plug in a charger. Sessions are recorded automatically." else "Turn on the monitor to record charging sessions.",
                            style = MaterialTheme.typography.bodyMedium, color = PdColors.TextSecondary,
                            modifier = Modifier.padding(vertical = PdSpace.md),
                        )
                    } else {
                        SessionRow(last, d.profiles, now) { onOpenSession(last.id) }
                    }
                }
            }
            item { CapacityCard(state) }
            item { DrainCard(state) }
            if (d.dueModules.isNotEmpty()) {
                item {
                    SectionLabel("Checks to run")
                    PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 4.dp)) {
                        d.dueModules.forEach { m ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onOpenModule(m) }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(m.title, style = MaterialTheme.typography.titleSmall, color = PdColors.TextPrimary)
                                    Text(m.subtitle, style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
                                }
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = PdColors.TextTertiary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupCard(onEnable: () -> Unit) {
    PdCard(color = PdColors.SurfaceRaised) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Rounded.NotificationsActive)
            Spacer(Modifier.width(PdSpace.md))
            Column(Modifier.weight(1f)) {
                Text("Turn on charging monitor", style = MaterialTheme.typography.titleMedium, color = PdColors.TextPrimary)
                Text(
                    "Records every charge automatically. Samples only while plugged in, so it uses no battery when unplugged.",
                    style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary,
                )
            }
        }
        Spacer(Modifier.height(PdSpace.md))
        PrimaryButton("Enable monitor", onEnable, Modifier.fillMaxWidth().testTag("enable_monitor"))
    }
}

@Composable
private fun HealthCard(state: HomeUiState) {
    var expanded by remember { mutableStateOf(false) }
    val h = state.derived.health
    PdCard(modifier = Modifier.animateContentSize().testTag("health_card"), onClick = { expanded = !expanded }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HealthRing(h.score)
            Spacer(Modifier.width(PdSpace.lg))
            Column(Modifier.weight(1f)) {
                Text("Health score", style = MaterialTheme.typography.labelMedium, color = PdColors.TextSecondary)
                Text(h.grade, style = MaterialTheme.typography.titleLarge, color = PdColors.TextPrimary)
                val known = h.components.count { it.score != null }
                Text("Based on $known of ${h.components.size} signals · tap for details", style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
            }
        }
        if (expanded) {
            Spacer(Modifier.height(PdSpace.md))
            h.components.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.label, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextPrimary)
                        Text(c.detail, style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
                    }
                    Text(
                        c.score?.toString() ?: "—",
                        style = MaterialTheme.typography.titleMedium.merge(NumericStyle),
                        color = when {
                            c.score == null -> PdColors.TextTertiary
                            c.score >= 70 -> PdColors.Good
                            c.score >= 50 -> PdColors.Warn
                            else -> PdColors.Bad
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveCard(r: BatteryReading?) {
    PdCard(modifier = Modifier.testTag("live_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Battery now", style = MaterialTheme.typography.labelMedium, color = PdColors.TextSecondary)
                Text(
                    r?.let { "${it.levelPct}%" } ?: "—",
                    style = MaterialTheme.typography.displaySmall.merge(NumericStyle),
                    color = PdColors.TextPrimary,
                )
                Text(statusText(r), style = MaterialTheme.typography.bodyMedium, color = if (r?.isCharging == true) PdColors.Accent else PdColors.TextSecondary)
            }
            Icon(
                if (r?.isPlugged == true) Icons.Rounded.BatteryChargingFull else Icons.Rounded.Bolt,
                contentDescription = null,
                tint = if (r?.isPlugged == true) PdColors.Accent else PdColors.TextTertiary,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(PdSpace.lg))
        MetricGrid(
            listOf(
                Triple("Power", Fmt.num(r?.watts, 1), "W"),
                Triple("Current", Fmt.num(r?.currentMa, 0), "mA"),
                Triple("Voltage", Fmt.num(r?.voltageMv?.div(1000.0), 2), "V"),
                Triple("Temperature", Fmt.num(r?.tempC, 1), "°C"),
            ),
        )
        if (r?.isPlugged == true) {
            Spacer(Modifier.height(PdSpace.sm))
            InfoNote("Power is measured at the battery. Wall power is a little higher (phone use and losses).")
        }
    }
}

private fun statusText(r: BatteryReading?): String = when {
    r == null -> "Reading…"
    r.status == ChargeStatus.CHARGING -> "Charging · ${r.plugType.label}"
    r.isPlugged && r.status == ChargeStatus.FULL -> "Full · ${r.plugType.label}"
    r.isPlugged -> "Plugged in, not charging · ${r.plugType.label}"
    else -> "On battery"
}

@Composable
private fun CapacityCard(state: HomeUiState) {
    val c = state.derived.capacity
    SectionLabel("Battery capacity")
    PdCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MetricTile(
                "Estimated full capacity",
                c.currentMah?.let { "%,d".format(it.roundToInt()) } ?: "—",
                Modifier.weight(1f),
                unit = "mAh",
                caption = when {
                    c.ratio == null -> "Needs one charge of 20%+"
                    c.designMah != null -> "${(c.ratio * 100).roundToInt()}% of design (${c.designMah} mAh)"
                    else -> "${(c.ratio * 100).roundToInt()}% of best observed"
                },
            )
            Sparkline(state.derived.capacityHistory, Modifier.width(96.dp).height(36.dp))
        }
        if (c.sampleCount > 0) {
            Spacer(Modifier.height(PdSpace.sm))
            InfoNote("From ${c.sampleCount} charge${if (c.sampleCount == 1) "" else "s"}: charge added ÷ percent added. Set your design capacity in Settings for a true health %.")
        }
    }
}

@Composable
private fun DrainCard(state: HomeUiState) {
    val d = state.derived.drain
    SectionLabel("Drain · last 7 days")
    PdCard {
        KeyValueRow("Screen on", d?.screenOnPctPerHour?.let { Fmt.pctPerHour(it) } ?: "collecting…")
        KeyValueRow("Screen off", d?.screenOffPctPerHour?.let { Fmt.pctPerHour(it) } ?: "collecting…")
        KeyValueRow("Overnight", d?.overnightPctPerHour?.let { Fmt.pctPerHour(it) } ?: "collecting…")
        if (d != null && (d.screenOnMa != null || d.screenOffMa != null)) {
            KeyValueRow("Average current (on / off)", "${Fmt.num(d.screenOnMa, 0)} / ${Fmt.num(d.screenOffMa, 0)} mA")
        }
        Spacer(Modifier.height(4.dp))
        InfoNote("Calculated from screen on/off and plug events only. Nothing is polled on battery.")
    }
}
