package com.anima.app.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.chromium.net.CronetEngine
import org.chromium.net.CronetException
import org.chromium.net.UploadDataProviders
import org.chromium.net.UrlRequest
import org.chromium.net.UrlResponseInfo
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executor

internal object CronetEngineRunner {

    suspend fun execute(
        engine: CronetEngine,
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Long,
        followRedirects: Boolean,
        useCookieJar: Boolean,
        cancelToken: String?,
        ssrfGuard: SsrfGuard,
        cookieJar: DomainCookieJar,
        cancelTokenRegistry: CancelTokenRegistry,
        callbackExecutor: Executor,
    ): HttpFetchRawResponse {
        val startNs = System.nanoTime()
        val deferred = CompletableDeferred<HttpFetchRawResponse>()
        val bufferOutput = ByteArrayOutputStream()
        var redirectCount = 0

        val callback = object : UrlRequest.Callback() {
            override fun onRedirectReceived(
                request: UrlRequest,
                info: UrlResponseInfo,
                newLocationUrl: String,
            ) {
                if (!followRedirects) {
                    request.cancel()
                    deferred.complete(
                        HttpFetchRawResponse(
                            ok = false,
                            status = info.httpStatusCode,
                            finalUrl = info.url,
                            headers = HttpFetchHeaderSupport.flattenHeaderEntries(
                                info.allHeadersAsList,
                                info.url,
                                useCookieJar,
                                cookieJar,
                            ),
                            bodyBytes = ByteArray(0),
                            latencyMs = (System.nanoTime() - startNs) / 1_000_000L,
                            transportUsed = "cronet",
                        ),
                    )
                    return
                }
                if (++redirectCount > HttpFetchHeaderSupport.MAX_REDIRECTS) {
                    request.cancel()
                    deferred.completeExceptionally(IOException("Too many redirects ($redirectCount)"))
                    return
                }
                val ssrfResult = runCatching { ssrfGuard.validateUrl(newLocationUrl) }
                if (ssrfResult.isFailure) {
                    request.cancel()
                    val cause = ssrfResult.exceptionOrNull() ?: SsrfBlockedException("Redirect blocked")
                    deferred.completeExceptionally(SsrfGuardExceptionWrapper(cause))
                    return
                }
                if (useCookieJar) {
                    HttpFetchHeaderSupport.flattenHeaderEntries(info.allHeadersAsList, info.url, true, cookieJar)
                }
                request.followRedirect()
            }

            override fun onResponseStarted(request: UrlRequest, info: UrlResponseInfo) {
                request.read(ByteBuffer.allocateDirect(32 * 1024))
            }

            override fun onReadCompleted(
                request: UrlRequest,
                info: UrlResponseInfo,
                byteBuffer: ByteBuffer,
            ) {
                byteBuffer.flip()
                val chunk = ByteArray(byteBuffer.remaining())
                byteBuffer.get(chunk)
                if (bufferOutput.size() + chunk.size > HttpFetchHeaderSupport.MAX_RESPONSE_BYTES) {
                    request.cancel()
                    deferred.completeExceptionally(IllegalStateException("Response exceeds 16 MiB limit"))
                    return
                }
                bufferOutput.write(chunk)
                byteBuffer.clear()
                request.read(byteBuffer)
            }

            override fun onSucceeded(request: UrlRequest, info: UrlResponseInfo) {
                val headersMap = HttpFetchHeaderSupport.flattenHeaderEntries(
                    info.allHeadersAsList,
                    info.url,
                    useCookieJar,
                    cookieJar,
                )
                val status = info.httpStatusCode
                deferred.complete(
                    HttpFetchRawResponse(
                        ok = status in 200..299,
                        status = status,
                        finalUrl = info.url,
                        headers = headersMap,
                        bodyBytes = bufferOutput.toByteArray(),
                        latencyMs = (System.nanoTime() - startNs) / 1_000_000L,
                        transportUsed = "cronet",
                    ),
                )
            }

            override fun onFailed(request: UrlRequest, info: UrlResponseInfo?, error: CronetException) {
                deferred.completeExceptionally(IOException(error.message ?: "Cronet failure", error))
            }

            override fun onCanceled(request: UrlRequest, info: UrlResponseInfo?) {
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(CancellationException("Request canceled"))
                }
            }
        }

        val builder = engine.newUrlRequestBuilder(url, callback, callbackExecutor).setHttpMethod(method)
        for ((k, v) in headers) {
            if (HttpFetchHeaderSupport.isForbiddenHttp2RequestHeader(k)) continue
            builder.addHeader(k, v)
        }
        if (method in setOf("POST", "PUT", "PATCH") && body != null) {
            val bodyBytes = body.encodeToByteArray()
            if (headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                builder.addHeader("Content-Type", "application/json; charset=utf-8")
            }
            @Suppress("DEPRECATION")
            builder.setUploadDataProvider(UploadDataProviders.create(bodyBytes), callbackExecutor)
        }

        val request = builder.build()
        val unregister = cancelTokenRegistry.registerInFlight(cancelToken) { request.cancel() }
        request.start()
        return try {
            withTimeout(timeoutMs) { deferred.await() }
        } catch (t: Throwable) {
            request.cancel()
            throw t
        } finally {
            unregister()
        }
    }
}
