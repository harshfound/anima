package com.anima.app.core.playback

import com.anima.app.core.model.StreamSource

/**
 * Formats [StreamSource] UI labels strictly from add-on supplied [StreamSource.displayName] and
 * [StreamSource.serverGroup], cleaning raw URLs/hashes only if an external add-on omits `displayName`.
 */
object StreamLabelSanitizer {

    private val URL_PREFIX_REGEX = Regex("""^https?://""", RegexOption.IGNORE_CASE)
    private val VERSION_TOKEN_REGEX = Regex("""\bv?\d+(?:\.\d+){1,3}(?:-[a-z0-9]+)?\b|\bv\d+\b""", RegexOption.IGNORE_CASE)
    private val HEX_HASH_REGEX = Regex("""\b[0-9a-f]{7,}\b""", RegexOption.IGNORE_CASE)
    private val UUID_REGEX = Regex("""\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b""", RegexOption.IGNORE_CASE)

    fun addonDisplayName(rawName: String?, addonId: String? = null): String =
        rawName?.trim()?.takeIf { it.isNotEmpty() }
            ?: addonId?.substringAfterLast('.')?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Source"

    fun formatServerName(source: StreamSource): String {
        val explicit = source.displayName?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        return sanitizeFallbackServer(source.server)
    }

    fun formatStreamTitle(source: StreamSource): String {
        val label = formatServerName(source)
        val group = source.serverGroup?.trim()?.takeIf { it.isNotEmpty() }
        return if (group != null && !label.equals(group, ignoreCase = true)) {
            "$group · $label"
        } else {
            label
        }
    }

    internal fun sanitizeFallbackServer(rawServer: String?): String {
        var working = rawServer?.trim().orEmpty()
        if (working.isEmpty()) return "Server"
        if (URL_PREFIX_REGEX.containsMatchIn(working)) {
            working = working.replace(URL_PREFIX_REGEX, "").substringBefore('/')
        }
        if (working.contains(':')) {
            working = working.substringAfter(':').trim()
        }
        working = UUID_REGEX.replace(working, " ")
        working = VERSION_TOKEN_REGEX.replace(working, " ")
        working = HEX_HASH_REGEX.replace(working, " ")
        working = working.replace(Regex("""[-_]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return working.ifBlank { "Server" }
    }
}
