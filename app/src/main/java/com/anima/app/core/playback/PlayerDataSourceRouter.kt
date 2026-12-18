package com.anima.app.core.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import co.touchlab.kermit.Logger
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.AnimaCronetProvider
import com.anima.app.core.network.AnimaHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import com.anima.app.core.subtitle.AssFontPrefetcher
import com.anima.app.core.subtitle.SubtitleFontResources
import java.util.Locale

/**
 * Isolated Media3 [DataSource.Factory] router and subtitle/font HTTP helper.
 * Uses pooled OkHttp/Cronet transports with strict per-request header isolation
 * (zero `DefaultHttpDataSource.Factory`).
 */
@OptIn(UnstableApi::class)
internal class PlayerDataSourceRouter(
    private val context: Context,
    private val httpClient: AnimaHttpClient,
    private val cronetProvider: AnimaCronetProvider?,
) {
    private val log = Logger.withTag("PlayerDataSourceRouter")
    private val assFontPrefetcher = AssFontPrefetcher(
        fontCacheDir = File(context.cacheDir, "ass_fonts"),
        httpClient = httpClient,
    )
    private val subtitleProbeClient by lazy {
        httpClient.mediaOkHttpClient.newBuilder()
            .callTimeout(8_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    @Volatile
    var activeStreamFactory: DataSource.Factory =
        PlayerHeaders.createStrictOkHttpDataSourceFactory(httpClient)

    private val loopbackFactory: DataSource.Factory =
        PlayerHeaders.createStrictOkHttpDataSourceFactory(httpClient)

    val localFileFactory: DataSource.Factory =
        DefaultDataSource.Factory(context)

    @Volatile
    var activeSubtitleFactoriesByUrl: Map<String, DataSource.Factory> = emptyMap()

    fun buildStrictNetworkDataSourceFactory(
        declaredHeaders: Map<String, String>,
        uri: String,
    ): DataSource.Factory {
        val baseHttpFactory = cronetProvider?.getOrCreateBaseHttpFactory()
            ?: httpClient.createOkHttpDataSourceFactory(defaultUserAgent = null)
        return PlayerHeaders.wrapWithStrictHeaders(
            upstreamFactory = baseHttpFactory,
            declaredHeaders = declaredHeaders,
            uri = uri,
            cookieJar = httpClient.cookieJar,
        )
    }

    fun createIsolatedDataSourceFactory(): DataSource.Factory = DataSource.Factory {
        object : DataSource {
            private var inner: DataSource? = null

            override fun addTransferListener(transferListener: TransferListener) {
                inner?.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val uri = dataSpec.uri
                val uriStr = uri.toString()
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                val host = uri.host?.lowercase(Locale.ROOT)
                val factory = when {
                    scheme == "file" || scheme == "content" || scheme == "android.resource" || scheme == "data" ->
                        localFileFactory
                    activeSubtitleFactoriesByUrl.containsKey(uriStr) ->
                        activeSubtitleFactoriesByUrl.getValue(uriStr)
                    host == "127.0.0.1" || host == "localhost" ->
                        loopbackFactory
                    else ->
                        activeStreamFactory
                }
                val chosen = factory.createDataSource()
                inner = chosen
                return chosen.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                inner?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

            override fun getUri(): Uri? = inner?.uri

            override fun getResponseHeaders(): Map<String, List<String>> =
                inner?.responseHeaders ?: emptyMap()

            override fun close() {
                try {
                    inner?.close()
                } finally {
                    inner = null
                }
            }
        }
    }

    fun probeSubtitleUrl(track: SubtitleTrack): Boolean {
        if (!DataUriCodec.isHttpUrl(track.url)) return false
        val headers = PlayerHeaders.splitExactHeaders(
            declaredHeaders = track.headers,
            uri = track.url,
            cookieJar = httpClient.cookieJar,
        )
        return runCatching {
            val req = Request.Builder()
                .url(track.url)
                .apply { headers.allHeaders.forEach { (k, v) -> header(k, v) } }
                .build()
            subtitleProbeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body.string()
                if (body.isBlank()) return@use false
                val trimmed = body.trimStart()
                !trimmed.startsWith("<!DOCTYPE", ignoreCase = true) &&
                    !trimmed.startsWith("<html", ignoreCase = true)
            }
        }.getOrDefault(false)
    }

    fun prefetchSubtitleFonts(
        scope: CoroutineScope,
        subtitles: List<SubtitleTrack>,
        onFontLoaded: (fileName: String, bytes: ByteArray) -> Unit,
    ) {
        val assWithFonts = subtitles.filter {
            it.fontUrls.isNotEmpty() &&
                (it.format == SubtitleFormat.ASS || it.format == SubtitleFormat.SSA)
        }
        if (assWithFonts.isEmpty()) return
        assWithFonts.forEach { track ->
            scope.launch {
                assFontPrefetcher.prefetchAndRegister(
                    fontUrls = track.fontUrls,
                    headers = track.headers,
                    onFontLoaded = onFontLoaded,
                )
            }
        }
    }

    fun preloadBundledFallbackFonts(
        scope: CoroutineScope,
        isReleased: () -> Boolean,
        onFontLoaded: (fileName: String, bytes: ByteArray) -> Unit,
    ) {
        scope.launch {
            val loadedFonts = withContext(Dispatchers.IO) {
                val collected = mutableListOf<Pair<String, ByteArray>>()
                SubtitleFontResources.bundledRawFontResources.forEach { (fileName, resId) ->
                    runCatching {
                        context.resources.openRawResource(resId).use { input ->
                            collected += fileName to input.readBytes()
                        }
                    }.onFailure { err ->
                        log.w(err) { "Failed reading bundled subtitle font $fileName" }
                    }
                }
                runCatching {
                    val assetFonts = context.assets.list("fonts").orEmpty()
                    assetFonts
                        .filter { it.endsWith(".ttf", ignoreCase = true) || it.endsWith(".otf", ignoreCase = true) }
                        .forEach { fileName ->
                            val bytes = context.assets.open("fonts/$fileName").use { it.readBytes() }
                            collected += fileName to bytes
                        }
                }
                collected
            }
            if (!isReleased() && loadedFonts.isNotEmpty()) {
                loadedFonts.forEach { (fileName, bytes) -> onFontLoaded(fileName, bytes) }
            }
        }
    }
}
