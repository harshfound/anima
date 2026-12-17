package com.anima.app.core.network

import android.content.Context
import android.net.http.HttpEngine
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.annotation.OptIn
import androidx.annotation.RequiresExtension
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpEngineDataSource
import androidx.media3.datasource.cronet.CronetDataSource
import androidx.media3.datasource.cronet.CronetUtil
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import org.chromium.net.CronetEngine
import java.io.File
import java.util.concurrent.Executor

/**
 * Selects the fastest available HTTP/2+QUIC Chrome-TLS transport for Media3 and AnimaHostBridge:
 * 1. Platform [HttpEngine] (`HttpEngineDataSource`) on Android 14+ / S-Ext 7+
 * 2. Google Play Services Cronet (`CronetDataSource`) when available
 * 3. Shared [AnimaHttpClient] OkHttp 5 singleton fallback
 */
class AnimaCronetProvider(
    private val context: Context,
    private val httpClient: AnimaHttpClient,
    private val headerRegistry: StreamHeaderRegistry,
) {
    private val log = Logger.withTag("AnimaCronetProvider")
    internal val networkExecutor: Executor = Dispatchers.IO.asExecutor()

    @Volatile
    private var cachedFactory: HttpDataSource.Factory? = null

    @Volatile
    private var cachedHttpEngine: HttpEngine? = null

    @Volatile
    private var cachedCronetEngine: CronetEngine? = null

    @Volatile
    private var enginesInitialized: Boolean = false

    fun createPlaybackDataSourceFactory(): DataSource.Factory =
        httpClient.wrapWithHeaderRegistry(getOrCreateBaseHttpFactory(), headerRegistry)

    @OptIn(UnstableApi::class)
    fun getOrCreateBaseHttpFactory(): HttpDataSource.Factory {
        cachedFactory?.let { return it }
        return synchronized(this) {
            cachedFactory?.let { return@synchronized it }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7
            ) {
                tryCreatePlatformHttpEngineFactory()
            } else {
                null
            } ?: tryCreatePlayServicesCronetFactory()
                ?: httpClient.createOkHttpDataSourceFactory(defaultUserAgent = null)
            resolved.also { cachedFactory = it }
        }
    }

    internal fun getOrCreateHttpEngine(): HttpEngine? {
        if (cachedHttpEngine != null || enginesInitialized) return cachedHttpEngine
        synchronized(this) {
            if (!enginesInitialized) initPlatformOrCronetEngine()
        }
        return cachedHttpEngine
    }

    internal fun getOrCreateCronetEngine(): CronetEngine? {
        if (cachedCronetEngine != null || enginesInitialized) return cachedCronetEngine
        synchronized(this) {
            if (!enginesInitialized) initPlatformOrCronetEngine()
        }
        return cachedCronetEngine
    }

    private fun initPlatformOrCronetEngine() {
        enginesInitialized = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7
        ) {
            val engine = createPlatformHttpEngine()
            if (engine != null) {
                cachedHttpEngine = engine
                return
            }
        }

        val cronet = buildPlayServicesCronetEngine()
        if (cronet != null) {
            cachedCronetEngine = cronet
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 7)
    private fun createPlatformHttpEngine(): HttpEngine? =
        runCatching {
            val storageDir = File(context.cacheDir, "http_engine_cache").apply { mkdirs() }
            HttpEngine.Builder(context)
                .setEnableHttp2(true)
                .setEnableQuic(true)
                .setStoragePath(storageDir.absolutePath)
                .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISK, 32L * 1024L * 1024L)
                .build()
        }.onFailure { err ->
            log.w(err) { "Platform HttpEngine unavailable; checking Play Services Cronet" }
        }.getOrNull()

    @OptIn(UnstableApi::class)
    private fun buildPlayServicesCronetEngine(): CronetEngine? =
        runCatching {
            CronetUtil.buildCronetEngine(context, AnimaHttpClient.BROWSER_USER_AGENT, true)
        }.onFailure { err ->
            log.w(err) { "Play Services Cronet unavailable; OkHttp fallback active" }
        }.getOrNull()

    @OptIn(UnstableApi::class)
    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 7)
    private fun tryCreatePlatformHttpEngineFactory(): HttpDataSource.Factory? {
        val engine = getOrCreateHttpEngine() ?: return null
        return HttpEngineDataSource.Factory(engine, networkExecutor)
            .setConnectionTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)
            .setResetTimeoutOnRedirects(true)
            .setContentTypePredicate { true }
    }

    @OptIn(UnstableApi::class)
    private fun tryCreatePlayServicesCronetFactory(): HttpDataSource.Factory? {
        val engine = getOrCreateCronetEngine() ?: return null
        return CronetDataSource.Factory(engine, networkExecutor)
            .setConnectionTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)
            .setResetTimeoutOnRedirects(true)
            .setContentTypePredicate { true }
    }
}
