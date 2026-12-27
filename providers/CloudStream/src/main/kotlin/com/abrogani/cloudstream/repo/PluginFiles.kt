package com.abrogani.cloudstream.repo

import com.flixclusive.core.util.coroutines.FlxDispatchers.Companion.withIOContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

@Serializable
internal class PluginManifest(
    @SerialName("pluginClassName") val className: String,
    val version: Int = 0,
    val requiresResources: Boolean = false,
)

internal class PluginFiles(
    client: OkHttpClient,
    private val directory: File,
) {
    private val client = client.newBuilder()
        .callTimeout(2, TimeUnit.MINUTES)
        .followSslRedirects(false)
        .build()

    fun current(key: String): File? = file(key).takeIf(::isValid)

    fun restorePrevious(key: String): Boolean {
        val previous = previous(key)
        if (!isValid(previous)) return false

        file(key).forceDelete()
        return previous.renameTo(file(key))
    }

    suspend fun install(key: String, remote: RemotePlugin) {
        val temp = download(key, remote)

        withContext(NonCancellable) {
            val target = file(key)
            val previous = previous(key)

            if (isValid(target)) {
                previous.forceDelete()
                check(target.renameTo(previous)) { "Could not back up the installed plugin" }
            } else {
                target.forceDelete()
            }

            if (!temp.renameTo(target)) {
                previous.renameTo(target)
                throw IllegalStateException("Could not store the plugin")
            }
            target.setReadOnly()
        }
    }

    fun delete(key: String) {
        file(key).forceDelete()
        previous(key).forceDelete()
        File(directory, "oat").walkBottomUp()
            .filter { it.isFile && it.name.startsWith("$key.") }
            .forEach { it.delete() }
    }

    fun deleteExcept(keys: Set<String>) {
        directory.walkBottomUp()
            .filter { it.isFile && it.name.substringBefore('.') !in keys }
            .forEach { it.forceDelete() }
    }

    fun manifest(file: File): PluginManifest = ZipFile(file).use { zip ->
        val entry = zip.getEntry("manifest.json") ?: throw IllegalStateException("The plugin has no manifest")
        json.decodeFromString(zip.getInputStream(entry).bufferedReader().readText())
    }

    private suspend fun download(key: String, remote: RemotePlugin): File = withIOContext {
        require(remote.url.startsWith("https://")) { "Refusing to download a plugin without https" }
        directory.mkdirs()
        val temp = File(directory, "$key.tmp").also { it.forceDelete() }

        try {
            client.newCall(Request.Builder().url(remote.url).build()).execute().use { response ->
                check(response.isSuccessful) { "Download failed with error ${response.code}" }
                temp.outputStream().use { out -> response.body.byteStream().copyLimited(out) }
            }

            remote.fileHash?.let { expected ->
                val actual = "sha256-${temp.sha256()}"
                if (!actual.equals(expected, ignoreCase = true)) {
                    throw SecurityException("The downloaded plugin doesn't match its checksum")
                }
            }
            check(isValid(temp)) { "The downloaded file is not a CloudStream plugin" }

            temp
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    private fun isValid(file: File): Boolean =
        file.isFile && file.length() > 0 && runCatching { manifest(file) }.isSuccess

    private fun file(key: String) = File(directory, "$key.cs3")

    private fun previous(key: String) = File(directory, "$key.cs3.previous")

    private fun File.forceDelete() {
        if (!exists()) return
        setWritable(true)
        delete()
    }

    private fun InputStream.copyLimited(out: OutputStream) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) break

            total += read
            if (total > MAX_BYTES) throw SecurityException("The plugin is larger than expected")
            out.write(buffer, 0, read)
        }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }
        private const val MAX_BYTES = 50L * 1024 * 1024

        fun keyOf(repoUrl: String, internalName: String): String {
            val name = internalName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(60)
            val source = if (name == internalName) repoUrl else "$repoUrl|$internalName"
            return "$name-${source.sha256().take(8)}"
        }

        private fun String.sha256(): String =
            MessageDigest.getInstance("SHA-256").digest(toByteArray()).toHex()

        private fun File.sha256(): String {
            val digest = MessageDigest.getInstance("SHA-256")
            inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().toHex()
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
