package com.example.phonedoctor.ui.charging

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.data.local.ChargingSessionEntity
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.ui.components.Badge
import com.example.phonedoctor.ui.components.IconBubble
import com.example.phonedoctor.ui.theme.NumericStyle
import com.example.phonedoctor.ui.theme.PdColors

fun plugIcon(plug: PlugType): ImageVector = when (plug) {
    PlugType.AC -> Icons.Rounded.ElectricalServices
    PlugType.USB -> Icons.Rounded.Usb
    PlugType.WIRELESS -> Icons.Rounded.WifiTethering
    else -> Icons.Rounded.Cable
}

fun sessionTitle(s: ChargingSessionEntity, profiles: Map<Long, ChargerProfileEntity>): String =
    s.chargerProfileId?.let { profiles[it]?.name } ?: "Untagged · ${s.plugType.label}"

/** Sessions under a minute with no level change are plug wiggles, not real charges. */
fun ChargingSessionEntity.isMicro(): Boolean = endTime != null && endTime - startTime < 60_000 && (levelGained ?: 0) <= 0

@Composable
fun SessionRow(
    session: ChargingSessionEntity,
    profiles: Map<Long, ChargerProfileEntity>,
    now: Long,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
            .testTag("session_${session.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBubble(plugIcon(session.plugType), tint = if (session.isOpen) PdColors.Accent else PdColors.TextSecondary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    sessionTitle(session, profiles),
                    style = MaterialTheme.typography.titleSmall,
                    color = PdColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (session.isOpen) Badge("LIVE", PdColors.Accent)
                if (session.approximate) Badge("≈", PdColors.Warn)
            }
            val gained = if (session.isOpen) "${session.startLevel}% → now" else "${session.startLevel}% → ${session.endLevel}%"
            Text(
                "${Fmt.time(session.startTime)} · $gained · ${Fmt.duration(session.durationMs(now))}",
                style = MaterialTheme.typography.bodySmall,
                color = PdColors.TextSecondary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Fmt.watts(session.typicalWatts ?: session.peakWatts),
                style = MaterialTheme.typography.titleSmall.merge(NumericStyle),
                color = PdColors.TextPrimary,
            )
            Text(Fmt.temp(session.peakTempC), style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = PdColors.TextTertiary)
        }
    }
}
