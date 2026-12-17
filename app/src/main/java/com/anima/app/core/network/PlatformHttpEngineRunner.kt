package com.anima.app.core.network

import android.net.http.HttpEngine
import android.net.http.HttpException
import android.net.http.UploadDataProvider
import android.net.http.UploadDataSink
import android.net.http.UrlRequest
import android.net.http.UrlResponseInfo
import android.os.Build
import androidx.annotation.RequiresExtension
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executor

@RequiresExtension(extension = Build.VERSION_CODES.S, version = 7)
internal object PlatformHttpEngineRunner {

    suspend fun execute(
        engine: HttpEngine,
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

        val callback = object : UrlRequest.Callback {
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
                                info.headers.asList,
                                info.url,
                                useCookieJar,
                                cookieJar,
                            ),
                            bodyBytes = ByteArray(0),
                            latencyMs = (System.nanoTime() - startNs) / 1_000_000L,
                            transportUsed = "http_engine",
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
                    HttpFetchHeaderSupport.flattenHeaderEntries(info.headers.asList, info.url, true, cookieJar)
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
                    info.headers.asList,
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
                        transportUsed = "http_engine",
                    ),
                )
            }

            override fun onFailed(request: UrlRequest, info: UrlResponseInfo?, error: HttpException) {
                deferred.completeExceptionally(IOException(error.message ?: "HttpEngine failure", error))
            }

            override fun onCanceled(request: UrlRequest, info: UrlResponseInfo?) {
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(CancellationException("Request canceled"))
                }
            }
        }

        val builder = engine.newUrlRequestBuilder(url, callbackExecutor, callback).setHttpMethod(method)
        for ((k, v) in headers) {
            if (HttpFetchHeaderSupport.isForbiddenHttp2RequestHeader(k)) continue
            builder.addHeader(k, v)
        }
        if (method in setOf("POST", "PUT", "PATCH") && body != null) {
            val bodyBytes = body.encodeToByteArray()
            if (headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                builder.addHeader("Content-Type", "application/json; charset=utf-8")
            }
            builder.setUploadDataProvider(ByteArrayPlatformUploadProvider(bodyBytes), callbackExecutor)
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

    private class ByteArrayPlatformUploadProvider(
        private val bytes: ByteArray,
    ) : UploadDataProvider() {
        private var offset = 0

        override fun getLength(): Long = bytes.size.toLong()

        override fun read(uploadDataSink: UploadDataSink, byteBuffer: ByteBuffer) {
            val remaining = bytes.size - offset
            val toWrite = minOf(remaining, byteBuffer.remaining())
            byteBuffer.put(bytes, offset, toWrite)
            offset += toWrite
            uploadDataSink.onReadSucceeded(false)
        }

        override fun rewind(uploadDataSink: UploadDataSink) {
            offset = 0
            uploadDataSink.onRewindSucceeded()
        }
    }
}
