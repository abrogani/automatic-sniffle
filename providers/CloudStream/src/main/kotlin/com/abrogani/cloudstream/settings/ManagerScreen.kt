package com.abrogani.cloudstream.settings

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import com.abrogani.cloudstream.repo.InstalledPlugin
import com.abrogani.cloudstream.repo.PluginFiles
import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.repo.Repo
import com.abrogani.cloudstream.settings.components.AddRepoSheet
import com.abrogani.cloudstream.settings.components.BreakageNote
import com.abrogani.cloudstream.settings.components.ExtensionsBar
import com.abrogani.cloudstream.settings.components.KindRow
import com.abrogani.cloudstream.settings.components.LanguageSheet
import com.abrogani.cloudstream.settings.components.MediaKind
import com.abrogani.cloudstream.settings.components.PluginActions
import com.abrogani.cloudstream.settings.components.PluginItem
import com.abrogani.cloudstream.settings.components.PluginRow
import com.abrogani.cloudstream.settings.components.PluginSheet
import com.abrogani.cloudstream.settings.components.RemoveRepoSheet
import com.abrogani.cloudstream.settings.components.RepoRow
import com.abrogani.cloudstream.settings.components.RoundButton
import com.abrogani.cloudstream.settings.components.SearchField
import com.abrogani.cloudstream.settings.components.Shelf
import com.abrogani.cloudstream.settings.components.ActionButton
import com.abrogani.cloudstream.settings.components.flagOf
import com.abrogani.cloudstream.settings.theme.CloudStreamColors
import com.abrogani.cloudstream.settings.theme.CloudStreamIcons
import com.abrogani.cloudstream.settings.theme.CloudStreamTheme
import com.flixclusive.core.util.android.showToast
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun ManagerScreen(
    store: PluginStore,
    providerScope: CoroutineScope,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
    showNote: Boolean,
    onDismissNote: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(store) { ManagerState(context.applicationContext, store, scope, providerScope) }

    val repos by store.repoFlow.collectAsState(initial = null)
    val plugins by store.pluginFlow.collectAsState(initial = null)
    val errors by store.errors.collectAsState()

    var addingRepo by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Repo?>(null) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(repos) { repos?.let(state::loadListings) }
    LaunchedEffect(plugins) { plugins?.let(state::findSettings) }

    CloudStreamTheme {
        Box(modifier = Modifier.fillMaxSize().background(CloudStreamColors.Background)) {
            val currentRepos = repos
            val currentPlugins = plugins
            if (currentRepos == null || currentPlugins == null) return@Box

            val items = items(state, currentRepos, currentPlugins, errors)

            Crossfade(targetState = currentRepos.isEmpty(), label = "empty") { empty ->
                if (empty) {
                    Welcome(onAdd = { addingRepo = true })
                } else {
                    Library(
                        state = state,
                        repos = currentRepos,
                        items = items,
                        autoUpdate = autoUpdate,
                        onAutoUpdateChange = {
                            onAutoUpdateChange(it)
                            context.showToast(if (it) "Plugins update automatically" else "Automatic updates are off")
                        },
                        showNote = showNote,
                        onDismissNote = onDismissNote,
                        onOpen = { openKey = it.key },
                        onAddRepo = { addingRepo = true },
                        onRemoveRepo = { removing = it },
                    )
                }
            }

            if (addingRepo) {
                AddRepoSheet(
                    adding = state.addingRepo,
                    onAdd = { link -> state.addRepo(link) { addingRepo = false } },
                    onDismiss = { addingRepo = false },
                )
            }
            removing?.let { repo ->
                RemoveRepoSheet(
                    repo = repo,
                    installed = currentPlugins.count { it.repoUrl == repo.url },
                    onRemove = {
                        state.removeRepo(repo)
                        removing = null
                    },
                    onDismiss = { removing = null },
                )
            }
            items.firstOrNull { it.key == openKey }?.let { item ->
                PluginSheet(
                    item = item,
                    actions = actions(state, item, context) { openKey = null },
                    onDismiss = { openKey = null },
                )
            }
        }
    }
}

