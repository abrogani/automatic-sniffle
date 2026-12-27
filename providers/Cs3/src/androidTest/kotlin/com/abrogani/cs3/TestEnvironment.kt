package com.abrogani.cs3

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrogani.cs3.feature.Cs3CatalogApi
import com.abrogani.cs3.feature.Cs3CrossMatchApi
import com.abrogani.cs3.feature.Cs3MediaLinkApi
import com.abrogani.cs3.feature.Cs3MetadataApi
import com.abrogani.cs3.feature.Cs3SearchApi
import com.abrogani.cs3.feature.LinkCollector
import com.abrogani.cs3.feature.PluginCaller
import com.abrogani.cs3.feature.TypeResolver
import com.abrogani.cs3.repo.PluginFiles
import com.abrogani.cs3.repo.PluginStore
import com.abrogani.cs3.repo.RepoClient
import com.abrogani.cs3.runtime.PluginHost
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.abrogani.cs3.util.toReleaseDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.Collections
import java.util.UUID

internal class TestEnvironment(
    context: Context,
    client: OkHttpClient = OkHttpClient(),
    name: String = UUID.randomUUID().toString(),
) {
    val directory = File(context.cacheDir, "cs3-$name").apply { deleteRecursively(); mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = PreferenceDataStoreFactory.create { File(directory, "test.preferences_pb") }
    private val files = PluginFiles(client, File(directory, "plugins"))
    val store = PluginStore(settings, RepoClient(client), files, PluginHost(files))
    private val caller = PluginCaller(context, store, scope)
    private val types = TypeResolver(settings, caller)
    val catalog = Cs3CatalogApi(caller, types, ID)
    val search = Cs3SearchApi(caller, types, ID)
    val metadata = Cs3MetadataApi(caller, types, ID)
    private val crossMatch = Cs3CrossMatchApi(store, ID)
    val links = Cs3MediaLinkApi(caller, metadata, LinkCollector(scope))

    suspend fun crossMatched(target: Target): List<MediaLink> {
        val media = crossMatch.getByFuzzy(target.media) ?: return emptyList()
        val episode = target.season?.let { (media as Show).getEpisode(it, target.episode)!! }
        val found = Collections.synchronizedList(mutableListOf<MediaLink>())
        links.getLinks(media, episode) { found += it }
        return synchronized(found) { found.toList() }
    }

    class Target(
        val title: String,
        year: Int,
        imdb: String,
        val season: Int? = null,
        val episode: Int = 1,
        seasons: List<Int> = emptyList(),
    ) {
        val label = if (season == null) title else "$title S${season}E$episode"
        private val ids = mapOf(MediaIdSource.IMDB to imdb)
        val media: MediaMetadata = if (season == null) {
            Movie(
                id = imdb, title = title, providerId = "other", posterImage = null,
                externalIds = ids, releaseDate = year.toReleaseDate(),
            )
        } else {
            Show(
                id = imdb, title = title, providerId = "other", posterImage = null,
                externalIds = ids, releaseDate = year.toReleaseDate(),
                seasons = seasons.mapIndexed { index, count -> Season.Partial("s$index", index + 1, true, count) },
                totalEpisodes = seasons.sum(), totalSeasons = seasons.size,
            )
        }
    }

    companion object {
        const val ID = "cs3-test"
        const val REPO = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/repo.json"

        val INCEPTION = Target("Inception", 2010, "tt1375666")
        val JAWAN = Target("Jawan", 2023, "tt15354916")
        val BREAKING_BAD = Target("Breaking Bad", 2008, "tt0903747", 1, 2, listOf(7, 13, 13, 13, 16))
        val SQUID_GAME = Target("Squid Game", 2021, "tt10919420", 1, 2, listOf(9, 7, 6))
        val ONE_PIECE = Target("One Piece", 1999, "tt0388629", 1, 2, listOf(61))
        val SOLO_LEVELING = Target("Solo Leveling", 2024, "tt21209876", 1, 2, listOf(12, 13))

        fun List<MediaLink>.streams() = filterIsInstance<Stream>()
    }
}
