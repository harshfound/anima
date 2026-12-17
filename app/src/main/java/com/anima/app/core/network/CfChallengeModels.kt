package com.anima.app.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class WebViewChallengeOptions(
    val timeoutMs: Long = 15_000L,
    val userAgent: String? = null,
    val waitForCookie: String? = null,
    val waitForSelector: String? = null,
)

data class CfChallengeResult(
    val solved: Boolean,
    val status: Int = if (solved) 200 else 403,
    val url: String = "",
    val cookieHeader: String? = null,
    val cookies: Map<String, String> = emptyMap(),
    val userAgent: String? = null,
    val html: String? = null,
    val error: String? = null,
)

/**
 * Emitted to [CfChallengeSolver.activePrompt] when an off-screen WebView check detects an
 * interactive Turnstile verification so the UI can display a calm bottom sheet.
 */
data class CfChallengePrompt(
    val id: String,
    val url: String,
    val userAgent: String,
    val title: String = "Quick security check",
    val subtitle: String = "Please confirm to continue loading streams.",
    val waitForCookie: String = "cf_clearance",
    val onSolved: (cookieHeader: String, finalUrl: String, resolvedUa: String) -> Unit,
    val onDismissed: () -> Unit,
)

interface CfChallengeSolver {
    val available: Boolean
        get() = false

    val activePrompt: StateFlow<CfChallengePrompt?>

    suspend fun solve(
        url: String,
        timeoutMs: Long = 15_000L,
    ): CfChallengeResult = solve(url, WebViewChallengeOptions(timeoutMs = timeoutMs))

    suspend fun solve(
        url: String,
        options: WebViewChallengeOptions,
    ): CfChallengeResult
}

object NoOpCfChallengeSolver : CfChallengeSolver {
    override val available: Boolean = false
    override val activePrompt: StateFlow<CfChallengePrompt?> = MutableStateFlow(null)

    override suspend fun solve(url: String, options: WebViewChallengeOptions): CfChallengeResult =
        CfChallengeResult(
            solved = false,
            status = 403,
            url = url,
            error = "Verification unavailable",
        )
}

internal fun parseCookieHeaderMap(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val out = linkedMapOf<String, String>()
    for (part in raw.split(';')) {
        val eq = part.indexOf('=')
        if (eq <= 0) continue
        val name = part.substring(0, eq).trim()
        val value = part.substring(eq + 1).trim()
        if (name.isNotBlank()) out[name] = value
    }
    return out
}
