package com.abrogani.cloudstream.settings.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons
import kotlinx.coroutines.delay

internal class PluginActions(
    val install: () -> Unit,
    val update: () -> Unit,
    val setEnabled: (Boolean) -> Unit,
    val setShowOnHome: (Boolean) -> Unit,
    val settings: () -> Unit,
    val siteCheck: () -> Unit,
    val remove: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginSheet(item: PluginItem, actions: PluginActions, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CloudStreamColors.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RemoteIcon(
                    url = item.remote.icon,
                    fallback = CloudStreamIcons.Extension,
                    size = 72.dp,
                    enabled = item.installed?.enabled != false,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.remote.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Meta(item.remote)
                }
            }

            item.error?.let { Problem(it, CloudStreamColors.Alert) }
            item.notice?.let { Problem(it, CloudStreamColors.Warning) }

            item.remote.description?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CloudStreamColors.Muted,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AnimatedContent(targetState = item.installed != null, label = "installed") { installed ->
                if (installed) InstalledTiles(item, actions) else {
                    ActionButton(
                        icon = CloudStreamIcons.Download,
                        label = "Install",
                        onClick = actions.install,
                        busy = item.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun InstalledTiles(item: PluginItem, actions: PluginActions) {
    val installed = item.installed ?: return
    var confirming by remember { mutableStateOf(false) }

    LaunchedEffect(confirming) {
        if (confirming) {
            delay(3_000)
            confirming = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(visible = item.update != null) {
            ActionButton(
                icon = CloudStreamIcons.Update,
                label = "Update to v${item.update?.version ?: installed.version}",
                onClick = actions.update,
                busy = item.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(
                icon = CloudStreamIcons.Power,
                label = if (installed.enabled) "On" else "Off",
                onClick = { actions.setEnabled(!installed.enabled) },
                selected = installed.enabled,
                modifier = Modifier.weight(1f),
            )
            Tile(
                icon = CloudStreamIcons.Home,
                label = "On home",
                onClick = { actions.setShowOnHome(!installed.showOnHome) },
                selected = installed.enabled && installed.showOnHome,
                enabled = installed.enabled,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(
                icon = CloudStreamIcons.Tune,
                label = "Settings",
                onClick = actions.settings,
                enabled = installed.enabled && item.hasSettings,
                modifier = Modifier.weight(1f),
            )
            Tile(
                icon = CloudStreamIcons.Shield,
                label = "Site check",
                onClick = actions.siteCheck,
                enabled = installed.enabled,
                modifier = Modifier.weight(1f),
            )
            Tile(
                icon = CloudStreamIcons.Delete,
                label = if (confirming) "Tap again" else "Remove",
                onClick = { if (confirming) actions.remove() else confirming = true },
                selected = confirming,
                accent = CloudStreamColors.Alert,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Problem(message: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(CloudStreamIcons.Warning, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}
