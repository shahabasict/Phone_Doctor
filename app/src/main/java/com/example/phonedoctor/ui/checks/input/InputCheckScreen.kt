package com.example.phonedoctor.ui.checks.input

import android.content.Context
import android.content.ContextWrapper
import android.view.KeyEvent
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.ModuleScaffold
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.checks.TestCard
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.PrimaryButton
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace

@Composable
fun InputCheckScreen(onBack: () -> Unit, onHistory: (CheckType) -> Unit, vm: InputCheckViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(s.buttonsActive) { if (s.buttonsActive) runCatching { focus.requestFocus() } }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.nativeKeyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP -> vm.onVolumeKey(true)
                    KeyEvent.KEYCODE_VOLUME_DOWN -> vm.onVolumeKey(false)
                    else -> false
                }
            },
    ) {
        ModuleScaffold(CheckModule.INPUT.title, CheckModule.INPUT.subtitle, onBack) {
            item {
                SectionLabel("Buttons")
                TestCard(
                    title = "Physical keys",
                    description = "Press Volume up twice, Volume down twice, then press the power/side key to turn the screen off and on again. Home and Recents can't be read by apps.",
                    running = false,
                    onRun = vm::startButtons,
                    runLabel = if (s.buttonsActive) "Restart" else "Start",
                    testTag = "run_buttons",
                ) {
                    if (s.buttonsActive) {
                        Spacer(Modifier.height(PdSpace.md))
                        KeyValueRow("Volume up", "${s.volUp} press${if (s.volUp == 1) "" else "es"}", valueColor = if (s.volUp >= 2) PdColors.Good else PdColors.TextPrimary)
                        KeyValueRow("Volume down", "${s.volDown} press${if (s.volDown == 1) "" else "es"}", valueColor = if (s.volDown >= 2) PdColors.Good else PdColors.TextPrimary)
                        KeyValueRow("Power / side key", if (s.powerOk) "Detected" else if (s.screenOffSeen) "Screen off seen…" else "Waiting", valueColor = if (s.powerOk) PdColors.Good else PdColors.TextPrimary)
                        Spacer(Modifier.height(PdSpace.sm))
                        PrimaryButton("Save button result", vm::saveButtons, Modifier.fillMaxWidth().testTag("save_buttons"))
                    }
                }
            }
            item { ResultCard(CheckType.BUTTONS, s.buttons) { onHistory(CheckType.BUTTONS) } }

            item {
                SectionLabel("Biometrics")
                PdCard {
                    KeyValueRow("Hardware", s.bioFeatures)
                    KeyValueRow("Strong (class 3)", s.bioStrong)
                    KeyValueRow("Weak (class 2)", s.bioWeak)
                    s.bioPrompt?.let { KeyValueRow("Sensor test", it, valueColor = if (s.bioPromptOk == true) PdColors.Good else PdColors.Bad) }
                    Spacer(Modifier.height(PdSpace.sm))
                    SecondaryButton(
                        "Test the sensor", { launchBiometric(context, vm) },
                        Modifier.fillMaxWidth().testTag("run_biometric"), enabled = s.bioReady,
                    )
                    if (!s.bioReady && s.bioHardware) InfoNote("Enrol a fingerprint or face in system settings to test the sensor.")
                    Spacer(Modifier.height(PdSpace.sm))
                    PrimaryButton("Save biometrics result", vm::saveBiometrics, Modifier.fillMaxWidth().testTag("save_biometrics"))
                }
            }
            item { ResultCard(CheckType.BIOMETRICS, s.biometrics) { onHistory(CheckType.BIOMETRICS) } }

            item {
                SectionLabel("Charging port")
                val running = s.portPhase == PortPhase.WAIT_PLUG || s.portPhase == PortPhase.HANDSHAKE || s.portPhase == PortPhase.WIGGLE
                TestCard(
                    title = "Port & cable stability",
                    description = "If unplugged, plug in when asked (measures how fast charging starts). Then gently wiggle the cable at the port for 15 s. Any drop suggests a loose cable or port.",
                    running = running,
                    onRun = vm::startPortTest,
                    status = when (s.portPhase) {
                        PortPhase.WAIT_PLUG -> "Plug in your charger now…"
                        PortPhase.HANDSHAKE -> "Waiting for charging to start…"
                        PortPhase.WIGGLE -> "Wiggle the cable: ${s.wiggleLeft} s left · drops: ${s.wiggleDrops}"
                        else -> s.portMessage
                    },
                    testTag = "run_ports",
                ) {
                    Spacer(Modifier.height(PdSpace.sm))
                    KeyValueRow("Plug-ins (30 days)", "${s.connects30d}")
                    KeyValueRow("Quick reconnects (30 days)", "${s.flaps30d}", valueColor = if (s.flaps30d > 2) PdColors.Warn else PdColors.TextPrimary)
                    if (running) {
                        Spacer(Modifier.height(PdSpace.sm))
                        SecondaryButton("Cancel", vm::cancelPortTest, Modifier.fillMaxWidth())
                    }
                }
            }
            item { ResultCard(CheckType.PORTS, s.ports) { onHistory(CheckType.PORTS) } }
        }
    }
}

private fun Context.findActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

private fun launchBiometric(context: Context, vm: InputCheckViewModel) {
    val activity = context.findActivity() ?: return
    val prompt = BiometricPrompt(
        activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = vm.onBioResult(true, "Recognised")
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val userCancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                if (!userCancelled) vm.onBioResult(false, errString.toString())
            }
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Test biometric sensor")
        .setSubtitle("Use your fingerprint or face")
        .setNegativeButtonText("Cancel")
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK)
        .build()
    prompt.authenticate(info)
}
