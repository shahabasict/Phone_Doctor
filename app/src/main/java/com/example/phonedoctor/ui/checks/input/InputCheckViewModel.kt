package com.example.phonedoctor.ui.checks.input

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.data.repository.EventRepository
import com.example.phonedoctor.diagnostics.battery.BatterySampler
import com.example.phonedoctor.diagnostics.battery.SessionEngine
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.domain.model.BatteryEventType
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.ui.checks.LastTwo
import com.example.phonedoctor.ui.checks.lastTwo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

enum class PortPhase { IDLE, WAIT_PLUG, HANDSHAKE, WIGGLE, DONE }

data class InputUiState(
    // Buttons
    val buttonsActive: Boolean = false,
    val volUp: Int = 0,
    val volDown: Int = 0,
    val screenOffSeen: Boolean = false,
    val powerOk: Boolean = false,
    // Biometrics
    val bioStrong: String = "",
    val bioWeak: String = "",
    val bioFeatures: String = "",
    val bioReady: Boolean = false,
    val bioHardware: Boolean = false,
    val bioPrompt: String? = null,
    val bioPromptOk: Boolean? = null,
    // Ports
    val portPhase: PortPhase = PortPhase.IDLE,
    val portMessage: String? = null,
    val wiggleLeft: Int = 0,
    val wiggleDrops: Int = 0,
    val handshakeSec: Double? = null,
    val flaps30d: Int = 0,
    val connects30d: Int = 0,
    // Results
    val buttons: LastTwo = LastTwo(),
    val biometrics: LastTwo = LastTwo(),
    val ports: LastTwo = LastTwo(),
)

