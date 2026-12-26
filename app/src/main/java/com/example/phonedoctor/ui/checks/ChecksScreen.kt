package com.example.phonedoctor.ui.checks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.data.local.CheckResultEntity
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.domain.checks.CheckModule
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.ui.components.IconBubble
import com.example.phonedoctor.ui.components.InfoNote
import com.example.phonedoctor.ui.components.PdCard
import com.example.phonedoctor.ui.components.ScreenHeader
import com.example.phonedoctor.ui.components.StatusPill
import com.example.phonedoctor.ui.theme.PdColors
import com.example.phonedoctor.ui.theme.PdSpace
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ChecksViewModel @Inject constructor(checks: CheckRepository) : ViewModel() {
    val latest: StateFlow<Map<CheckType, CheckResultEntity>> =
        checks.observeLatestPerType().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
}

fun moduleIcon(m: CheckModule): ImageVector = when (m) {
    CheckModule.DRAIN -> Icons.Rounded.BatteryStd
    CheckModule.AUDIO -> Icons.Rounded.GraphicEq
    CheckModule.INPUT -> Icons.Rounded.Fingerprint
    CheckModule.SYSTEM -> Icons.Rounded.Memory
    CheckModule.NETWORK -> Icons.Rounded.GpsFixed
    CheckModule.SCREEN -> Icons.Rounded.Smartphone
}

@Composable
fun ChecksScreen(onOpenModule: (CheckModule) -> Unit, onOpenCharging: () -> Unit, vm: ChecksViewModel = hiltViewModel()) {
    val latest by vm.latest.collectAsStateWithLifecycle()
    ChecksContent(latest, onOpenModule, onOpenCharging)
}

@Composable
fun ChecksContent(latest: Map<CheckType, CheckResultEntity>, onOpenModule: (CheckModule) -> Unit, onOpenCharging: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Checks", subtitle = "Guided hardware tests, saved as history")
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = PdSpace.page, end = PdSpace.page, bottom = PdSpace.xxl),
            horizontalArrangement = Arrangement.spacedBy(PdSpace.md),
            verticalArrangement = Arrangement.spacedBy(PdSpace.md),
        ) {
            item {
                ModuleCard(
                    "Charger benchmark", "Automatic, from every charge", Icons.Rounded.Bolt, null, "Always on",
                    Modifier.testTag("module_charger"), onOpenCharging,
                )
            }
            items(CheckModule.entries) { m ->
                val results = CheckType.forModule(m).mapNotNull { latest[it] }
                val status = CheckStatus.worst(results.map { it.status })
                val last = results.maxOfOrNull { it.timestamp }
                ModuleCard(
                    m.title, m.subtitle, moduleIcon(m), status,
                    last?.let { Fmt.ago(it) } ?: "Not run yet",
                    Modifier.testTag("module_${m.name.lowercase()}"),
                ) { onOpenModule(m) }
            }
            item(span = { GridItemSpan(2) }) {
                InfoNote("Heavy tests (CPU load, storage speed, GPS, mic) only run when you tap Run, and stop early if the battery gets warm.")
            }
        }
    }
}

@Composable
private fun ModuleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    status: CheckStatus?,
    footer: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    PdCard(modifier = modifier.heightIn(min = 180.dp), onClick = onClick) {
        IconBubble(icon)
        Spacer(Modifier.height(PdSpace.md))
        Text(title, style = MaterialTheme.typography.titleSmall, color = PdColors.TextPrimary, minLines = 2, maxLines = 2)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary, minLines = 2, maxLines = 2)
        Spacer(Modifier.height(PdSpace.sm))
        if (status != null) StatusPill(status) else Text(footer, style = MaterialTheme.typography.labelMedium, color = PdColors.TextSecondary)
        if (status != null) {
            Spacer(Modifier.height(4.dp))
            Text(footer, style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
        }
    }
}
