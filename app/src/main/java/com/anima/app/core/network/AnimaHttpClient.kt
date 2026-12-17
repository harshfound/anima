package com.anima.app.core.network

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp 5 singleton configured with HTTP/2 + HTTP/1.1 ALPN, ETag-compatible disk caching,
 * shared [DomainCookieJar], and strict header-truthful Media3 DataSource creation.
 */
class AnimaHttpClient(
    cacheDirectory: File? = null,
    cacheSizeBytes: Long = DEFAULT_CACHE_SIZE_BYTES,
    val cookieJar: DomainCookieJar = DomainCookieJar(),
) {
    val cache: Cache? = cacheDirectory?.let { dir ->
        dir.mkdirs()
        Cache(dir, cacheSizeBytes)
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 48
                maxRequestsPerHost = 12
            },
        )
        .apply {
            if (cache != null) cache(cache)
        }
        .build()

    /**
     * Dedicated isolated OkHttp client for video segments, HLS playlists, subtitle files, and
     * 16-connection parallel downloads. Never shares its dispatcher/cache with JSON metadata calls
     * and omits `callTimeout` so large 4G reads are never prematurely aborted.
     */
    val mediaOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            },
        )
        .build()

    @OptIn(UnstableApi::class)
    fun createOkHttpDataSourceFactory(
        defaultUserAgent: String? = null,
    ): HttpDataSource.Factory =
        OkHttpDataSource.Factory(mediaOkHttpClient).apply {
            if (!defaultUserAgent.isNullOrBlank()) setUserAgent(defaultUserAgent)
            // Accept disguised CDN segment Content-Types (.webp, .png, .jpg, .css, .js, .txt, .html)
            setContentTypePredicate { true }
        }

    @OptIn(UnstableApi::class)
    fun wrapWithHeaderRegistry(
        upstreamFactory: HttpDataSource.Factory,
        headerRegistry: StreamHeaderRegistry,
    ): DataSource.Factory =
        ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val uriStr = dataSpec.uri.toString()
            val extra = headerRegistry.resolve(uriStr)
            val merged = LinkedHashMap<String, String>(dataSpec.httpRequestHeaders.size + extra.size + 2)
            putHeadersCaseInsensitive(merged, dataSpec.httpRequestHeaders)
            putHeadersCaseInsensitive(merged, extra)

            // Forward ONLY headers declared by the addon (+ cf_clearance cookie/UA if solved).
            val cookieHeader = cookieJar.cookieHeaderFor(uriStr)
            val hasCfClearance = cookieHeader?.contains("cf_clearance=") == true
            if (hasCfClearance) {
                val clearedUa = cookieJar.getClearedUserAgent(uriStr)
                if (!clearedUa.isNullOrBlank() && merged.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    merged["User-Agent"] = clearedUa
                }
                if (merged.keys.none { it.equals("Cookie", ignoreCase = true) }) {
                    merged["Cookie"] = cookieHeader
                }
            }

            dataSpec.buildUpon()
                .setHttpRequestHeaders(merged)
                .build()
        }

    private fun putHeadersCaseInsensitive(
        target: MutableMap<String, String>,
        source: Map<String, String>,
    ) {
        for ((k, v) in source) {
            if (k.isBlank()) continue
            val existingKey = target.keys.firstOrNull { it.equals(k, ignoreCase = true) }
            if (existingKey != null && existingKey != k) target.remove(existingKey)
            target[k] = v
        }
    }

    companion object {
        const val DEFAULT_CACHE_SIZE_BYTES = 50L * 1024L * 1024L
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        fun defaultCacheDir(context: Context): File = File(context.cacheDir, "http_etag_cache")
        fun defaultCookieFile(context: Context): File = File(context.filesDir, "anima_cookies.json")
    }
}
