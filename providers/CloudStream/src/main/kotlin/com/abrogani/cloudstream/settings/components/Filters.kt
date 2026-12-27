package com.abrogani.cloudstream.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrogani.cloudstream.repo.Repo
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons
import com.lagradost.cloudstream3.utils.SubtitleHelper
import java.util.Locale

internal fun flagOf(language: String?): String? =
    runCatching { SubtitleHelper.getFlagFromIso(language) }.getOrNull()

@Composable
internal fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        cursorBrush = SolidColor(CloudStreamColors.Primary),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = CloudStreamColors.Text),
        modifier = modifier.semantics { contentDescription = "Search plugins" },
        decorationBox = { field ->
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(CloudStreamColors.Field)
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(CloudStreamIcons.Search, contentDescription = null, tint = CloudStreamColors.Muted)
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text("Search", style = MaterialTheme.typography.bodyLarge, color = CloudStreamColors.Muted)
                    }
                    field()
                }
                AnimatedVisibility(visible = value.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                    RoundButton(CloudStreamIcons.Close, "Clear search", { onChange("") }, tint = CloudStreamColors.Muted)
                }
            }
        },
    )
}

@Composable
internal fun RepoRow(
    repos: List<Repo>,
    failed: Set<String>,
    selected: String?,
    onSelect: (Repo) -> Unit,
    busy: Set<String>,
    onRetry: (Repo) -> Unit,
    onRemove: (Repo) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(repos, key = { it.url }) { repo ->
            val isSelected = repo.url == selected
            val hasFailed = repo.url in failed
            val isBusy = repo.url in busy

            Pill(
                selected = isSelected,
                onClick = { if (isBusy) Unit else if (hasFailed) onRetry(repo) else onSelect(repo) },
                modifier = Modifier.animateItem(),
                description = if (hasFailed) "${repo.name} failed to load. Try again" else repo.name,
                leading = {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = CloudStreamColors.Text,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    } else if (hasFailed) {
                        Icon(CloudStreamIcons.Warning, contentDescription = null, tint = CloudStreamColors.Alert)
                    } else {
                        RemoteIcon(repo.iconUrl, CloudStreamIcons.Github, 24.dp)
                    }
                },
                trailing = if ((isSelected || hasFailed) && !isBusy) {
                    {
                        RoundButton(
                            icon = CloudStreamIcons.Close,
                            label = "Remove ${repo.name}",
                            onClick = { onRemove(repo) },
                            size = 40.dp,
                        )
                    }
                } else {
                    null
                },
                label = repo.name,
                showLabel = true,
            )
        }
    }
}

@Composable
internal fun KindRow(kinds: List<MediaKind>, selected: MediaKind?, onSelect: (MediaKind?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(kinds, key = { it.name }) { kind ->
            Pill(
                selected = kind == selected,
                onClick = { onSelect(kind.takeIf { it != selected }) },
                description = kind.label,
                leading = { Icon(kind.icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
                label = kind.label,
                showLabel = kind == selected,
            )
        }
    }
}

@Composable
private fun Pill(
    selected: Boolean,
    onClick: () -> Unit,
    description: String,
    label: String,
    showLabel: Boolean,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val background by animateColorAsState(
        if (selected) CloudStreamColors.Primary else CloudStreamColors.Surface,
        label = "pill",
    )

    Row(
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(background)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(start = 12.dp, end = if (trailing == null) 12.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        AnimatedVisibility(
            visible = showLabel,
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else CloudStreamColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LanguageSheet(
    languages: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CloudStreamColors.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            (listOf(null) + languages).forEach { language ->
                val background by animateColorAsState(
                    if (language == selected) CloudStreamColors.Primary else CloudStreamColors.Bar,
                    label = "language",
                )
                Column(
                    modifier = Modifier
                        .size(width = 78.dp, height = 72.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(background)
                        .selectable(selected = language == selected, role = Role.RadioButton) { onSelect(language) }
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    val flag = flagOf(language)
                    if (flag != null) {
                        Text(flag, fontSize = 24.sp)
                    } else {
                        Icon(CloudStreamIcons.Globe, contentDescription = null)
                    }
                    Text(
                        text = language?.let(::languageName) ?: "All",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun languageName(tag: String): String {
    val language = Locale.forLanguageTag(tag.replace('_', '-')).displayLanguage
    if (language.isNotBlank() && !language.equals(tag, ignoreCase = true)) return language

    return runCatching { Locale("", tag).displayCountry }.getOrNull()?.takeIf { it.isNotBlank() } ?: tag
}
