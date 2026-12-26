package com.example.phonedoctor.ui.checks.screen

import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.checks.ModuleScaffold
import com.example.phonedoctor.ui.checks.ResultCard
import com.example.phonedoctor.ui.checks.TestCard
import com.example.phonedoctor.ui.checks.YesNoRow
import com.example.phonedoctor.ui.components.KeyValueRow
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.PrimaryButton
import com.example.phonedoctor.ui.components.SectionLabel
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import kotlin.math.max

private val testColors = listOf(
    Color.Black to "Black",
    Color.White to "White",
    Color(0xFFFF0000) to "Red",
    Color(0xFF00FF00) to "Green",
    Color(0xFF0000FF) to "Blue",
    Color(0xFF808080) to "Gray",
)

@Composable
fun ScreenCheckScreen(onBack: () -> Unit, onHistory: (CheckType) -> Unit, vm: ScreenCheckViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showColors by remember { mutableStateOf(false) }
    var showTouch by remember { mutableStateOf(false) }

    ModuleScaffold(CheckModule.SCREEN.title, CheckModule.SCREEN.subtitle, onBack) {
        item {
            SectionLabel("Display")
            TestCard(
                title = "Dead pixels & uniformity",
                description = "Shows full-screen black, white, red, green, blue and gray. Tap to go to the next colour. Look for dots that stay one colour, and banding or ghost images on gray.",
                running = false,
                onRun = { showColors = true },
                runLabel = if (s.colorsShown) "Show colours again" else "Show colours",
                testTag = "run_display",
            ) {
                if (s.colorsShown) {
                    Spacer(Modifier.height(PdSpace.sm))
                    YesNoRow("Was the screen free of dead or stuck pixels?", s.noDeadPixels, vm::answerDeadPixels, "no_dead_pixels")
                    YesNoRow("Did gray look even (no banding or burn-in)?", s.uniform, vm::answerUniform, "uniform")
                    Spacer(Modifier.height(PdSpace.sm))
                    PrimaryButton("Save display result", vm::saveDisplay, Modifier.fillMaxWidth().testTag("save_display"), enabled = s.noDeadPixels != null && s.uniform != null)
                }
            }
        }
        item { ResultCard(CheckType.DISPLAY, s.display) { onHistory(CheckType.DISPLAY) } }
        item {
            SectionLabel("Touch")
            TestCard(
                title = "Touch grid",
                description = "Swipe over every square of a full-screen grid. Squares that won't light up are dead zones. Try several fingers at once to test multi-touch. Press back to finish early.",
                running = false,
                onRun = { showTouch = true },
                runLabel = "Start touch test",
                testTag = "run_touch",
            )
        }
        item { ResultCard(CheckType.TOUCH, s.touch) { onHistory(CheckType.TOUCH) } }
        item {
            SectionLabel("Sensors")
            TestCard(
                title = "Motion & environment sensors",
                description = "Measures resting noise of the accelerometer, gyroscope and compass with the phone flat, then checks the proximity and light sensors react when covered.",
                running = s.sensorsRunning,
                onRun = vm::runSensors,
                status = s.sensorPhase ?: s.sensorMessage,
                testTag = "run_sensors",
            ) {
                Spacer(Modifier.height(PdSpace.sm))
                s.available.forEach { (name, present) ->
                    KeyValueRow(name, if (present) "Present" else "Not found", valueColor = if (present) PdColors.TextPrimary else PdColors.TextTertiary)
                }
            }
        }
        item { ResultCard(CheckType.SENSORS, s.sensors) { onHistory(CheckType.SENSORS) } }
    }

    if (showColors) {
        ColorCycleDialog(onDone = { showColors = false; vm.colorsFinished() })
    }
    if (showTouch) {
        TouchGridDialog(onDone = { r -> showTouch = false; if (r != null) vm.saveTouch(r) })
    }
}

/** Full-screen, immersive dialog window (system bars hidden, screen kept on). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ImmersiveDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        LaunchedEffect(Unit) {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(w, view).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        }
        Box(Modifier.semantics { testTagsAsResourceId = true }) { content() }
    }
}

@Composable
private fun ColorCycleDialog(onDone: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    ImmersiveDialog(onDismiss = onDone) {
        val (color, name) = testColors[index]
        Box(
            Modifier
                .fillMaxSize()
                .background(color)
                .testTag("color_screen")
                .pointerInput(Unit) { detectTapGestures { if (index < testColors.lastIndex) index++ else onDone() } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (index == 0) {
                Text(
                    "$name · tap for next colour",
                    color = Color(0xFF444444),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(32.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TouchGridDialog(onDone: (TouchResult?) -> Unit) {
    val cols = 8
    val rows = 14
    val total = cols * rows
    val touched = remember { mutableStateOf(setOf<Int>()) }
    var maxPointers by remember { mutableIntStateOf(0) }
    var startedAt by remember { mutableLongStateOf(0L) }

    fun finish() {
        if (startedAt == 0L) { onDone(null); return }
        val secs = (System.currentTimeMillis() - startedAt) / 1000.0
        onDone(TouchResult(touched.value.size * 100.0 / total, maxPointers, secs))
    }

    ImmersiveDialog(onDismiss = { finish() }) {
        Box(Modifier.fillMaxSize().background(PdColors.Background)) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .testTag("touch_grid")
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isNotEmpty() && startedAt == 0L) startedAt = System.currentTimeMillis()
                                maxPointers = max(maxPointers, pressed.size)
                                val cellW = size.width / cols.toFloat()
                                val cellH = size.height / rows.toFloat()
                                var next = touched.value
                                pressed.forEach { ch ->
                                    (ch.historical.map { it.position } + ch.position).forEach { p ->
                                        val c = (p.x / cellW).toInt().coerceIn(0, cols - 1)
                                        val r = (p.y / cellH).toInt().coerceIn(0, rows - 1)
                                        next = next + (r * cols + c)
                                    }
                                    ch.consume()
                                }
                                if (next.size != touched.value.size) touched.value = next
                                if (next.size == total) {
                                    finish()
                                    return@awaitPointerEventScope
                                }
                            }
                        }
                    },
            ) {
                val cw = size.width / cols
                val ch = size.height / rows
                for (r in 0 until rows) for (c in 0 until cols) {
                    val on = (r * cols + c) in touched.value
                    val tl = Offset(c * cw, r * ch)
                    if (on) drawRect(PdColors.Accent.copy(alpha = 0.55f), topLeft = tl, size = Size(cw, ch))
                    drawRect(PdColors.Outline, topLeft = tl, size = Size(cw, ch), style = Stroke(1f))
                }
            }
            Text(
                "${total - touched.value.size} squares left · max ${maxPointers} finger${if (maxPointers == 1) "" else "s"} · back to finish",
                color = PdColors.TextSecondary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.Center).background(PdColors.Background.copy(alpha = 0.7f)).padding(8.dp),
            )
        }
    }
}