@Composable
private fun Library(
    state: ManagerState,
    repos: List<Repo>,
    items: List<PluginItem>,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
    showNote: Boolean,
    onDismissNote: () -> Unit,
    onOpen: (PluginItem) -> Unit,
    onAddRepo: () -> Unit,
    onRemoveRepo: (Repo) -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableStateOf<Shelf?>(null) }
    var chosenKind by rememberSaveable { mutableStateOf<MediaKind?>(null) }
    var chosenLanguage by rememberSaveable { mutableStateOf<String?>(null) }
    var chosenRepo by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    val first = remember { items.filter { it.installed != null }.map { it.key }.toSet() }

    val repoUrl = chosenRepo?.takeIf { url -> repos.any { it.url == url } }
    val inRepo = if (repoUrl == null) items.distinctBy { it.remote.url } else items.filter { it.repo?.url == repoUrl }
    val kinds = MediaKind.of(inRepo.flatMap { it.remote.types })
    val languages = inRepo.mapNotNull { it.remote.language }.distinct().sorted()
    val kind = chosenKind?.takeIf { it in kinds }
    val language = chosenLanguage?.takeIf { it in languages }
    val matching = inRepo.filter { item ->
        item.remote.name.contains(query.trim(), ignoreCase = true) &&
            (kind?.matches(item.remote.types) ?: true) &&
            (language == null || item.remote.language == language)
    }
    val shown = matching
        .filter { shelf == null || it.shelf == shelf }
        .sortedWith(compareBy({ it.key !in first }, { it.remote.name.lowercase() }))
    val loading = repos.any { it.url !in state.listings && it.url !in state.listingErrors }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchField(query, { query = it }, Modifier.weight(1f))
            LanguageButton(language) { choosingLanguage = true }
            RoundButton(
                icon = CloudStreamIcons.AutoUpdate,
                label = if (autoUpdate) "Turn off automatic updates" else "Turn on automatic updates",
                onClick = { onAutoUpdateChange(!autoUpdate) },
                tint = if (autoUpdate) CloudStreamColors.Good else CloudStreamColors.Muted,
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            if (showNote) {
                item(key = "note") {
                    BreakageNote(
                        modifier = Modifier.animateItem().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        onDismiss = onDismissNote,
                    )
                }
            }
            item(key = "repos") {
                RepoRow(
                    repos = repos,
                    failed = state.listingErrors.keys.toSet(),
                    selected = repoUrl,
                    onSelect = { repo -> chosenRepo = repo.url.takeIf { it != repoUrl } },
                    busy = repos.map { it.url }.filter { state.busy[it] == true }.toSet(),
                    onRetry = state::retry,
                    onRemove = onRemoveRepo,
                )
            }
            item(key = "kinds") {
                Box(modifier = Modifier.padding(vertical = 10.dp)) {
                    KindRow(kinds, kind) { chosenKind = it }
                }
            }
            items(shown, key = { it.key }) { item ->
                PluginRow(
                    item = item,
                    onOpen = { onOpen(item) },
                    onInstall = { item.repo?.let { state.install(it, item.remote) } },
                    onUpdate = { item.installed?.let { plugin -> item.update?.let { state.update(plugin, it) } } },
                    onSettings = { item.installed?.let { state.open(it, context, settings = true) } },
                    modifier = Modifier.animateItem(),
                )
            }
            if (shown.isEmpty()) {
                item(key = "nothing") {
                    Box(modifier = Modifier.fillMaxWidth().padding(56.dp), contentAlignment = Alignment.Center) {
                        when {
                            loading -> CircularProgressIndicator()
                            items.isEmpty() && state.listingErrors.isNotEmpty() ->
                                Nothing(CloudStreamIcons.Warning, "Couldn't load. Tap the repository to try again.")
                            else -> Nothing(CloudStreamIcons.Search, "No plugins here")
                        }
                    }
                }
            }
        }

        ExtensionsBar(
            counts = matching.groupingBy { it.shelf }.eachCount(),
            selected = shelf,
            onSelect = { shelf = it },
            onAddRepo = onAddRepo,
        )
    }

    if (choosingLanguage) {
        LanguageSheet(
            languages = languages,
            selected = language,
            onSelect = {
                chosenLanguage = it
                choosingLanguage = false
            },
            onDismiss = { choosingLanguage = false },
        )
    }
}

