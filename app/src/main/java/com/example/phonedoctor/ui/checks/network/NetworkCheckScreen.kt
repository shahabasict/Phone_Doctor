package com.example.phonedoctor.ui.checks.network

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.diagnostics.network.WifiReader
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.ModuleScaffold
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.checks.TestCard
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace

@Composable
fun NetworkCheckScreen(onBack: () -> Unit, onHistory: (CheckType) -> Unit, vm: NetworkCheckViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.runGps() else vm.locationDenied()
    }
    val startGps = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) vm.runGps()
        else locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    ModuleScaffold(CheckModule.NETWORK.title, CheckModule.NETWORK.subtitle, onBack) {
        item {
            SectionLabel("Wi-Fi")
            TestCard(
                title = "Signal & link",
                description = "Samples signal strength for 10 seconds. Offline by design: no speed test, and the network name is never read.",
                running = s.wifiRunning,
                onRun = vm::runWifi,
                progress = s.wifiProgress,
                testTag = "run_wifi",
            ) {
                Spacer(Modifier.height(PdSpace.sm))
                if (!s.wifi.connected) {
                    Text("Not connected to Wi-Fi.", style = MaterialTheme.typography.bodyMedium, color = PdColors.TextSecondary)
                } else {
                    KeyValueRow("Signal", s.wifi.rssiDbm?.let { "$it dBm" } ?: "—")
                    KeyValueRow("Link speed", s.wifi.linkMbps?.let { "$it Mbps" } ?: "—")
                    KeyValueRow("Band", WifiReader.band(s.wifi.freqMhz))
                    KeyValueRow("Standard", s.wifi.standard ?: "—")
                }
            }
        }
        item { ResultCard(CheckType.WIFI, s.wifiResults) { onHistory(CheckType.WIFI) } }
        item {
            SectionLabel("GPS")
            TestCard(
                title = "Time to first fix",
                description = "Starts the GPS chip and times the first position fix, then watches accuracy for 15 s. Best near a window or outdoors. Your location is never stored.",
                running = s.gpsRunning,
                onRun = startGps,
                enabled = s.hasGps,
                status = s.gpsMessage,
                testTag = "run_gps",
            ) {
                Spacer(Modifier.height(PdSpace.sm))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cold start", style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary)
                        Text("Clears GPS assistance data first (slower, more thorough)", style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
                    }
                    Switch(
                        checked = s.coldStart, onCheckedChange = vm::setColdStart, enabled = !s.gpsRunning,
                        colors = SwitchDefaults.colors(checkedTrackColor = PdColors.Accent, checkedThumbColor = PdColors.OnAccent),
                    )
                }
                if (!s.gpsEnabled) {
                    InfoNote("Location is off.")
                    SecondaryButton("Open location settings", { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }, Modifier.fillMaxWidth())
                }
                s.gps?.let { g ->
                    Spacer(Modifier.height(PdSpace.sm))
                    KeyValueRow("Elapsed", "${g.elapsedMs / 1000} s")
                    KeyValueRow("Satellites used / visible", "${g.satellitesUsed} / ${g.satellitesVisible}")
                    KeyValueRow("Avg signal (C/N0)", g.avgCn0?.let { "${Fmt.num(it, 1)} dB-Hz" } ?: "—")
                    KeyValueRow("First fix", g.ttffMs?.let { "${Fmt.num(it / 1000.0, 1)} s" } ?: "searching…", valueColor = if (g.hasFix) PdColors.Good else PdColors.TextPrimary)
                    KeyValueRow("Accuracy", g.accuracyM?.let { "± ${Fmt.num(it.toDouble(), 1)} m" } ?: "—")
                }
                if (s.gpsRunning) {
                    Spacer(Modifier.height(PdSpace.sm))
                    SecondaryButton("Cancel", vm::cancelGps, Modifier.fillMaxWidth().testTag("cancel_gps"))
                }
            }
        }
        item { ResultCard(CheckType.GPS, s.gpsResults) { onHistory(CheckType.GPS) } }
    }
}
