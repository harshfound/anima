package com.anima.app.di

import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.feature.player.state.PlayerViewModel
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val playerModule = module {
    single {
        AnimaDownloadStore(
            context = androidContext(),
            httpClient = get(),
            headerRegistry = get(),
            downloadDao = get(),
            preferencesStore = get(),
            applicationScope = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
        )
    }

    factory {
        Media3PlayerManager(
            context = androidContext(),
            httpClient = get(),
            loopbackHlsServer = get(),
            cronetProvider = get(),
            downloadStore = get(),
        )
    }

    viewModel {
        PlayerViewModel(
            playerManager = get(),
            addonRepository = get(),
            animeDetailService = get(),
            watchProgressRepository = get(),
            preferencesStore = get(),
            downloadStore = get(),
            applicationScope = get(),
            httpClient = get(),
        )
    }
}
