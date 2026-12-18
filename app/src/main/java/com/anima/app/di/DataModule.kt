package com.anima.app.di

import com.anima.app.core.data.AnimaDatabase
import com.anima.app.core.data.AnimeDetailService
import com.anima.app.core.data.AnimeDetailSupport
import com.anima.app.core.data.AnimePlaybackPrefsDao
import com.anima.app.core.data.ArtworkCacheDao
import com.anima.app.core.data.BackupRepository
import com.anima.app.core.data.CatalogCacheDao
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.CatalogSearchService
import com.anima.app.core.data.DownloadDao
import com.anima.app.core.data.DubInfoRepository
import com.anima.app.core.data.EngineCacheDao
import com.anima.app.core.data.EngineCacheRoomStorage
import com.anima.app.core.data.EpisodeGuideMerger
import com.anima.app.core.data.HdArtworkResolver
import com.anima.app.core.data.HomeCatalogService
import com.anima.app.core.data.ProviderMappingDao
import com.anima.app.core.data.SeedCardCache
import com.anima.app.core.data.WatchHistoryDao
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.data.WatchlistDao
import com.anima.app.core.datastore.DataStoreOtaStateStore
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.EnginePreferencesProvider
import com.anima.app.core.engine.OtaMetadataStorage
import com.anima.app.core.engine.SwrCacheStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module

val dataModule = module {
    single { AnimaDatabase.create(androidContext()) }

    single<WatchHistoryDao> { get<AnimaDatabase>().watchHistoryDao() }
    single<WatchlistDao> { get<AnimaDatabase>().watchlistDao() }
    single<AnimePlaybackPrefsDao> { get<AnimaDatabase>().animePlaybackPrefsDao() }
    single<CatalogCacheDao> { get<AnimaDatabase>().catalogCacheDao() }
    single<ProviderMappingDao> { get<AnimaDatabase>().providerMappingDao() }
    single<EngineCacheDao> { get<AnimaDatabase>().engineCacheDao() }
    single<DownloadDao> { get<AnimaDatabase>().downloadDao() }
    single<ArtworkCacheDao> { get<AnimaDatabase>().artworkCacheDao() }

    single<SwrCacheStorage> { EngineCacheRoomStorage(engineCacheDao = get()) }

    single {
        UserPreferencesStore(
            context = androidContext(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
        )
    } bind EnginePreferencesProvider::class

    single {
        DataStoreOtaStateStore(
            context = androidContext(),
            json = getOrNull<Json>() ?: DataStoreOtaStateStore.DefaultJson,
        )
    } bind OtaMetadataStorage::class

    single { EpisodeGuideMerger() }
    single { SeedCardCache() }

    single {
        HdArtworkResolver(
            addonRepository = get(),
            artworkCacheDao = get(),
            httpClient = get(),
            preferencesStore = get(),
        )
    }

    single {
        DubInfoRepository(
            httpClient = get(),
            catalogCacheDao = get(),
            preferencesStore = get(),
            ssrfGuard = get(),
        )
    }

    single {
        BackupRepository(
            preferencesStore = get(),
            watchHistoryDao = get(),
            watchlistDao = get(),
            catalogCacheDao = get(),
            engineCacheDao = get(),
            artworkCacheDao = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
        )
    }

    single {
        AnimeDetailSupport(
            addonRepository = get(),
            catalogCacheDao = get(),
            watchlistDao = get(),
            hdArtworkResolver = get(),
            dubInfoRepository = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
            ioDispatcher = Dispatchers.IO,
            clockMs = System::currentTimeMillis,
        )
    }

    single {
        HomeCatalogService(
            addonRepository = get(),
            catalogCacheDao = get(),
            userPreferencesStore = get(),
            seedCardCache = get(),
            hdArtworkResolver = get(),
            dubInfoRepository = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
            ioDispatcher = Dispatchers.IO,
            clockMs = System::currentTimeMillis,
        )
    }

    single {
        CatalogSearchService(
            addonRepository = get(),
            catalogCacheDao = get(),
            userPreferencesStore = get(),
            seedCardCache = get(),
            dubInfoRepository = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
            ioDispatcher = Dispatchers.IO,
            clockMs = System::currentTimeMillis,
        )
    }

    single {
        AnimeDetailService(
            addonRepository = get(),
            watchHistoryDao = get(),
            catalogCacheDao = get(),
            episodeGuideMerger = get(),
            dubInfoRepository = get(),
            seedCardCache = get(),
            support = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
            ioDispatcher = Dispatchers.IO,
            clockMs = System::currentTimeMillis,
        )
    }

    single {
        WatchProgressRepository(
            watchHistoryDao = get(),
            watchlistDao = get(),
            playbackPrefsDao = get(),
            providerMappingDao = get(),
            clockMs = System::currentTimeMillis,
        )
    }

    single {
        CatalogRepository(
            watchHistoryDao = get(),
            catalogCacheDao = get(),
            seedCardCache = get(),
            watchProgressRepository = get(),
            hdArtworkResolver = get(),
            dubInfoRepository = get(),
            json = getOrNull<Json>() ?: UserPreferencesStore.DefaultJson,
        )
    }
}
