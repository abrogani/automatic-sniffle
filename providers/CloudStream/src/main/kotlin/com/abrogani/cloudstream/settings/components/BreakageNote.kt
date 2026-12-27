package com.abrogani.cloudstream.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons

@Composable
internal fun BreakageNote(modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CloudStreamColors.Warning.copy(alpha = 0.14f))
            .border(1.5.dp, CloudStreamColors.Warning, shape)
            .padding(start = 16.dp, end = if (onDismiss == null) 16.dp else 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = CloudStreamIcons.Warning,
            contentDescription = null,
            tint = CloudStreamColors.Warning,
            modifier = Modifier.size(32.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Expect this to break sometimes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = "It's tightly tied to CloudStream. An update to CloudStream, Flixclusive or a plugin can stop it working until it's fixed.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (onDismiss != null) {
            RoundButton(CloudStreamIcons.Close, "Dismiss", onDismiss, tint = CloudStreamColors.Muted)
        }
    }
}
