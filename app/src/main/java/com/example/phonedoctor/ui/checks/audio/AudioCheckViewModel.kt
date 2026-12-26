package com.example.phonedoctor.ui.checks.audio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.diagnostics.audio.HapticTester
import com.example.phonedoctor.diagnostics.audio.MicMeter
import com.example.phonedoctor.diagnostics.audio.TonePlayer
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.lastTwo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

enum class Tone { LEFT, RIGHT, SWEEP }

data class AudioUiState(
    val volumePct: Int = 0,
    val playing: Tone? = null,
    val answers: Map<Tone, Boolean> = emptyMap(),
    val micRunning: Boolean = false,
    val micPhase: String? = null,
    val micLevel: Double? = null,
    val micMessage: String? = null,
    val hasVibrator: Boolean = true,
    val hapticCaps: Map<String, String> = emptyMap(),
    val hapticAnswers: Map<HapticTester.Pattern, Boolean> = emptyMap(),
    val speakers: LastTwo = LastTwo(),
    val mic: LastTwo = LastTwo(),
    val haptics: LastTwo = LastTwo(),
)

@HiltViewModel
class AudioCheckViewModel @Inject constructor(
    private val tones: TonePlayer,
    private val micMeter: MicMeter,
    private val haptic: HapticTester,
    private val checks: CheckRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(
        AudioUiState(volumePct = tones.mediaVolumePct(), hasVibrator = haptic.hasVibrator, hapticCaps = haptic.capabilities()),
    )
    val state: StateFlow<AudioUiState> = _state.asStateFlow()
    private var playJob: Job? = null

    init {
        viewModelScope.launch { checks.lastTwo(CheckType.SPEAKERS).collect { r -> _state.update { it.copy(speakers = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.MICROPHONE).collect { r -> _state.update { it.copy(mic = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.HAPTICS).collect { r -> _state.update { it.copy(haptics = r) } } }
    }

    fun refreshVolume() = _state.update { it.copy(volumePct = tones.mediaVolumePct()) }

    fun play(t: Tone) {
        if (playJob?.isActive == true) return
        playJob = viewModelScope.launch {
            _state.update { it.copy(playing = t, volumePct = tones.mediaVolumePct()) }
            try {
                when (t) {
                    Tone.LEFT -> tones.tone(1000.0, 1500, TonePlayer.Channel.LEFT)
                    Tone.RIGHT -> tones.tone(1000.0, 1500, TonePlayer.Channel.RIGHT)
                    Tone.SWEEP -> tones.sweep(100.0, 15_000.0, 8_000)
                }
            } finally {
                _state.update { it.copy(playing = null) }
            }
        }
    }

    fun answer(t: Tone, yes: Boolean) = _state.update { it.copy(answers = it.answers + (t to yes)) }

    fun saveSpeakers() = viewModelScope.launch {
        val a = _state.value.answers
        val passed = a.values.count { it }
        val status = when {
            a[Tone.LEFT] == false || a[Tone.RIGHT] == false -> CheckStatus.FAIL
            a[Tone.SWEEP] == false -> CheckStatus.WARN
            else -> CheckStatus.PASS
        }
        fun yn(t: Tone) = when (a[t]) { true -> "Yes"; false -> "No"; null -> "—" }
        checks.save(
            CheckType.SPEAKERS, status,
            when (status) {
                CheckStatus.PASS -> "Both channels and sweep sound clean"
                CheckStatus.WARN -> "Channels OK, sweep distorted"
                else -> "A speaker channel is silent"
            },
            CheckMetrics(
                values = mapOf("score" to passed * 100.0 / 3, "volume_pct" to _state.value.volumePct.toDouble()),
                labels = mapOf("Left channel heard" to yn(Tone.LEFT), "Right channel heard" to yn(Tone.RIGHT), "Sweep clean" to yn(Tone.SWEEP)),
            ),
        )
        _state.update { it.copy(answers = emptyMap()) }
    }

    /** 5 s of quiet (noise floor) then 4 s of speech (does the mic pick up a voice?). */
    fun runMic() {
        if (_state.value.micRunning) return
        viewModelScope.launch {
            _state.update { it.copy(micRunning = true, micMessage = null, micPhase = "Stay quiet…") }
            try {
                val quiet = micMeter.measure(5_000) { db -> _state.update { it.copy(micLevel = db) } }
                _state.update { it.copy(micPhase = "Now say \"testing, one, two, three\"") }
                val speech = micMeter.measure(4_000) { db -> _state.update { it.copy(micLevel = db) } }
                val status = when {
                    speech.peakDbfs < -45 -> CheckStatus.FAIL
                    quiet.floorDbfs > -45 -> CheckStatus.WARN
                    else -> CheckStatus.PASS
                }
                checks.save(
                    CheckType.MICROPHONE, status,
                    String.format(Locale.US, "Floor %.0f dBFS · voice peak %.0f dBFS", quiet.floorDbfs, speech.peakDbfs),
                    CheckMetrics(
                        values = mapOf("floor_dbfs" to quiet.floorDbfs, "avg_dbfs" to quiet.avgDbfs, "speech_peak_dbfs" to speech.peakDbfs),
                        labels = mapOf("Audio source" to quiet.source) +
                            (if (status == CheckStatus.WARN) mapOf("Note" to "Room may be noisy; retry somewhere quiet") else emptyMap()),
                    ),
                    9_000,
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(micMessage = "Microphone error: ${e.message}") }
            } finally {
                _state.update { it.copy(micRunning = false, micPhase = null, micLevel = null) }
            }
        }
    }

    fun micPermissionDenied() = _state.update { it.copy(micMessage = "Microphone permission is needed for this test.") }

    fun playHaptic(p: HapticTester.Pattern) = haptic.play(p)
    fun answerHaptic(p: HapticTester.Pattern, felt: Boolean) = _state.update { it.copy(hapticAnswers = it.hapticAnswers + (p to felt)) }

    fun saveHaptics() = viewModelScope.launch {
        val s = _state.value
        val felt = s.hapticAnswers.values.count { it }
        val total = HapticTester.Pattern.entries.size
        val status = when {
            !s.hasVibrator -> CheckStatus.SKIPPED
            felt == total -> CheckStatus.PASS
            felt == 0 -> CheckStatus.FAIL
            else -> CheckStatus.WARN
        }
        checks.save(
            CheckType.HAPTICS, status,
            if (!s.hasVibrator) "No vibration motor" else "$felt of $total patterns felt",
            CheckMetrics(
                values = mapOf("score" to felt * 100.0 / total),
                labels = s.hapticCaps + HapticTester.Pattern.entries.associate { p ->
                    p.label to when (s.hapticAnswers[p]) { true -> "Felt"; false -> "Not felt"; null -> "—" }
                },
            ),
        )
        _state.update { it.copy(hapticAnswers = emptyMap()) }
    }
}
