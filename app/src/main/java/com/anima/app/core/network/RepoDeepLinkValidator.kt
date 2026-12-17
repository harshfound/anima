package com.anima.app.core.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.net.URLDecoder

sealed interface RepoDeepLinkParseResult {
    data class Valid(val repoUrl: String) : RepoDeepLinkParseResult
    data class Invalid(val reason: String) : RepoDeepLinkParseResult
    data object NotAddRepoLink : RepoDeepLinkParseResult
}

sealed interface RepoUrlValidationResult {
    data class Valid(val normalizedUrl: String) : RepoUrlValidationResult
    data class Invalid(val reason: String) : RepoUrlValidationResult
}

/**
 * Pure-Kotlin validator for `anima://add-repo?url=...` deep links and manual HTTPS repository URLs.
 */
object RepoDeepLinkValidator {

    fun parseDeepLink(rawUri: String?, ssrfGuard: SsrfGuard = SsrfGuard()): RepoDeepLinkParseResult {
        if (rawUri.isNullOrBlank()) return RepoDeepLinkParseResult.NotAddRepoLink
        val uri = runCatching { URI(rawUri.trim()) }.getOrNull()
            ?: return RepoDeepLinkParseResult.NotAddRepoLink

        if (!uri.scheme.equals("anima", ignoreCase = true) ||
            !uri.host.equals("add-repo", ignoreCase = true)
        ) {
            return RepoDeepLinkParseResult.NotAddRepoLink
        }

        val targetUrl = extractQueryParam(uri.rawQuery, "url")
            ?: return RepoDeepLinkParseResult.Invalid("Missing repository URL parameter")

        return when (val validated = validateRepoUrl(targetUrl, ssrfGuard, resolveDns = false)) {
            is RepoUrlValidationResult.Valid -> RepoDeepLinkParseResult.Valid(validated.normalizedUrl)
            is RepoUrlValidationResult.Invalid -> RepoDeepLinkParseResult.Invalid(validated.reason)
        }
    }

    fun validateRepoUrl(
        rawUrl: String?,
        ssrfGuard: SsrfGuard = SsrfGuard(),
        resolveDns: Boolean = true,
    ): RepoUrlValidationResult {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return RepoUrlValidationResult.Invalid("Repository URL cannot be empty")
        }
        val parsed = trimmed.toHttpUrlOrNull()
            ?: return RepoUrlValidationResult.Invalid("Enter a valid repository URL")
        if (!parsed.isHttps && !ssrfGuard.allowLoopbackForTesting) {
            return RepoUrlValidationResult.Invalid("Repository URL must use HTTPS")
        }
        return runCatching {
            if (resolveDns) {
                ssrfGuard.validateUrl(parsed.toString())
            } else {
                ssrfGuard.validateUrlSyntaxOnly(parsed.toString())
            }
            RepoUrlValidationResult.Valid(parsed.toString())
        }.getOrElse { err ->
            RepoUrlValidationResult.Invalid(err.message ?: "Blocked unsafe repository URL")
        }
    }

    private fun extractQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        val utf8 = Charsets.UTF_8.name()
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val name = URLDecoder.decode(pair.substring(0, idx), utf8)
            if (name == key) {
                val value = URLDecoder.decode(pair.substring(idx + 1), utf8).trim()
                return value.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }
}
