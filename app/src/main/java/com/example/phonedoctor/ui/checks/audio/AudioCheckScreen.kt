package com.example.phonedoctor.ui.checks.audio

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.diagnostics.audio.HapticTester
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.ModuleScaffold
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.checks.TestCard
import com.example.phonedoctor.ui.checks.YesNoRow
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.PrimaryButton
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace

@Composable
fun AudioCheckScreen(onBack: () -> Unit, onHistory: (CheckType) -> Unit, vm: AudioCheckViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshVolume() }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.runMic() else vm.micPermissionDenied()
    }
    val startMic = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.runMic()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    ModuleScaffold(CheckModule.AUDIO.title, CheckModule.AUDIO.subtitle, onBack) {
        item {
            SectionLabel("Speakers")
            PdCard {
                Text("Play each sound, then answer. Use the phone's speakers (no headphones).", style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
                KeyValueRow("Media volume", "${s.volumePct}%", valueColor = if (s.volumePct < 30) PdColors.Warn else PdColors.TextPrimary)
                if (s.volumePct < 30) InfoNote("Turn the media volume up for a fair test.")
                Spacer(Modifier.height(PdSpace.sm))
                ToneRow("Left channel · 1 kHz", Tone.LEFT, s, vm)
                HorizontalDivider(color = PdColors.OutlineSoft)
                ToneRow("Right channel · 1 kHz", Tone.RIGHT, s, vm)
                HorizontalDivider(color = PdColors.OutlineSoft)
                ToneRow("Sweep 100 Hz → 15 kHz", Tone.SWEEP, s, vm, question = "Did it sound clean (no rattle or dropouts)?")
                Spacer(Modifier.height(PdSpace.sm))
                PrimaryButton("Save speaker result", vm::saveSpeakers, Modifier.fillMaxWidth().testTag("save_speakers"), enabled = s.answers.size == 3)
            }
        }
        item { ResultCard(CheckType.SPEAKERS, s.speakers) { onHistory(CheckType.SPEAKERS) } }

        item {
            SectionLabel("Microphone")
            TestCard(
                title = "Noise floor & voice pickup",
                description = "5 s of silence measures the noise floor, then 4 s of speech checks the mic hears you. Nothing is saved except the levels.",
                running = s.micRunning,
                onRun = startMic,
                status = s.micMessage,
                testTag = "run_mic",
            ) {
                if (s.micRunning) {
                    Spacer(Modifier.height(PdSpace.md))
                    Text(s.micPhase ?: "", style = MaterialTheme.typography.titleSmall, color = PdColors.Accent)
                    Spacer(Modifier.height(6.dp))
                    val level = s.micLevel ?: -90.0
                    LinearProgressIndicator(
                        progress = { ((level + 90) / 90).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = PdColors.Accent, trackColor = PdColors.SurfaceHigh,
                    )
                    Text("${Fmt.num(level, 0)} dBFS", style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
                }
            }
        }
        item { ResultCard(CheckType.MICROPHONE, s.mic) { onHistory(CheckType.MICROPHONE) } }

        item {
            SectionLabel("Haptics")
            PdCard {
                s.hapticCaps.forEach { (k, v) -> KeyValueRow(k, v) }
                if (!s.hasVibrator) {
                    Text("This device reports no vibration motor.", color = PdColors.TextSecondary)
                } else {
                    HapticTester.Pattern.entries.forEach { p ->
                        HorizontalDivider(color = PdColors.OutlineSoft)
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(p.label, style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary)
                            SecondaryButton("Play", { vm.playHaptic(p) }, icon = Icons.Rounded.PlayArrow, modifier = Modifier.testTag("haptic_${p.name.lowercase()}"))
                        }
                        YesNoRow("Felt it?", s.hapticAnswers[p], { vm.answerHaptic(p, it) }, "felt_${p.name.lowercase()}")
                    }
                }
                Spacer(Modifier.height(PdSpace.sm))
                PrimaryButton(
                    "Save haptics result", vm::saveHaptics, Modifier.fillMaxWidth().testTag("save_haptics"),
                    enabled = !s.hasVibrator || s.hapticAnswers.size == HapticTester.Pattern.entries.size,
                )
            }
        }
        item { ResultCard(CheckType.HAPTICS, s.haptics) { onHistory(CheckType.HAPTICS) } }
    }
}

@Composable
private fun ToneRow(label: String, tone: Tone, s: AudioUiState, vm: AudioCheckViewModel, question: String = "Did you hear it?") {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = PdColors.TextPrimary)
        SecondaryButton(
            if (s.playing == tone) "Playing…" else "Play", { vm.play(tone) },
            enabled = s.playing == null, icon = Icons.Rounded.PlayArrow,
            modifier = Modifier.testTag("play_${tone.name.lowercase()}"),
        )
    }
    YesNoRow(question, s.answers[tone], { vm.answer(tone, it) }, "heard_${tone.name.lowercase()}")
}
