package com.example.phonedoctor.ui.checks.drain

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.ModuleScaffold
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.checks.TestCard
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import kotlin.math.roundToInt

@Composable
fun DrainCheckScreen(onBack: () -> Unit, onHistory: (CheckType) -> Unit, vm: DrainCheckViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    ModuleScaffold(CheckModule.DRAIN.title, CheckModule.DRAIN.subtitle, onBack) {
        item {
            SectionLabel("Standby drain · automatic, last 7 days")
            PdCard {
                val d = s.drain
                KeyValueRow("Screen on", d?.screenOnPctPerHour?.let { Fmt.pctPerHour(it) } ?: "collecting…")
                KeyValueRow("Screen off", d?.screenOffPctPerHour?.let { Fmt.pctPerHour(it) } ?: "collecting…")
                KeyValueRow("Overnight", d?.overnightPctPerHour?.let { Fmt.pctPerHour(it) } ?: "collecting…")
                KeyValueRow("Current on / off", "${Fmt.num(d?.screenOnMa, 0)} / ${Fmt.num(d?.screenOffMa, 0)} mA")
                KeyValueRow("Time observed (on / off)", "${Fmt.num(d?.screenOnHours, 1)} / ${Fmt.num(d?.screenOffHours, 1)} h")
                InfoNote("Built from screen and plug events only, so measuring it costs no battery. Needs 30+ minutes in each state.")
            }
        }
        item {
            SectionLabel("Charge-time prediction")
            PdCard {
                if (s.predictionCount == 0) {
                    Text("After a charge to full, this compares Android's \"time to full\" estimate with reality.", style = MaterialTheme.typography.bodyMedium, color = PdColors.TextSecondary)
                } else {
                    KeyValueRow("Average error", "± ${s.predictionErrorMin?.roundToInt()} min")
                    KeyValueRow("Charges compared", "${s.predictionCount}")
                }
            }
        }
        item {
            SectionLabel("Load test")
            TestCard(
                title = "Voltage sag & internal resistance",
                description = "Unplug and keep the screen on. 15 s idle, 30 s full CPU load, 8 s recovery. A worn battery sags more under load. Stops early above 42 °C.",
                running = s.running,
                onRun = vm::runLoadTest,
                progress = s.progress,
                status = if (s.running) "${s.phase ?: ""} · ${Fmt.num(s.liveMa, 0)} mA · ${Fmt.volts(s.liveMv)}" else s.message,
                testTag = "run_drain_load",
            )
        }
        item { ResultCard(CheckType.DRAIN_LOAD, s.results) { onHistory(CheckType.DRAIN_LOAD) } }
    }
}
