package com.example.phonedoctor.ui.checks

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.data.local.CheckResultEntity
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.domain.checks.Better
import com.example.phonedoctor.domain.checks.CheckDefinitions
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.PrimaryButton
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.SecondaryButton
import com.example.phonedoctor.ui.components.StatusPill
import com.example.phonedoctor.ui.theme.NumericStyle
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.abs

/** Latest and previous result of one check type, for "vs last run" diffs. */
data class LastTwo(val latest: CheckResultEntity? = null, val previous: CheckResultEntity? = null)

fun CheckRepository.lastTwo(type: CheckType): Flow<LastTwo> =
    observeByType(type).map { LastTwo(it.getOrNull(0), it.getOrNull(1)) }

/** Common frame for the check module screens. */
@Composable
fun ModuleScaffold(title: String, subtitle: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, subtitle = subtitle, onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl, top = PdSpace.xs),
            verticalArrangement = Arrangement.spacedBy(PdSpace.md),
            content = content,
        )
    }
}

/** A test section: title, explanation, run button, live progress. */
@Composable
fun TestCard(
    title: String,
    description: String,
    running: Boolean,
    onRun: () -> Unit,
    modifier: Modifier = Modifier,
    runLabel: String = "Run test",
    enabled: Boolean = true,
    progress: Float? = null,
    status: String? = null,
    testTag: String = "run_" + title.lowercase().replace(' ', '_'),
    extra: @Composable () -> Unit = {},
) {
    PdCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = PdColors.TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(description, style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
        extra()
        if (running) {
            Spacer(Modifier.height(PdSpace.md))
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = PdColors.Accent, trackColor = PdColors.SurfaceHigh,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = PdColors.Accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Running…", style = MaterialTheme.typography.bodySmall, color = PdColors.TextSecondary)
                }
            }
        }
        if (status != null) {
            Spacer(Modifier.height(PdSpace.sm))
            Text(status, style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = PdColors.TextPrimary)
        }
        if (!running) {
            Spacer(Modifier.height(PdSpace.md))
            PrimaryButton(runLabel, onRun, Modifier.fillMaxWidth().testTag(testTag), enabled = enabled)
        }
    }
}

/** User confirmation row for tests only a human can judge (sound, vibration, pixels). */
@Composable
fun YesNoRow(question: String, answer: Boolean?, onAnswer: (Boolean) -> Unit, tag: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(question, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(PdSpace.sm)) {
            val yesSel = answer == true
            val noSel = answer == false
            if (yesSel) PrimaryButton("Yes", { onAnswer(true) }, Modifier.weight(1f).testTag("${tag}_yes"))
            else SecondaryButton("Yes", { onAnswer(true) }, Modifier.weight(1f).testTag("${tag}_yes"))
            if (noSel) PrimaryButton("No", { onAnswer(false) }, Modifier.weight(1f).testTag("${tag}_no"))
            else SecondaryButton("No", { onAnswer(false) }, Modifier.weight(1f).testTag("${tag}_no"))
        }
    }
}

/** Latest saved result with metric deltas against the previous run. */
@Composable
fun ResultCard(type: CheckType, results: LastTwo, onHistory: (() -> Unit)? = null) {
    val latest = results.latest ?: return
    val prev = results.previous
    val metrics = CheckRepository.decode(latest)
    val prevMetrics = prev?.let { CheckRepository.decode(it) }
    PdCard(modifier = Modifier.testTag("result_${type.name.lowercase()}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${type.title} · last result", style = MaterialTheme.typography.labelMedium, color = PdColors.TextSecondary)
                Text(latest.summary, style = MaterialTheme.typography.titleSmall, color = PdColors.TextPrimary)
                Text(Fmt.dayTime(latest.timestamp), style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
            }
            StatusPill(latest.status)
        }
        val defs = CheckDefinitions.metrics(type)
        if (defs.any { metrics.values.containsKey(it.key) }) Spacer(Modifier.height(PdSpace.sm))
        defs.filter { metrics.values.containsKey(it.key) }.forEach { def ->
            val v = metrics.values[def.key]
            val p = prevMetrics?.values?.get(def.key)
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(def.label, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextSecondary, modifier = Modifier.weight(1f))
                if (v != null && p != null && abs(v - p) > 1e-9) {
                    val improved = when (def.better) {
                        Better.HIGHER -> v > p
                        Better.LOWER -> v < p
                        Better.NEUTRAL -> null
                    }
                    val c: Color = when (improved) {
                        true -> PdColors.Good
                        false -> PdColors.Bad
                        null -> PdColors.TextTertiary
                    }
                    Text(Fmt.signedDelta(v - p, def.decimals), style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = c)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (v == null) "—" else "${Fmt.num(v, def.decimals)} ${def.unit}".trim(),
                    style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
                    color = PdColors.TextPrimary,
                )
            }
        }
        metrics.labels.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Text(k, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextSecondary, modifier = Modifier.weight(1f))
                Text(v, style = MaterialTheme.typography.bodyMedium, color = PdColors.TextPrimary)
            }
        }
        if (onHistory != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = onHistory, modifier = Modifier.testTag("history_${type.name.lowercase()}")) {
                    Icon(Icons.Rounded.Timeline, contentDescription = "History", tint = PdColors.Accent)
                }
            }
        }
    }
}
