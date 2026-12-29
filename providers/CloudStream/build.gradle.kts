import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.SimpleRemapper
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.kotlinx.serialization)
}

// The host's kotlin-stdlib is desugared: its Instant conversions take j$.time.Instant, so
// kotlinx-datetime's calls with java.time.Instant throw NoSuchMethodError. Point them at our own.
val originalDatetime = configurations.create("originalDatetime") { isTransitive = false }

val patchDatetime = tasks.register("patchDatetime") {
    val input: FileCollection = originalDatetime
    val output = layout.buildDirectory.file("patched/kotlinx-datetime.jar")
    inputs.files(input)
    outputs.file(output)

    doLast {
        val remapper = SimpleRemapper(
            Opcodes.ASM9,
            "kotlin/time/jdk8/InstantConversionsJDK8Kt",
            "com/abrogani/cloudstream/runtime/InstantConversionsKt",
        )

        ZipFile(input.singleFile).use { jar ->
            ZipOutputStream(output.get().asFile.outputStream()).use { out ->
                jar.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                    val bytes = jar.getInputStream(entry).use { it.readBytes() }
                    out.putNextEntry(ZipEntry(entry.name))
                    out.write(
                        if (entry.name.endsWith(".class")) {
                            ClassWriter(0)
                                .also { ClassReader(bytes).accept(ClassRemapper(it, remapper), 0) }
                                .toByteArray()
                        } else {
                            bytes
                        }
                    )
                }
            }
        }
    }
}

configurations.configureEach {
    if (name != originalDatetime.name) exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-datetime")
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    originalDatetime(libs.kotlinx.datetime.jvm)
    implementation(files(patchDatetime))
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
        # v0.0.2

        - Fixed an error when a plugin adds dates to episodes, seen with StreamPlay-Anime.

        # v0.0.1

        - First version.
        """.trimIndent()

    iconUrl = "https://github.com/recloudstream/cloudstream/blob/master/app/src/main/res/mipmap-hdpi/ic_launcher.png?raw=true"

    requiresResources = true

    versionMajor = 0
    versionMinor = 0
    versionPatch = 2
    versionBuild = 0

    language = Language.Multiple

    providerType = ProviderType.All

    status = ProviderStatus.Beta
}
