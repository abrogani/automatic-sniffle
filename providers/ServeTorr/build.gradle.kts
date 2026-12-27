import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderType
import com.flixclusive.model.provider.ProviderStatus

dependencies {

    testImplementation(libs.strikt)
}

android {}

flxProvider {
    description =
        """
        Plays torrent links from your other providers.

        Magnets, .torrent files and info hashes found by other providers are streamed through a local torrent engine, so they play like any other link. Download the engine once from this provider's settings (about 9 MB).

        🚨 EXPERIMENTAL!! This provider hooks into the app's internals and may stop working after an app update. 🚨
        """.trimIndent()

    changelog =
        """
        # v0.0.6

        - Torrent engine updated to v10.
        """.trimIndent()

    versionMajor = 0
    versionMinor = 0
    versionPatch = 6
    versionBuild = 0

    iconUrl = "https://i.imgur.com/8DkFv24.png"

    language = Language.Multiple

    providerType = ProviderType("Torrent")

    status = ProviderStatus.Beta
}
