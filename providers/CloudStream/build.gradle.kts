import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType

plugins {
    alias(libs.plugins.kotlinx.serialization)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)
    implementation(libs.ktor.http)
    implementation(libs.ksoup)
    implementation(libs.cryptography.core)
    implementation(libs.cryptography.provider.optimal)
    implementation(libs.androidx.preference) { isTransitive = false }
    //noinspection Aligned16KB
    implementation(libs.quickjs)

    compileOnly(libs.androidx.appcompat)
    compileOnly(libs.androidx.fragment)
    compileOnly(libs.material)

    testImplementation(libs.strikt)
    testImplementation(libs.datastore)
    testImplementation(libs.androidx.appcompat)

    androidTestImplementation(libs.androidx.appcompat)
    androidTestImplementation(libs.androidx.fragment)
    androidTestImplementation(libs.material)
}

android {
    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

flxProvider {
    description =
        """
        Runs CloudStream (CS3) plugins in Flixclusive.

        ⚠️ **Expect this to break sometimes.** It is tightly tied to CloudStream. An update to CloudStream, Flixclusive or a plugin can stop it working until it's fixed.

        Add a CloudStream repository in this provider's settings, install the plugins you want, and use them for catalogs, search and links. No repositories or plugins are included.

        Plugins are made by other people and run code inside the app. Only add repositories you trust.
        """.trimIndent()

    changelog =
        """
        # v0.0.1

        - First version.
        """.trimIndent()

    iconUrl = "https://github.com/recloudstream/cloudstream/blob/master/app/src/main/res/mipmap-hdpi/ic_launcher.png?raw=true"

    requiresResources = true

    versionMajor = 0
    versionMinor = 0
    versionPatch = 1
    versionBuild = 0

    language = Language.Multiple

    providerType = ProviderType.All

    status = ProviderStatus.Beta
}
