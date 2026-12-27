package com.abrogani.cloudstream.util

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
internal data class MediaRef(
    val plugin: String,
    val api: String,
    val url: String,
) {
    fun encode(): String = PREFIX + Base64.getUrlEncoder().withoutPadding()
        .encodeToString(Json.encodeToString(serializer(), this).toByteArray())

    companion object {
        private const val PREFIX = "cs3-"

        fun decode(id: String): MediaRef? {
            if (!id.startsWith(PREFIX)) return null

            return runCatching {
                val json = String(Base64.getUrlDecoder().decode(id.removePrefix(PREFIX)))
                Json.decodeFromString(serializer(), json)
            }.getOrNull()
        }
    }
}

internal object EpisodeData {
    fun encode(data: List<String>): String = Json.encodeToString(data)

    fun decode(id: String): List<String> =
        runCatching { Json.decodeFromString<List<String>>(id) }.getOrDefault(listOf(id))
}
