package com.abrogani.cloudstream.settings.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons

internal enum class Shelf(val label: String, val color: Color) {
    On("On", CloudStreamColors.Primary),
    Off("Off", CloudStreamColors.Tint),
    Available("Available", Color(0xFF5A5C63)),
}

@Composable
internal fun ExtensionsBar(
    counts: Map<Shelf, Int>,
    selected: Shelf?,
    onSelect: (Shelf?) -> Unit,
    onAddRepo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(CloudStreamColors.Bar)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SegmentedBar(counts, selected)
            Row {
                Shelf.entries.forEach { shelf ->
                    Legend(shelf, counts[shelf] ?: 0, selected == shelf) {
                        onSelect(shelf.takeIf { it != selected })
                    }
                }
            }
        }
        RoundButton(
            icon = CloudStreamIcons.Add,
            label = "Add repository",
            onClick = onAddRepo,
            tint = Color.White,
            background = CloudStreamColors.Primary,
        )
    }
}

@Composable
private fun SegmentedBar(counts: Map<Shelf, Int>, selected: Shelf?) {
    val total = counts.values.sum().coerceAtLeast(1)
    val raw = Shelf.entries.map { shelf ->
        val count = counts[shelf] ?: 0
        if (count == 0) 0f else (count.toFloat() / total).coerceAtLeast(MIN_SHARE)
    }
    val sum = raw.sum().takeIf { it > 0f } ?: 1f
    val shares = raw.map { share ->
        animateFloatAsState(
            targetValue = share / sum,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
            label = "share",
        )
    }
    val alphas = Shelf.entries.map { shelf ->
        animateFloatAsState(if (selected == null || selected == shelf) 1f else 0.25f, label = "dim")
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(CloudStreamColors.Background),
    ) {
        var x = 0f
        Shelf.entries.forEachIndexed { index, shelf ->
            val width = size.width * shares[index].value.coerceAtLeast(0f)
            drawRect(shelf.color, Offset(x, 0f), Size(width, size.height), alpha = alphas[index].value)
            x += width
        }
    }
}

@Composable
private fun Legend(shelf: Shelf, count: Int, selected: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(
        if (selected) CloudStreamColors.Background else Color.Transparent,
        label = "legend",
    )

    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .padding(vertical = 6.dp)
            .clip(CircleShape)
            .background(background)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(shelf.color))
        Text(shelf.label, style = MaterialTheme.typography.labelMedium)
        AnimatedContent(
            targetState = count,
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                slideInVertically { it * direction } togetherWith slideOutVertically { -it * direction }
            },
            label = "count",
        ) {
            Text("$it", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private const val MIN_SHARE = 0.05f
