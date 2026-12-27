package com.abrogani.cloudstream.settings.components

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abrogani.cloudstream.repo.InstalledPlugin
import com.abrogani.cloudstream.repo.RemotePlugin
import com.abrogani.cloudstream.repo.Repo
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons

internal data class PluginItem(
    val key: String,
    val repo: Repo?,
    val remote: RemotePlugin,
    val installed: InstalledPlugin?,
    val update: RemotePlugin?,
    val error: String?,
    val notice: String?,
    val busy: Boolean,
    val hasSettings: Boolean,
) {
    val shelf: Shelf
        get() = when {
            installed == null -> Shelf.Available
            installed.enabled -> Shelf.On
            else -> Shelf.Off
        }
}

private enum class RowAction { Busy, Install, Update, Settings, None }

@Composable
internal fun PluginRow(
    item: PluginItem,
    onOpen: () -> Unit,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val installed = item.installed
    val action = when {
        item.busy -> RowAction.Busy
        installed == null -> RowAction.Install
        item.update != null -> RowAction.Update
        item.hasSettings && installed.enabled -> RowAction.Settings
        else -> RowAction.None
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box {
            RemoteIcon(
                url = item.remote.icon,
                fallback = CloudStreamIcons.Extension,
                size = 48.dp,
                enabled = installed?.enabled != false,
            )
            (item.error ?: item.notice)?.let { problem ->
                Icon(
                    imageVector = CloudStreamIcons.Warning,
                    contentDescription = problem,
                    tint = if (item.error != null) CloudStreamColors.Alert else CloudStreamColors.Warning,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 6.dp, y = 6.dp)
                        .clip(CircleShape)
                        .background(CloudStreamColors.Background)
                        .padding(3.dp)
                        .size(16.dp),
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.remote.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (installed?.enabled == false) CloudStreamColors.Muted else CloudStreamColors.Text,
            )
            Meta(item.remote)
        }

        AnimatedContent(
            targetState = action,
            transitionSpec = { (scaleIn(initialScale = 0.5f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.5f) + fadeOut()) },
            contentAlignment = Alignment.Center,
            label = "action",
        ) { current ->
            when (current) {
                RowAction.Busy -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
                }
                RowAction.Install -> RoundButton(
                    CloudStreamIcons.Download, "Install ${item.remote.name}", onInstall, tint = CloudStreamColors.Muted,
                )
                RowAction.Update -> RoundButton(
                    CloudStreamIcons.Update, "Update ${item.remote.name}", onUpdate,
                    tint = Color.White, background = CloudStreamColors.Primary,
                )
                RowAction.Settings -> RoundButton(
                    CloudStreamIcons.Tune, "${item.remote.name} settings", onSettings, tint = CloudStreamColors.Muted,
                )
                RowAction.None -> Box(Modifier.size(48.dp))
            }
        }
    }
}

@Composable
internal fun Meta(plugin: RemotePlugin) {
    val context = LocalContext.current

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        plugin.language?.let { language ->
            val flag = flagOf(language)
            if (flag != null) {
                Text(flag, style = MaterialTheme.typography.bodySmall)
            } else {
                Icon(CloudStreamIcons.Globe, language, Modifier.size(14.dp), tint = CloudStreamColors.Muted)
            }
        }
        Text("v${plugin.version}", style = MaterialTheme.typography.bodySmall, color = CloudStreamColors.Muted)
        plugin.fileSize?.takeIf { it > 0 }?.let {
            Text(
                text = Formatter.formatShortFileSize(context, it),
                style = MaterialTheme.typography.bodySmall,
                color = CloudStreamColors.Muted,
            )
        }
        MediaKind.of(plugin.types).take(5).forEach { kind ->
            Icon(kind.icon, kind.label, Modifier.size(14.dp), tint = CloudStreamColors.Muted)
        }
    }
}
