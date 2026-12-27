package com.abrogani.cs3.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abrogani.cs3.repo.InstalledPlugin
import com.abrogani.cs3.repo.PluginFiles
import com.abrogani.cs3.repo.PluginStore
import com.abrogani.cs3.repo.RemotePlugin
import com.abrogani.cs3.repo.Repo
import kotlinx.coroutines.CoroutineScope

private val TABS = listOf("Installed", "Browse", "Repositories")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ManagerScreen(
    store: PluginStore,
    providerScope: CoroutineScope,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(store) {
        ManagerState(context.applicationContext, store, scope, providerScope)
    }

    val repos by store.repoFlow.collectAsState(initial = null)
    val plugins by store.pluginFlow.collectAsState(initial = emptyList())
    val errors by store.errors.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(repos) {
        val current = repos ?: return@LaunchedEffect
        if (current.isEmpty()) tab = TABS.lastIndex
        state.loadListings(current)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            TABS.forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }

        when (tab) {
            0 -> InstalledTab(state, plugins, errors, autoUpdate, onAutoUpdateChange)
            1 -> BrowseTab(state, repos.orEmpty(), plugins)
            else -> ReposTab(state, repos.orEmpty())
        }
    }
}

@Composable
private fun InstalledTab(
    state: ManagerState,
    plugins: List<InstalledPlugin>,
    errors: Map<String, String>,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SwitchRow("Update plugins automatically", autoUpdate, onAutoUpdateChange, Modifier.padding(top = 12.dp))
        }
        if (plugins.isEmpty()) item { Message("No plugins installed. Add a repository, then pick plugins in Browse.") }
        items(plugins, key = { it.key }) { InstalledCard(state, it, errors[it.key]) }
    }
}

@Composable
private fun InstalledCard(state: ManagerState, plugin: InstalledPlugin, error: String?) {
    val context = LocalContext.current
    val busy = state.busy[plugin.key] == true
    val update = state.updateFor(plugin)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Heading(plugin.name, details(plugin.remote))
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (update != null && plugin.badVersion == update.version) {
                Text("v${update.version} didn't work here before", style = MaterialTheme.typography.bodySmall)
            }

            SwitchRow("Enabled", plugin.enabled, { state.setEnabled(plugin, it) })
            if (plugin.enabled) {
                SwitchRow("Show on home", plugin.showOnHome, { state.setShowOnHome(plugin, it) })
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (update != null) {
                    TextButton(onClick = { state.update(plugin, update) }, enabled = !busy) {
                        Text("Update to v${update.version}")
                    }
                }
                if (plugin.enabled) {
                    TextButton(onClick = { state.open(plugin, context, settings = true) }, enabled = !busy) {
                        Text("Settings")
                    }
                    TextButton(onClick = { state.open(plugin, context, settings = false) }, enabled = !busy) {
                        Text("Site check")
                    }
                }
                TextButton(onClick = { state.remove(plugin) }, enabled = !busy) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun BrowseTab(state: ManagerState, repos: List<Repo>, plugins: List<InstalledPlugin>) {
    var query by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }

    val all = repos.flatMap { repo -> state.listings[repo.url].orEmpty().map { repo to it } }
    val languages = all.mapNotNull { it.second.language }.distinct().sorted()
    val types = all.flatMap { it.second.types }.distinct().sorted()
    val installed = plugins.map { it.key }.toSet()
    val shown = all.filter { (_, plugin) ->
        plugin.name.contains(query.trim(), ignoreCase = true) &&
            (language == null || plugin.language == language) &&
            (type == null || type in plugin.types)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search plugins") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Chips(languages, language) { language = it }
            Chips(types, type) { type = it }
        }
        items(repos.filter { it.url in state.listingErrors }, key = { "error-${it.url}" }) { repo ->
            Message("${repo.name}: ${state.listingErrors[repo.url]}")
            TextButton(onClick = { state.retry(repo) }) { Text("Try again") }
        }
        if (repos.isEmpty()) item { Message("Add a repository first.") }
        else if (shown.isEmpty()) {
            val loading = repos.any { it.url !in state.listings && it.url !in state.listingErrors }
            item { Message(if (loading) "Loading plugins..." else "No plugins found.") }
        }
        items(shown, key = { (repo, plugin) -> repo.url + plugin.internalName }) { (repo, plugin) ->
            val key = PluginFiles.keyOf(repo.url, plugin.internalName)
            val busy = state.busy[plugin.url] == true

            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Heading(plugin.name, details(plugin))
                        plugin.description?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (plugin.isDown) Text("Marked as down", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { state.install(repo, plugin) },
                        enabled = key !in installed && !busy,
                    ) {
                        Text(
                            when {
                                key in installed -> "Installed"
                                busy -> "Installing..."
                                else -> "Install"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReposTab(state: ManagerState, repos: List<Repo>) {
    var input by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Plugins are made by other people and run code inside this app. Only add repositories you trust.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Repository link or short code") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
            Button(
                onClick = { state.addRepo(input) { input = "" } },
                enabled = input.isNotBlank() && !state.addingRepo,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.addingRepo) "Adding..." else "Add repository")
            }
        }
        items(repos, key = { it.url }) { repo ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Heading(repo.name, repo.url)
                    repo.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    state.listings[repo.url]?.let {
                        Text("${it.size} plugins", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { state.removeRepo(repo) }) {
                        Text("Remove repository and its plugins")
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Chips(options: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    if (options.size < 2) return

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option.takeIf { it != selected }) },
                label = { Text(option) },
            )
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
}

private fun details(plugin: RemotePlugin): String =
    listOfNotNull("v${plugin.version}", plugin.language, plugin.types.joinToString().takeIf { it.isNotEmpty() })
        .joinToString(" · ")
