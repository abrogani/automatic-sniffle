package com.abrogani.cloudstream.repo

import com.flixclusive.core.util.coroutines.FlxDispatchers.Companion.withIOContext
import com.flixclusive.core.util.coroutines.mapAsync
import com.flixclusive.core.util.log.warnLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal class RepoClient(client: OkHttpClient) {
    private val client = client.newBuilder()
        .callTimeout(30, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    class Listing(val repo: Repo, val plugins: List<RemotePlugin>, val isComplete: Boolean = true)

    suspend fun fetch(input: String): Listing = withIOContext {
        val url = resolve(input)
        val root = json.parseToJsonElement(get(url))

        if (root is JsonArray) {
            return@withIOContext Listing(Repo(url = url, name = nameFromUrl(url)), parsePlugins(root))
        }

        val manifest = json.decodeFromJsonElement<RepoManifest>(root)
        require(manifest.pluginLists.isNotEmpty()) { "This repository has no plugin lists" }

        val lists = manifest.pluginLists.mapAsync { list ->
            runCatching { parsePlugins(json.parseToJsonElement(get(requireHttps(list)))) }
        }
        if (lists.all { it.isFailure }) throw lists.first().exceptionOrNull()!!

        lists.forEach { result -> result.exceptionOrNull()?.let { warnLog("[CloudStream] A plugin list failed to load: $it") } }

        Listing(
            repo = Repo(url = url, name = manifest.name, description = manifest.description, iconUrl = manifest.iconUrl),
            plugins = lists.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.internalName },
            isComplete = lists.all { it.isSuccess },
        )
    }

    private fun resolve(input: String): String {
        val direct = RepoUrl.normalize(input)
        if (direct != null) return direct

        val shortlink = RepoUrl.shortlink(input)
            ?: throw IllegalArgumentException("Enter a repository link that starts with https://")

        val response = client.newBuilder().followRedirects(false).build()
            .newCall(Request.Builder().url(shortlink).build())
            .execute()

        val target = response.use { it.header("Location") }
        if (target == null || RepoUrl.isDeadShortlink(target)) {
            throw IllegalArgumentException("That short code doesn't lead to a repository")
        }

        return requireHttps(target)
    }

    private fun get(url: String): String =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful) { "The server answered with error ${response.code}" }
            response.body.string()
        }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun parsePlugins(text: String): List<RemotePlugin> = parsePlugins(json.parseToJsonElement(text))

        private fun parsePlugins(root: JsonElement): List<RemotePlugin> {
            check(root is JsonArray) { "The plugin list is malformed" }

            return root
                .mapNotNull { runCatching { json.decodeFromJsonElement<RemotePlugin>(it) }.getOrNull() }
                .filter { it.url.startsWith("https://") && it.internalName.isNotBlank() }
                .groupBy { it.internalName }
                .map { (_, versions) -> versions.maxBy { it.version } }
        }

        private fun requireHttps(url: String): String {
            require(url.startsWith("https://")) { "Only https:// links are supported" }
            return url
        }

        private fun nameFromUrl(url: String): String =
            url.removePrefix("https://").split("/").getOrNull(1)?.takeIf { it.isNotBlank() } ?: url
    }
}
