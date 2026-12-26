package com.example.phonedoctor.ui.checks.system

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.domain.checks.CheckDefinitions
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.ModuleScaffold
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.checks.TestCard
import com.example.phonedoctor.ui.components.BarRow
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors

@Composable
fun SystemCheckScreen(onBack: () -> Unit, onHistory: (CheckType) -> Unit, vm: SystemCheckViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    ModuleScaffold(CheckModule.SYSTEM.title, CheckModule.SYSTEM.subtitle, onBack) {
        item {
            SectionLabel("Right now")
            PdCard {
                s.storage?.let { st ->
                    BarRow("Storage used", "${Fmt.num((st.totalBytes - st.freeBytes) / 1e9, 1)} / ${Fmt.num(st.totalBytes / 1e9, 0)} GB", (st.usedPct / 100).toFloat(),
                        if (st.usedPct > 90) PdColors.Warn else PdColors.Accent)
                }
                s.memory?.let { m ->
                    BarRow("RAM in use", "${Fmt.num((m.totalBytes - m.availBytes) / 1e9, 1)} / ${Fmt.num(m.totalBytes / 1e9, 1)} GB", (1 - m.availPct / 100).toFloat(), PdColors.Info)
                    if (m.lowMemory) KeyValueRow("Memory pressure", "Low memory", valueColor = PdColors.Warn)
                }
                KeyValueRow("Thermal status", CheckDefinitions.thermalStatusLabel(s.thermalStatus))
                KeyValueRow("Thermal headroom", s.headroom?.let { Fmt.num(it.toDouble(), 2) } ?: "—")
                KeyValueRow("CPU cores", "${s.cores}")
            }
        }
        item {
            SectionLabel("Storage speed")
            TestCard(
                title = "Storage benchmark",
                description = "Writes and reads a 256 MB file in the app cache (sequential and random 4K), then deletes it. About 10 seconds. Read speed may include caching.",
                running = s.benchRunning,
                onRun = vm::runStorage,
                progress = s.benchProgress,
                status = if (s.benchRunning) s.benchStage else s.benchMessage,
                testTag = "run_storage",
            )
        }
        item { ResultCard(CheckType.STORAGE, s.storageResults) { onHistory(CheckType.STORAGE) } }
        item {
            SectionLabel("Heat under load")
            TestCard(
                title = "Thermal load test",
                description = "45 s of full CPU load. Records battery temperature rise, Android's thermal status, and how much the CPU slows down (throttling). Stops early at 42 °C.",
                running = s.thermalRunning,
                onRun = vm::runThermal,
                progress = s.thermalProgress,
                status = if (s.thermalRunning) s.thermalLive else s.thermalMessage,
                testTag = "run_thermal",
            )
        }
        item { ResultCard(CheckType.THERMAL, s.thermalResults) { onHistory(CheckType.THERMAL) } }
    }
}