@Composable
private fun LanguageButton(language: String?, onClick: () -> Unit) {
    val flag = flagOf(language)
    if (flag == null) {
        RoundButton(
            icon = CloudStreamIcons.Globe,
            label = "Language",
            onClick = onClick,
            tint = if (language == null) CloudStreamColors.Muted else CloudStreamColors.Primary,
        )
        return
    }

    Box(
        modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Language", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(flag, fontSize = 22.sp)
    }
}

@Composable
private fun Welcome(onAdd: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "welcome")
    val lift by transition.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(tween(1_800), RepeatMode.Reverse),
        label = "lift",
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = CloudStreamIcons.Extension,
            contentDescription = null,
            tint = CloudStreamColors.Primary,
            modifier = Modifier.size(120.dp).graphicsLayer {
                translationY = lift.dp.toPx()
                rotationZ = lift / 2
            },
        )
        Text("Add a repository to get plugins", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        ActionButton(
            icon = CloudStreamIcons.Add,
            label = "Add repository",
            onClick = onAdd,
        )
        BreakageNote()
    }
}

@Composable
private fun Nothing(icon: ImageVector, text: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = CloudStreamColors.Muted, modifier = Modifier.size(48.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = CloudStreamColors.Muted)
    }
}

private fun items(
    state: ManagerState,
    repos: List<Repo>,
    plugins: List<InstalledPlugin>,
    errors: Map<String, String>,
): List<PluginItem> {
    val byUrl = repos.associateBy { it.url }
    val installed = plugins.map { plugin ->
        PluginItem(
            key = plugin.key,
            repo = byUrl[plugin.repoUrl],
            remote = plugin.remote,
            installed = plugin,
            update = state.updateFor(plugin),
            error = errors[plugin.key],
            notice = state.noticeFor(plugin, hasRepo = plugin.repoUrl in byUrl),
            busy = state.busy[plugin.key] == true || state.busy[plugin.remote.url] == true,
            hasSettings = state.withSettings[plugin.key] == true,
        )
    }
    val keys = installed.map { it.key }.toSet()
    val available = repos.flatMap { repo ->
        state.listings[repo.url]?.plugins.orEmpty().mapNotNull { remote ->
            val key = PluginFiles.keyOf(repo.url, remote.internalName)
            if (key in keys) return@mapNotNull null

            PluginItem(
                key = key,
                repo = repo,
                remote = remote,
                installed = null,
                update = null,
                error = null,
                notice = ManagerState.DOWN.takeIf { remote.isDown },
                busy = state.busy[remote.url] == true,
                hasSettings = false,
            )
        }
    }

    return installed + available
}

private fun actions(
    state: ManagerState,
    item: PluginItem,
    context: Context,
    close: () -> Unit,
): PluginActions {
    val installed = item.installed

    return PluginActions(
        install = { item.repo?.let { state.install(it, item.remote) } },
        update = { if (installed != null && item.update != null) state.update(installed, item.update) },
        setEnabled = { value -> installed?.let { state.setEnabled(it, value) } },
        setShowOnHome = { value -> installed?.let { state.setShowOnHome(it, value) } },
        settings = {
            close()
            installed?.let { state.open(it, context, settings = true) }
        },
        siteCheck = {
            close()
            installed?.let { state.open(it, context, settings = false) }
        },
        remove = {
            close()
            installed?.let(state::remove)
        },
    )
}
