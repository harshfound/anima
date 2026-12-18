package com.anima.app.core.network

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale

/**
 * Two-stage WebView Cloudflare solver:
 * 1. Tries an off-screen [WebView] first (~4.5s) for automatic JS challenge clearance.
 * 2. If interactive Turnstile verification is detected, emits [CfChallengePrompt] on
 *    [activePrompt] for the UI to render inside a calm BottomSheet until `cf_clearance`
 *    is captured or dismissed.
 */
class WebViewCfChallengeSolver(
    private val context: Context,
    private val cookieJar: DomainCookieJar,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : CfChallengeSolver {
    override val available: Boolean = true

    private val _activePrompt = MutableStateFlow<CfChallengePrompt?>(null)
    override val activePrompt: StateFlow<CfChallengePrompt?> = _activePrompt.asStateFlow()

    private val log = Logger.withTag("CfChallengeSolver")
    private val domainLocks = ConcurrentHashMap<String, Mutex>()
    private val negativeCooldownUntil = ConcurrentHashMap<String, Long>()

    override suspend fun solve(
        url: String,
        options: WebViewChallengeOptions,
    ): CfChallengeResult {
        val httpUrl = url.toHttpUrlOrNull()
            ?: return CfChallengeResult(solved = false, url = url, error = "Invalid URL: $url")
        val domain = httpUrl.host.lowercase(Locale.ROOT)
        val mutex = domainLocks.getOrPut(domain) { Mutex() }

        return mutex.withLock {
            val targetCookie = options.waitForCookie?.takeIf { it.isNotBlank() } ?: "cf_clearance"
            val existingCookies = cookieJar.cookieHeaderFor(url)
            if (existingCookies?.contains("$targetCookie=") == true) {
                return@withLock CfChallengeResult(
                    solved = true,
                    status = 200,
                    url = url,
                    cookieHeader = existingCookies,
                    cookies = parseCookieHeaderMap(existingCookies),
                    userAgent = cookieJar.getClearedUserAgent(url),
                )
            }

            val cooldownUntil = negativeCooldownUntil[domain] ?: 0L
            if (cooldownUntil > nowMs()) {
                return@withLock CfChallengeResult(
                    solved = false,
                    status = 403,
                    url = url,
                    error = "Verification cooling down",
                )
            }

            val userAgent = resolveUserAgent(options.userAgent)
            val totalTimeoutMs = options.timeoutMs.coerceIn(4_500L, 45_000L)
            val headlessBudgetMs = minOf(HEADLESS_GRACE_MS, totalTimeoutMs)

            val offscreenResult = withContext(Dispatchers.Main) {
                runHeadlessWebViewAttempt(url, domain, userAgent, headlessBudgetMs, targetCookie)
            }

            if (offscreenResult.solved || offscreenResult.fatalNetworkError) {
                updateCooldown(domain, offscreenResult.result.solved)
                return@withLock offscreenResult.result
            }

            val interactiveBudgetMs = (totalTimeoutMs - headlessBudgetMs).coerceAtLeast(15_000L)
            val interactiveResult = awaitInteractiveChallenge(
                url = url,
                domain = domain,
                userAgent = userAgent,
                targetCookie = targetCookie,
                timeoutMs = interactiveBudgetMs,
            )
            updateCooldown(domain, interactiveResult.solved)
            interactiveResult
        }
    }

    private suspend fun resolveUserAgent(explicitUa: String?): String {
        explicitUa?.takeIf { it.isNotBlank() }?.let { return it }
        return try {
            withContext(Dispatchers.Main) { WebSettings.getDefaultUserAgent(context) }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            AnimaHttpClient.BROWSER_USER_AGENT
        }
    }

    private fun updateCooldown(domain: String, solved: Boolean) {
        if (solved) {
            negativeCooldownUntil.remove(domain)
        } else {
            negativeCooldownUntil[domain] = nowMs() + NEGATIVE_COOLDOWN_MS
        }
    }

    private data class HeadlessAttemptOutcome(
        val solved: Boolean,
        val fatalNetworkError: Boolean,
        val result: CfChallengeResult,
    )

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun runHeadlessWebViewAttempt(
        url: String,
        domain: String,
        userAgent: String,
        timeoutMs: Long,
        targetCookie: String,
    ): HeadlessAttemptOutcome {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        val webView = WebView(context.applicationContext)
        var pageFinished = false
        val fatalError = CompletableDeferred<String>()

        try {
            cookieManager.setAcceptThirdPartyCookies(webView, true)
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                if (userAgent.isNotBlank()) userAgentString = userAgent
            }
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                    pageFinished = true
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true && !fatalError.isCompleted) {
                        val code = error?.errorCode ?: -1
                        if (code < 0) fatalError.complete("WebView error $code")
                    }
                }
            }

            webView.loadUrl(url)
            val outcome = withTimeoutOrNull(timeoutMs) {
                while (true) {
                    if (fatalError.isCompleted) {
                        return@withTimeoutOrNull HeadlessAttemptOutcome(
                            solved = false,
                            fatalNetworkError = true,
                            result = CfChallengeResult(
                                solved = false,
                                status = 502,
                                url = url,
                                userAgent = userAgent,
                                error = fatalError.await(),
                            ),
                        )
                    }
                    val rawCookies = cookieManager.getCookie(url).orEmpty()
                    val title = webView.title.orEmpty()
                    val hasClearance = rawCookies.contains("$targetCookie=")
                    val clearedWithoutChallenge = pageFinished &&
                        title.isNotBlank() &&
                        !title.contains("Just a moment", ignoreCase = true) &&
                        !title.contains("Attention Required", ignoreCase = true)

                    if (hasClearance || clearedWithoutChallenge) {
                        persistSolvedCookies(url, domain, rawCookies, userAgent, cookieManager)
                        return@withTimeoutOrNull HeadlessAttemptOutcome(
                            solved = true,
                            fatalNetworkError = false,
                            result = CfChallengeResult(
                                solved = true,
                                status = 200,
                                url = webView.url ?: url,
                                cookieHeader = rawCookies.ifBlank { null },
                                cookies = parseCookieHeaderMap(rawCookies),
                                userAgent = userAgent,
                            ),
                        )
                    }
                    delay(300L)
                }
                @Suppress("UNREACHABLE_CODE")
                HeadlessAttemptOutcome(false, false, CfChallengeResult(false, url = url))
            }

            return outcome ?: HeadlessAttemptOutcome(
                solved = false,
                fatalNetworkError = false,
                result = CfChallengeResult(
                    solved = false,
                    status = 403,
                    url = url,
                    userAgent = userAgent,
                    error = "Interactive verification needed",
                ),
            )
        } finally {
            runCatching {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    private suspend fun awaitInteractiveChallenge(
        url: String,
        domain: String,
        userAgent: String,
        targetCookie: String,
        timeoutMs: Long,
    ): CfChallengeResult {
        val completion = CompletableDeferred<CfChallengeResult>()
        val promptId = UUID.randomUUID().toString()
        val prompt = CfChallengePrompt(
            id = promptId,
            url = url,
            userAgent = userAgent,
            waitForCookie = targetCookie,
            onSolved = { rawCookies, finalUrl, resolvedUa ->
                val effectiveUa = resolvedUa.ifBlank { userAgent }
                persistSolvedCookies(url, domain, rawCookies, effectiveUa, CookieManager.getInstance())
                completion.complete(
                    CfChallengeResult(
                        solved = true,
                        status = 200,
                        url = finalUrl.ifBlank { url },
                        cookieHeader = rawCookies.ifBlank { null },
                        cookies = parseCookieHeaderMap(rawCookies),
                        userAgent = effectiveUa,
                    ),
                )
            },
            onDismissed = {
                completion.complete(
                    CfChallengeResult(
                        solved = false,
                        status = 403,
                        url = url,
                        userAgent = userAgent,
                        error = "Security check cancelled",
                    ),
                )
            },
        )

        _activePrompt.value = prompt
        return try {
            withTimeoutOrNull(timeoutMs) { completion.await() }
                ?: CfChallengeResult(
                    solved = false,
                    status = 403,
                    url = url,
                    userAgent = userAgent,
                    error = "Security check timed out",
                )
        } finally {
            if (_activePrompt.value?.id == promptId) {
                _activePrompt.value = null
            }
        }
    }

    private fun persistSolvedCookies(
        url: String,
        domain: String,
        rawCookies: String,
        userAgent: String,
        cookieManager: CookieManager,
    ) {
        if (rawCookies.isNotBlank()) cookieJar.importRawCookieHeader(url, rawCookies)
        if (userAgent.isNotBlank()) cookieJar.setClearedUserAgent(domain, userAgent)
        runCatching { cookieManager.flush() }
        log.i { "Solved verification for $domain" }
    }

    companion object {
        private const val HEADLESS_GRACE_MS = 4_500L
        private const val NEGATIVE_COOLDOWN_MS = 8_000L
    }
}