@HiltViewModel
class InputCheckViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val checks: CheckRepository,
    private val events: EventRepository,
    private val sampler: BatterySampler,
    private val clock: Clock,
) : ViewModel() {
    private val _state = MutableStateFlow(InputUiState())
    val state: StateFlow<InputUiState> = _state.asStateFlow()
    private var portJob: Job? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> if (_state.value.buttonsActive) _state.update { it.copy(screenOffSeen = true) }
                Intent.ACTION_SCREEN_ON -> if (_state.value.buttonsActive && _state.value.screenOffSeen) _state.update { it.copy(powerOk = true) }
                Intent.ACTION_POWER_CONNECTED -> onPlugged()
                Intent.ACTION_POWER_DISCONNECTED -> if (_state.value.portPhase == PortPhase.WIGGLE) _state.update { it.copy(wiggleDrops = it.wiggleDrops + 1) }
            }
        }
    }

    init {
        refreshBiometrics()
        viewModelScope.launch { checks.lastTwo(CheckType.BUTTONS).collect { r -> _state.update { it.copy(buttons = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.BIOMETRICS).collect { r -> _state.update { it.copy(biometrics = r) } } }
        viewModelScope.launch { checks.lastTwo(CheckType.PORTS).collect { r -> _state.update { it.copy(ports = r) } } }
        viewModelScope.launch { refreshPortHistory() }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    override fun onCleared() {
        if (receiverRegistered) runCatching { context.unregisterReceiver(receiver) }
        super.onCleared()
    }

    // ---- Buttons ----
    fun startButtons() = _state.update { it.copy(buttonsActive = true, volUp = 0, volDown = 0, screenOffSeen = false, powerOk = false) }

    /** Returns true if the key was consumed (only while the test runs). */
    fun onVolumeKey(up: Boolean): Boolean {
        if (!_state.value.buttonsActive) return false
        _state.update { if (up) it.copy(volUp = it.volUp + 1) else it.copy(volDown = it.volDown + 1) }
        return true
    }

    fun saveButtons() = viewModelScope.launch {
        val s = _state.value
        val ok = listOf(s.volUp >= 2, s.volDown >= 2, s.powerOk)
        val passed = ok.count { it }
        val status = when (passed) { 3 -> CheckStatus.PASS; 0 -> CheckStatus.FAIL; else -> CheckStatus.WARN }
        checks.save(
            CheckType.BUTTONS, status, "$passed of 3 buttons registered",
            CheckMetrics(
                values = mapOf("score" to passed * 100.0 / 3, "vol_up" to s.volUp.toDouble(), "vol_down" to s.volDown.toDouble()),
                labels = mapOf("Power / side key" to if (s.powerOk) "Works" else "Not detected"),
            ),
        )
        _state.update { it.copy(buttonsActive = false) }
    }

    // ---- Biometrics ----
    fun refreshBiometrics() {
        val bm = BiometricManager.from(context)
        val pm = context.packageManager
        val features = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) add("Fingerprint")
            if (Build.VERSION.SDK_INT >= 29 && pm.hasSystemFeature(PackageManager.FEATURE_FACE)) add("Face")
            if (Build.VERSION.SDK_INT >= 29 && pm.hasSystemFeature(PackageManager.FEATURE_IRIS)) add("Iris")
        }
        val strong = bm.canAuthenticate(Authenticators.BIOMETRIC_STRONG)
        val weak = bm.canAuthenticate(Authenticators.BIOMETRIC_WEAK)
        _state.update {
            it.copy(
                bioStrong = bioLabel(strong), bioWeak = bioLabel(weak),
                bioFeatures = features.joinToString().ifEmpty { "None reported" },
                bioReady = weak == BiometricManager.BIOMETRIC_SUCCESS || strong == BiometricManager.BIOMETRIC_SUCCESS,
                bioHardware = features.isNotEmpty() || (weak != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE),
            )
        }
    }

    fun onBioResult(ok: Boolean, message: String) = _state.update { it.copy(bioPromptOk = ok, bioPrompt = message) }

    fun saveBiometrics() = viewModelScope.launch {
        val s = _state.value
        val status = when {
            !s.bioHardware -> CheckStatus.SKIPPED
            s.bioPromptOk == true -> CheckStatus.PASS
            s.bioPromptOk == false -> CheckStatus.FAIL
            s.bioReady -> CheckStatus.INFO
            else -> CheckStatus.WARN
        }
        val summary = when (status) {
            CheckStatus.SKIPPED -> "No biometric hardware"
            CheckStatus.PASS -> "Sensor authenticated successfully"
            CheckStatus.FAIL -> "Sensor test failed"
            CheckStatus.INFO -> "Ready (sensor not tested)"
            else -> "Hardware present, nothing enrolled"
        }
        checks.save(
            CheckType.BIOMETRICS, status, summary,
            CheckMetrics(
                values = mapOf("score" to if (status == CheckStatus.PASS || status == CheckStatus.INFO) 100.0 else 0.0),
                labels = mapOf("Hardware" to s.bioFeatures, "Strong (class 3)" to s.bioStrong, "Weak (class 2)" to s.bioWeak) +
                    (s.bioPrompt?.let { mapOf("Sensor test" to it) } ?: emptyMap()),
            ),
        )
    }

    // ---- Ports ----
    private suspend fun refreshPortHistory() {
        val since = clock.now() - 30 * 86_400_000L
        val ev = events.byTypesSince(listOf(BatteryEventType.POWER_CONNECTED, BatteryEventType.POWER_DISCONNECTED), since)
        var flaps = 0
        for (i in 1 until ev.size) {
            if (ev[i - 1].type == BatteryEventType.POWER_DISCONNECTED && ev[i].type == BatteryEventType.POWER_CONNECTED &&
                ev[i].timestamp - ev[i - 1].timestamp <= SessionEngine.FLAP_MERGE_MS
            ) flaps++
        }
        _state.update { it.copy(flaps30d = flaps, connects30d = ev.count { e -> e.type == BatteryEventType.POWER_CONNECTED }) }
    }

    fun startPortTest() {
        if (portJob?.isActive == true) return
        val plugged = sampler.read(learn = false).isPlugged
        _state.update { it.copy(portMessage = null, wiggleDrops = 0, handshakeSec = null) }
        if (plugged) startWiggle() else _state.update { it.copy(portPhase = PortPhase.WAIT_PLUG) }
    }

    private fun onPlugged() {
        if (_state.value.portPhase != PortPhase.WAIT_PLUG) return
        portJob = viewModelScope.launch {
            _state.update { it.copy(portPhase = PortPhase.HANDSHAKE) }
            val t0 = System.currentTimeMillis()
            var sec: Double? = null
            while (System.currentTimeMillis() - t0 < 15_000) {
                if (sampler.read(learn = false).status == ChargeStatus.CHARGING) {
                    sec = (System.currentTimeMillis() - t0) / 1000.0
                    break
                }
                delay(250)
            }
            _state.update { it.copy(handshakeSec = sec) }
            startWiggleNow()
        }
    }

    private fun startWiggle() { portJob = viewModelScope.launch { startWiggleNow() } }

    private suspend fun startWiggleNow() {
        _state.update { it.copy(portPhase = PortPhase.WIGGLE, wiggleDrops = 0) }
        for (left in WIGGLE_SEC downTo 1) {
            _state.update { it.copy(wiggleLeft = left) }
            delay(1_000)
        }
        refreshPortHistory()
        val s = _state.value
        val status = when {
            s.wiggleDrops == 0 && s.flaps30d <= 2 -> CheckStatus.PASS
            s.wiggleDrops <= 1 -> CheckStatus.WARN
            else -> CheckStatus.FAIL
        }
        checks.save(
            CheckType.PORTS, status,
            if (s.wiggleDrops == 0) "Stable while wiggling" else "${s.wiggleDrops} drop${if (s.wiggleDrops == 1) "" else "s"} while wiggling",
            CheckMetrics(
                values = mapOf(
                    "wiggle_disconnects" to s.wiggleDrops.toDouble(),
                    "flaps_30d" to s.flaps30d.toDouble(),
                    "connects_30d" to s.connects30d.toDouble(),
                    "handshake_s" to s.handshakeSec,
                ),
                labels = mapOf("Plug type" to sampler.read(learn = false).plugType.label),
            ),
            WIGGLE_SEC * 1000L,
        )
        _state.update {
            it.copy(
                portPhase = PortPhase.DONE,
                portMessage = String.format(Locale.US, "Saved: %d drops%s", s.wiggleDrops, s.handshakeSec?.let { h -> ", charging started in %.1f s".format(Locale.US, h) } ?: ""),
            )
        }
    }

    fun cancelPortTest() {
        portJob?.cancel()
        _state.update { it.copy(portPhase = PortPhase.IDLE) }
    }

    private fun bioLabel(code: Int) = when (code) {
        BiometricManager.BIOMETRIC_SUCCESS -> "Ready"
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Nothing enrolled"
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No hardware"
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Unavailable"
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "Update required"
        else -> "Unknown ($code)"
    }

    companion object {
        const val WIGGLE_SEC = 15
    }
}
