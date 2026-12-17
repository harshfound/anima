package com.anima.app.di

import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.engine.AddonRuntime
import com.anima.app.core.engine.AndroidBundledAddonAssetSource
import com.anima.app.core.engine.BundledAddonAssetSource
import com.anima.app.core.engine.BytecodeCache
import com.anima.app.core.engine.EnginePreferencesProvider
import com.anima.app.core.engine.EngineRuntimePreferences
import com.anima.app.core.engine.InMemoryOtaMetadataStorage
import com.anima.app.core.engine.InMemorySwrCacheStorage
import com.anima.app.core.engine.MirrorRegistryManager
import com.anima.app.core.engine.OtaMetadataStorage
import com.anima.app.core.engine.OtaUpdateManager
import com.anima.app.core.engine.SwrCacheStorage
import com.anima.app.core.engine.SwrCacheStore
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengeSolver
import com.anima.app.core.network.SsrfGuard
import com.anima.app.core.network.WebViewCfChallengeSolver
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.File

val engineModule = module {
    single { SsrfGuard() }
    single { CancelTokenRegistry() }

    single {
        SwrCacheStore(
            storage = getOrNull<SwrCacheStorage>() ?: InMemorySwrCacheStorage(),
        )
    }

    single {
        AnimaCronetHttpExecutor(
            baseHttpClient = get(),
            ssrfGuard = get(),
            cookieJar = get(),
            cronetProvider = get(),
            cancelTokenRegistry = get(),
        )
    }

    single<CfChallengeSolver> {
        WebViewCfChallengeSolver(
            context = androidContext(),
            cookieJar = get(),
        )
    }

    single<BundledAddonAssetSource> {
        AndroidBundledAddonAssetSource(androidContext())
    }

    single {
        BytecodeCache(
            cacheRootDir = File(androidContext().filesDir, "anima_bytecode"),
        )
    }

    single {
        MirrorRegistryManager(
            storage = getOrNull<OtaMetadataStorage>() ?: InMemoryOtaMetadataStorage(),
            httpClient = get(),
            bundledAssetSource = get(),
            json = get(),
            ssrfGuard = get(),
        )
    }

    single {
        OtaUpdateManager(
            addonsRootDir = File(androidContext().filesDir, "anima_addons"),
            httpClient = get(),
            storage = getOrNull<OtaMetadataStorage>() ?: InMemoryOtaMetadataStorage(),
            bytecodeCache = get(),
            json = get(),
            bundledAssetSource = get(),
            ssrfGuard = get(),
        )
    }

    single {
        AddonRuntime(
            httpClient = get(),
            bytecodeCache = get(),
            ssrfGuard = get(),
            json = get(),
            cancelTokenRegistry = get(),
            httpExecutor = get(),
            swrCacheStore = get(),
            mirrorRegistryManager = get(),
            cfChallengeSolver = get(),
        )
    }

    single {
        AddonRepository(
            otaUpdateManager = get(),
            mirrorRegistryManager = get(),
            addonRuntime = get(),
            preferencesProvider = getOrNull<EnginePreferencesProvider>()
                ?: EnginePreferencesProvider { EngineRuntimePreferences() },
            headerRegistry = get(),
        )
    }
}
