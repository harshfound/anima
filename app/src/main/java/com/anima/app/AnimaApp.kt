package com.anima.app

import android.app.Application
import co.touchlab.kermit.Logger
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowHardware
import coil3.request.allowRgb565
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.di.coreModule
import com.anima.app.di.dataModule
import com.anima.app.di.engineModule
import com.anima.app.di.playerModule
import com.anima.app.di.uiModule
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

class AnimaApp : Application(), SingletonImageLoader.Factory {
    private val animaHttpClient: AnimaHttpClient by inject()

    override fun onCreate() {
        super.onCreate()
        if (AnimaCrashHandler.isCrashProcess(this)) return
        AnimaCrashHandler.install(this)
        Logger.setTag("Anima")

        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.INFO else Level.ERROR)
            androidContext(this@AnimaApp)
            modules(
                listOf(
                    coreModule,
                    engineModule,
                    dataModule,
                    playerModule,
                    uiModule,
                ),
            )
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.22)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache").toOkioPath())
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .allowRgb565(true)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { animaHttpClient.okHttpClient },
                    ),
                )
            }
            .build()
}
