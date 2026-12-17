package com.anima.app.di

import com.anima.app.core.engine.LoopbackHlsServer
import com.anima.app.core.network.AnimaCronetProvider
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.DomainCookieJar
import com.anima.app.core.network.StreamHeaderRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val coreModule = module {
    single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    single {
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }

    single { StreamHeaderRegistry() }

    single {
        DomainCookieJar(
            storageFile = AnimaHttpClient.defaultCookieFile(androidContext()),
        )
    }

    single {
        AnimaHttpClient(
            cacheDirectory = AnimaHttpClient.defaultCacheDir(androidContext()),
            cookieJar = get(),
        )
    }

    single { get<AnimaHttpClient>().okHttpClient }

    single {
        AnimaCronetProvider(
            context = androidContext(),
            httpClient = get(),
            headerRegistry = get(),
        )
    }

    single { LoopbackHlsServer() }
}
