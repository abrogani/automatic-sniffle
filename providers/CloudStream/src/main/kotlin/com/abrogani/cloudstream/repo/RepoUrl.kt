package com.abrogani.cloudstream.repo

internal object RepoUrl {
    private val PREFIX = Regex("^(cloudstreamrepo://|https://cs\\.repo/\\??)")
    private val SHORT_CODE = Regex("^!?[a-zA-Z0-9_-]+$")

    fun normalize(input: String): String? {
        val url = input.trim()
        if (PREFIX.containsMatchIn(url)) {
            val rest = url.replace(PREFIX, "")
            return when {
                rest.isBlank() -> null
                rest.startsWith("https://") -> rest
                rest.contains("://") -> null
                else -> "https://$rest"
            }
        }

        return url.takeIf { it.startsWith("https://") && it.length > "https://".length }
    }

    fun isSame(first: String, second: String): Boolean = canonical(first) == canonical(second)

    private fun canonical(url: String): String = url.replace("/refs/heads/", "/").trimEnd('/')

    fun shortlink(input: String): String? {
        val code = input.trim()
        if (!SHORT_CODE.matches(code)) return null

        return if (code.startsWith("!")) "https://py.md/${code.drop(1)}" else "https://cutt.ly/$code"
    }

    fun isDeadShortlink(target: String): Boolean {
        val url = target.removeSuffix("/")
        return url in setOf("https://py.md", "https://cutt.ly") ||
            url.startsWith("https://py.md/404") ||
            url.startsWith("https://cutt.ly/404")
    }
}
