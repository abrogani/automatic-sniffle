package com.abrogani.cloudstream.settings.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons

@Composable
internal fun RemoteIcon(
    url: String?,
    fallback: ImageVector,
    size: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var loaded by remember(url) { mutableStateOf(false) }
    val saturation by animateFloatAsState(if (enabled) 1f else 0f, label = "saturation")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.5f, label = "alpha")

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(size / 4))
            .background(CloudStreamColors.Bar),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(fallback, contentDescription = null, tint = CloudStreamColors.Muted, modifier = Modifier.size(size / 2))
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { loaded = true },
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) }),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun RoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    background: Color = Color.Transparent,
    enabled: Boolean = true,
    size: Dp = 48.dp,
) {
    val color by animateColorAsState(background, label = "background")
    val content by animateColorAsState(tint, label = "tint")

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = content, modifier = Modifier.size(24.dp))
    }
}

@Composable
internal fun Tile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    accent: Color = CloudStreamColors.Primary,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "press",
    )
    val background by animateColorAsState(if (selected) accent else CloudStreamColors.Bar, label = "tile")
    val content by animateColorAsState(if (selected) Color.White else CloudStreamColors.Text, label = "content")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.38f, label = "enabled")

    Column(
        modifier = modifier
            .scale(scale)
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .clickable(
                interactionSource = interactions,
                indication = ripple(),
                enabled = enabled && !busy,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 16.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (busy) {
                CircularProgressIndicator(color = content, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
            } else {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(28.dp))
            }
        }
        Text(
            text = label,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    color: Color = CloudStreamColors.Primary,
) {
    Button(
        onClick = { if (!busy) onClick() },
        modifier = modifier.height(48.dp),
        enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(start = 18.dp, end = 24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.White,
            disabledContainerColor = CloudStreamColors.Bar,
            disabledContentColor = CloudStreamColors.Muted,
        ),
    ) {
        Crossfade(targetState = busy, label = "busy") { working ->
            if (working) {
                CircularProgressIndicator(
                    color = LocalContentColor.current,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

internal enum class MediaKind(val label: String, val icon: ImageVector, private vararg val types: String) {
    Movies("Movies", CloudStreamIcons.Movie, "Movie"),
    Series("Series", CloudStreamIcons.Tv, "TvSeries"),
    Anime("Anime", CloudStreamIcons.Sparkle, "Anime", "AnimeMovie", "OVA"),
    Cartoons("Cartoons", CloudStreamIcons.Brush, "Cartoon"),
    AsianDrama("Asian drama", CloudStreamIcons.Heart, "AsianDrama"),
    Documentaries("Documentaries", CloudStreamIcons.Camera, "Documentary"),
    Live("Live", CloudStreamIcons.Live, "Live"),
    Torrents("Torrents", CloudStreamIcons.Link, "Torrent"),
    Audio("Audio", CloudStreamIcons.Music, "Music", "Audio", "AudioBook", "Podcast"),
    Other("Other", CloudStreamIcons.Extension, "Others", "Video", "CustomMedia", "NSFW");

    fun matches(all: List<String>) = all.any { type -> types.any { it.equals(type, ignoreCase = true) } }

    companion object {
        fun of(types: List<String>) = entries.filter { it.matches(types) }
    }
}
