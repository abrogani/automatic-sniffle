package com.abrogani.cloudstream.repo

import kotlinx.serialization.Serializable

@Serializable
internal data class Repo(
    val url: String,
    val name: String,
    val description: String? = null,
    val iconUrl: String? = null,
)

@Serializable
internal data class RepoManifest(
    val name: String,
    val description: String? = null,
    val iconUrl: String? = null,
    val pluginLists: List<String> = emptyList(),
)

@Serializable
internal data class RemotePlugin(
    val url: String,
    val internalName: String,
    val version: Int,
    val name: String = internalName,
    val status: Int = STATUS_OK,
    val description: String? = null,
    val language: String? = null,
    val tvTypes: List<String>? = null,
    val iconUrl: String? = null,
    val fileHash: String? = null,
    val fileSize: Long? = null,
) {
    val icon: String? get() = iconUrl?.replace("%size%", "128")?.replace("%exact_size%", "128")

    val isDown: Boolean get() = status == STATUS_DOWN

    val types: List<String>
        get() = tvTypes.orEmpty().flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val STATUS_DOWN = 0
        const val STATUS_OK = 1
    }
}

@Serializable
internal data class InstalledPlugin(
    val key: String,
    val repoUrl: String,
    val remote: RemotePlugin,
    val enabled: Boolean = true,
    val showOnHome: Boolean = true,
    val badVersion: Int? = null,
) {
    val name: String get() = remote.name
    val version: Int get() = remote.version
}
