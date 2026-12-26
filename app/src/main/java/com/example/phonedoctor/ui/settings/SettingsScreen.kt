package com.example.phonedoctor.ui.settings

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.BuildConfig
import com.example.phonedoctor.domain.battery.CurrentSign
import com.example.phonedoctor.domain.battery.CurrentUnit
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    var showCapacity by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::exportJson) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(vm::exportCsv) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Settings", onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl),
            verticalArrangement = Arrangement.spacedBy(PdSpace.sm),
        ) {
            state.message?.let { msg ->
                item {
                    PdCard(color = PdColors.AccentDim, onClick = vm::clearMessage) {
                        Text(msg, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextPrimary)
                    }
                }
            }
            item {
                SectionLabel("Charging monitor")
                PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 4.dp)) {
                    SwitchRow(
                        "Record charging sessions",
                        if (state.monitorRunning) "Running · silent notification" else if (s.monitorEnabled) "Enabled · starting" else "Off",
                        s.monitorEnabled, vm::setMonitor, "switch_monitor",
                    )
                    HorizontalDivider(color = PdColors.OutlineSoft)
                    SwitchRow("Ask which charger on plug-in", "One-tap buttons in a silent notification", s.askTagOnPlug, { v -> vm.update { it.copy(askTagOnPlug = v) } }, "switch_ask_tag")
                    HorizontalDivider(color = PdColors.OutlineSoft)
                    SwitchRow("Heat alerts", "Notify when the battery passes ${s.heatAlertC} °C while charging", s.heatAlerts, { v -> vm.update { it.copy(heatAlerts = v) } }, "switch_heat")
                    if (s.heatAlerts) {
                        ChoiceRow("Alert at", listOf("40 °C" to 40, "42 °C" to 42, "45 °C" to 45), s.heatAlertC) { v -> vm.update { it.copy(heatAlertC = v) } }
                    }
                }
            }
            item {
                SectionLabel("Sampling while charging")
                PdCard {
                    ChoiceRow("First 10 minutes", listOf("2 s" to 2, "5 s" to 5, "10 s" to 10), s.fastSampleSec) { v -> vm.update { it.copy(fastSampleSec = v) } }
                    ChoiceRow("After that", listOf("15 s" to 15, "30 s" to 30, "60 s" to 60), s.slowSampleSec) { v -> vm.update { it.copy(slowSampleSec = v) } }
                    InfoNote("Sampling only happens while plugged in and charging, powered by the charger. On battery the app does nothing until the screen turns on/off or you plug in.")
                }
            }
            item {
                SectionLabel("Battery")
                PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { showCapacity = true }.padding(vertical = 12.dp).testTag("design_capacity")) {
                        Column(Modifier.weight(1f)) {
                            Text("Design capacity", style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary)
                            Text("From the spec sheet (e.g. 5000 mAh). Enables a true health %.", style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
                        }
                        Text(s.designCapacityMah?.let { "$it mAh" } ?: "Not set", style = MaterialTheme.typography.bodyMedium, color = PdColors.Accent)
                    }
                }
            }
            item {
                SectionLabel("Measurement calibration")
                PdCard {
                    Text(state.calibration, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextPrimary)
                    Spacer(Modifier.height(PdSpace.sm))
                    ChoiceRow("Current units", listOf("Auto" to CurrentUnit.AUTO, "µA" to CurrentUnit.MICROAMPS, "mA" to CurrentUnit.MILLIAMPS), s.currentUnit) { v -> vm.update { it.copy(currentUnit = v) } }
                    ChoiceRow("Current sign", listOf("Auto" to CurrentSign.AUTO, "Normal" to CurrentSign.NORMAL, "Inverted" to CurrentSign.INVERTED), s.currentSign) { v -> vm.update { it.copy(currentSign = v) } }
                    InfoNote("Phones report charging current differently. Auto-detect works for most; if power shows negative while charging, choose Inverted.")
                    Spacer(Modifier.height(PdSpace.sm))
                    SecondaryButton("Re-learn calibration", vm::resetCalibration, Modifier.fillMaxWidth())
                }
            }
            item {
                SectionLabel("Background reliability")
                PdCard {
                    Text(
                        if (state.unrestricted) "Battery usage: Unrestricted" else "Battery usage: Optimized",
                        style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary,
                    )
                    Text(
                        "Some phones (Samsung especially) put apps to sleep. Setting Phone Doctor to Unrestricted only keeps it alive to catch plug-in events. It does not make it use more battery, because it does nothing on battery.",
                        style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary,
                    )
                    Spacer(Modifier.height(PdSpace.sm))
                    SecondaryButton("Open app battery settings", {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    }, Modifier.fillMaxWidth())
                }
            }
            item {
                SectionLabel("Data")
                PdCard(padding = PaddingValues(horizontal = PdSpace.lg, vertical = 4.dp)) {
                    SwitchRow("Hide very short plug-ins", "Under a minute with no charge gained", s.hideMicroSessions, { v -> vm.update { it.copy(hideMicroSessions = v) } }, "switch_hide_micro")
                    HorizontalDivider(color = PdColors.OutlineSoft)
                    ActionRow("Export as JSON", "Everything, one file") { jsonLauncher.launch("phonedoctor-$stamp.json") }
                    HorizontalDivider(color = PdColors.OutlineSoft)
                    ActionRow("Export as CSV", "Zip with one CSV per table") { csvLauncher.launch("phonedoctor-$stamp.zip") }
                    HorizontalDivider(color = PdColors.OutlineSoft)
                    ActionRow("Delete all data", "Sessions, samples, events and check history", danger = true) { confirmDelete = true }
                }
            }
            item {
                SectionLabel("About")
                PdCard {
                    Text("Phone Doctor ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary)
                    Text(
                        "Offline by design: the app has no internet permission. All data stays on this phone unless you export it.",
                        style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary,
                    )
                }
            }
        }
    }

    if (showCapacity) {
        CapacityDialog(s.designCapacityMah, onDismiss = { showCapacity = false }) { v ->
            vm.update { it.copy(designCapacityMah = v) }
            showCapacity = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            onDismissRequest = { confirmDelete = false },
            containerColor = PdColors.SurfaceRaised,
            title = { Text("Delete all data?") },
            text = { Text("This removes every session, sample, event and check result. Settings are kept. Export first if you want a copy.", color = PdColors.TextSecondary) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteAll() }, modifier = Modifier.testTag("confirm_delete_all")) { Text("Delete", color = PdColors.Bad) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = PdColors.TextSecondary) } },
        )
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
        }
        Spacer(Modifier.width(PdSpace.md))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = PdColors.OnAccent,
                checkedTrackColor = PdColors.Accent,
                uncheckedThumbColor = PdColors.TextSecondary,
                uncheckedTrackColor = PdColors.SurfaceHigh,
                uncheckedBorderColor = PdColors.Outline,
            ),
        )
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) PdColors.Bad else PdColors.TextPrimary)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
    }
}

@Composable
private fun <T> ChoiceRow(label: String, options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextSecondary, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (text, value) ->
                val sel = value == selected
                Text(
                    text,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (sel) PdColors.OnAccent else PdColors.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) PdColors.Accent else PdColors.SurfaceHigh)
                        .clickable { onSelect(value) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CapacityDialog(current: Int?, onDismiss: () -> Unit, onSave: (Int?) -> Unit) {
    var text by remember { mutableStateOf(current?.toString() ?: "") }
    val value = text.toIntOrNull()?.takeIf { it in 500..20000 }
    LaunchedEffect(Unit) {}
    AlertDialog(
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        onDismissRequest = onDismiss,
        containerColor = PdColors.SurfaceRaised,
        title = { Text("Design capacity") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(5) },
                    label = { Text("mAh, e.g. 5000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = PdColors.Accent, unfocusedBorderColor = PdColors.Outline, cursorColor = PdColors.Accent),
                    modifier = Modifier.testTag("capacity_input"),
                )
                Spacer(Modifier.height(8.dp))
                Text("Leave empty to compare against the best capacity this phone has shown.", style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }, enabled = text.isEmpty() || value != null) { Text("Save", color = PdColors.Accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = PdColors.TextSecondary) } },
    )
}
