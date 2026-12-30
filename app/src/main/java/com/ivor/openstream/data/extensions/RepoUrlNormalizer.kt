package com.ivor.openstream.data.extensions

/**
 * Users paste repository links from wherever they found them. Normalise the common shapes into
 * something fetchable, the way CloudStream accepts both a raw link and a GitHub page link.
 */
object RepoUrlNormalizer {

    private val GITHUB_BLOB = Regex(
        "^https://github\\.com/([^/]+)/([^/]+)/blob/(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val GITHUB_TREE_ROOT = Regex(
        "^https://github\\.com/([^/]+)/([^/]+)/?$",
        RegexOption.IGNORE_CASE
    )

    /** This device or one on the same network: localhost, a `.local` name or a private IPv4 address. */
    private val LOCAL_LINK = Regex(
        "^(?:[a-z]+://)?(?:localhost|[a-z0-9-]+\\.local|(?:127|10)(?:\\.\\d{1,3}){3}|192\\.168(?:\\.\\d{1,3}){2}|" +
            "172\\.(?:1[6-9]|2\\d|3[01])(?:\\.\\d{1,3}){2})(?:[:/]|$)",
        RegexOption.IGNORE_CASE
    )

    fun normalize(input: String): String? {
        val pasted = input.trim().trim('"', '\'')
        if (pasted.isEmpty()) return null
        // Stremio's install links (stremio://host/manifest.json) are plain HTTPS underneath, and an
        // add-on's settings page (…/configure) sits next to its manifest.
        val trimmed = pasted
            .replaceFirst(Regex("^stremio://", RegexOption.IGNORE_CASE), "https://")
            .replace(Regex("/configure/?$", RegexOption.IGNORE_CASE), "/manifest.json")

        // An add-on running at home has no certificate, so https would never reach it.
        val local = LOCAL_LINK.find(pasted)
        val withScheme = when {
            local != null && !pasted.startsWith("https://", ignoreCase = true) -> "http://" + trimmed.substringAfter("://")
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.removePrefix("http://")
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.contains(' ') -> return null
            trimmed.contains('.') -> "https://$trimmed"
            else -> return null
        }.trimEnd('/')

        GITHUB_BLOB.find(withScheme)?.let { match ->
            val (owner, repo, path) = match.destructured
            return "https://raw.githubusercontent.com/$owner/$repo/$path"
        }
        GITHUB_TREE_ROOT.find(withScheme)?.let { match ->
            val (owner, repo) = match.destructured
            return "https://raw.githubusercontent.com/$owner/$repo/main/extensions/index.json"
        }
        return withScheme
    }

    /** Stable, filesystem-safe identifier for a repository URL. */
    fun repoId(url: String): String {
        val slug = url
            .removePrefix("https://")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
        return if (slug.isEmpty()) "repo-${url.hashCode().toUInt()}" else "$slug-${url.hashCode().toUInt()}"
    }
}
