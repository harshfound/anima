package com.anima.app.core.network

import android.os.Build
import android.os.ext.SdkExtensions
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.Locale

/**
 * Unified HTTP/2 + HTTP/3 + Chrome-TLS executor for `AnimaHostBridge`.
 * Enforces exact caller headers (never injecting default `Referer`, `Origin`, or `User-Agent`),
 * [SsrfGuard] across all redirect hops, lower-cased headers with `\n` `set-cookie` joining, and
 * cooperative `cancelToken` cancellation.
 */
class AnimaCronetHttpExecutor(
    baseHttpClient: OkHttpClient,
    private val ssrfGuard: SsrfGuard,
    private val cookieJar: DomainCookieJar = DomainCookieJar(),
    private val cronetProvider: AnimaCronetProvider? = null,
    private val cancelTokenRegistry: CancelTokenRegistry = CancelTokenRegistry(),
    private val callbackExecutor: Executor = cronetProvider?.networkExecutor ?: Dispatchers.IO.asExecutor(),
) {
    private val log = Logger.withTag("AnimaCronetExecutor")
    private val guardedOkHttp: OkHttpClient = ssrfGuard.wrapOkHttpClient(
        baseHttpClient.newBuilder()
            .cookieJar(cookieJar)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(DEFAULT_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build(),
    )

    private val okHttpVariantCache = ConcurrentHashMap<ClientVariantKey, OkHttpClient>()

    private data class ClientVariantKey(
        val followRedirects: Boolean,
        val useCookieJar: Boolean,
        val forceHttp1: Boolean,
    )

    internal suspend fun execute(req: HttpFetchRequest): HttpFetchRawResponse {
        if (cancelTokenRegistry.isCancelled(req.cancelToken)) {
            throw CancellationException("Request cancelled by cancelToken")
        }
        val validatedUrl = ssrfGuard.validateUrl(req.url).toString()
        val timeoutMs = req.timeoutMs.coerceIn(500L, 30_000L)
        val mergedHeaders = HttpFetchHeaderSupport.buildNormalizedHeaders(
            url = validatedUrl,
            callerHeaders = req.headers,
            useCookieJar = req.useCookieJar,
            cookieJar = cookieJar,
        )
        val transport = req.transport.trim().lowercase(Locale.ROOT)

        if (transport == "auto" || transport == "cronet" || transport == "http2") {
            val httpEngine = cronetProvider?.getOrCreateHttpEngine()
            if (httpEngine != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7
            ) {
                try {
                    return PlatformHttpEngineRunner.execute(
                        engine = httpEngine,
                        url = validatedUrl,
                        method = req.method.uppercase(Locale.ROOT),
                        headers = mergedHeaders,
                        body = req.body,
                        timeoutMs = timeoutMs,
                        followRedirects = req.followRedirects,
                        useCookieJar = req.useCookieJar,
                        cancelToken = req.cancelToken,
                        ssrfGuard = ssrfGuard,
                        cookieJar = cookieJar,
                        cancelTokenRegistry = cancelTokenRegistry,
                        callbackExecutor = callbackExecutor,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: SsrfGuardExceptionWrapper) {
                    throw err.cause ?: err
                } catch (err: Throwable) {
                    log.w(err) { "Platform HttpEngine failed for $validatedUrl; trying fallback" }
                }
            }

            val cronetEngine = cronetProvider?.getOrCreateCronetEngine()
            if (cronetEngine != null) {
                try {
                    return CronetEngineRunner.execute(
                        engine = cronetEngine,
                        url = validatedUrl,
                        method = req.method.uppercase(Locale.ROOT),
                        headers = mergedHeaders,
                        body = req.body,
                        timeoutMs = timeoutMs,
                        followRedirects = req.followRedirects,
                        useCookieJar = req.useCookieJar,
                        cancelToken = req.cancelToken,
                        ssrfGuard = ssrfGuard,
                        cookieJar = cookieJar,
                        cancelTokenRegistry = cancelTokenRegistry,
                        callbackExecutor = callbackExecutor,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: SsrfGuardExceptionWrapper) {
                    throw err.cause ?: err
                } catch (err: Throwable) {
                    log.w(err) { "Cronet failed for $validatedUrl; falling back to OkHttp" }
                }
            }
        }

        return withContext(Dispatchers.IO) {
            executeWithOkHttp(
                url = validatedUrl,
                method = req.method.uppercase(Locale.ROOT),
                headers = mergedHeaders,
                body = req.body,
                timeoutMs = timeoutMs,
                followRedirects = req.followRedirects,
                useCookieJar = req.useCookieJar,
                forceHttp1 = transport == "http1",
                cancelToken = req.cancelToken,
            )
        }
    }

    private fun executeWithOkHttp(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Long,
        followRedirects: Boolean,
        useCookieJar: Boolean,
        forceHttp1: Boolean,
        cancelToken: String?,
    ): HttpFetchRawResponse {
        val startNs = System.nanoTime()
        val requestBody = if (method in setOf("POST", "PUT", "PATCH") && body != null) {
            val ct = headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value?.toMediaTypeOrNull()
                ?: "application/json; charset=utf-8".toMediaTypeOrNull()
            body.toRequestBody(ct)
        } else {
            null
        }

        val request = Request.Builder()
            .url(url)
            .headers(headers.toHeaders())
            .method(method, requestBody)
            .build()

        val client = resolveOkHttpClient(timeoutMs, followRedirects, useCookieJar, forceHttp1)
        val call = client.newCall(request)
        val unregister = cancelTokenRegistry.registerInFlight(cancelToken) { call.cancel() }
        try {
            call.execute().use { response ->
                val rawBytes = response.body.bytes()
                if (rawBytes.size > HttpFetchHeaderSupport.MAX_RESPONSE_BYTES) {
                    val mib = HttpFetchHeaderSupport.MAX_RESPONSE_BYTES / (1024 * 1024)
                    throw IllegalStateException("Response exceeds $mib MiB limit")
                }
                val respHeaders = linkedMapOf<String, String>()
                for (name in response.headers.names()) {
                    val lower = name.lowercase(Locale.ROOT)
                    if (lower == "content-encoding" || lower == "content-length") continue
                    respHeaders[lower] = response.headers.values(name).joinToString("\n")
                }
                val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                return HttpFetchRawResponse(
                    ok = response.isSuccessful,
                    status = response.code,
                    finalUrl = response.request.url.toString(),
                    headers = respHeaders,
                    bodyBytes = rawBytes,
                    latencyMs = latencyMs,
                    transportUsed = if (forceHttp1) "okhttp_h1" else "okhttp_h2",
                )
            }
        } finally {
            unregister()
        }
    }

    private fun resolveOkHttpClient(
        timeoutMs: Long,
        followRedirects: Boolean,
        useCookieJar: Boolean,
        forceHttp1: Boolean,
    ): OkHttpClient {
        val baseVariant = okHttpVariantCache.getOrPut(
            ClientVariantKey(followRedirects, useCookieJar, forceHttp1),
        ) {
            guardedOkHttp.newBuilder()
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .apply {
                    if (!useCookieJar) cookieJar(CookieJar.NO_COOKIES)
                    if (forceHttp1) protocols(listOf(Protocol.HTTP_1_1))
                }
                .build()
        }
        return if (timeoutMs == DEFAULT_CALL_TIMEOUT_MS) {
            baseVariant
        } else {
            baseVariant.newBuilder()
                .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .connectTimeout(timeoutMs.coerceAtMost(12_000L), TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs.coerceAtMost(12_000L), TimeUnit.MILLISECONDS)
                .build()
        }
    }

    companion object {
        private const val DEFAULT_CALL_TIMEOUT_MS = 10_000L
    }
}
