package com.anima.app.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.anima.app.core.datastore.DataStoreOtaStateStore
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.engine.AddonRuntime
import com.anima.app.core.engine.BytecodeCache
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.engine.DirectoryBundledAddonAssetSource
import com.anima.app.core.network.DomainCookieJar
import com.anima.app.core.engine.InMemoryOtaMetadataStorage
import com.anima.app.core.engine.EngineRuntimePreferences
import com.anima.app.core.engine.MirrorRegistryManager
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.NoOpCfChallengeSolver
import com.anima.app.core.engine.OtaUpdateManager
import com.anima.app.core.network.SsrfGuard
import com.anima.app.core.network.StreamHeaderRegistry
import com.anima.app.core.engine.SwrCacheRecord
import com.anima.app.core.engine.SwrCacheStore
import com.anima.app.core.model.AddonInstallState
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.HomeFeeds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class CatalogRepositoryAndStorageTest {
    private lateinit var tempDir: File
    private lateinit var server: MockWebServer
    private lateinit var runtime: AddonRuntime
    private lateinit var assetsDir: File

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("anima_core_data_test").toFile()
        assetsDir = File("src/main/assets/addons").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/addons")
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        if (this::runtime.isInitialized) runtime.closeAll()
        server.shutdown()
        tempDir.deleteRecursively()
    }

    private fun createUserPreferencesStore(name: String): UserPreferencesStore {
        val ds = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + Job()),
            produceFile = { File(tempDir, "$name.preferences_pb") },
        )
        return UserPreferencesStore(ds, json)
    }

    private fun createOtaStateStore(name: String): DataStoreOtaStateStore {
        val ds = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + Job()),
            produceFile = { File(tempDir, "$name.preferences_pb") },
        )
        return DataStoreOtaStateStore(ds, json)
    }

    private fun buildAddonRepository(
        prefsStore: UserPreferencesStore,
        engineCacheDao: FakeEngineCacheDao = FakeEngineCacheDao(),
    ): AddonRepository {
        val baseUrl = server.url("").toString().trimEnd('/')
        val bundledCopy = File(tempDir, "bundled_${System.nanoTime()}").apply { mkdirs() }
        assetsDir.listFiles()?.forEach { f ->
            if (f.isFile) f.copyTo(File(bundledCopy, f.name), overwrite = true)
        }
        val mirrorsJson = """
            {
              "schemaVersion": 1,
              "updatedAt": "2026-12-14",
              "ttlSeconds": 3600,
              "services": {
                "anilist": { "primary": "$baseUrl/anilist", "fallbacks": [] },
                "anizip": { "primary": "$baseUrl/anizip", "fallbacks": [] },
                "arm": { "primary": "$baseUrl/arm", "fallbacks": [] },
                "kitsu": { "primary": "$baseUrl/kitsu", "fallbacks": [] },
                "animefiller": { "primary": "$baseUrl/animefiller", "fallbacks": [] },
                "animefillerlist": { "primary": "$baseUrl/animefillerlist", "fallbacks": [] }
              }
            }
        """.trimIndent()
        File(bundledCopy, "mirrors.json").writeText(mirrorsJson)

        val httpClient = AnimaHttpClient(cookieJar = DomainCookieJar()).okHttpClient
        val otaStorage = InMemoryOtaMetadataStorage()
        val assetSource = DirectoryBundledAddonAssetSource(bundledCopy)
        val mirrorManager = MirrorRegistryManager(otaStorage, httpClient, assetSource, json)
        val bytecodeCache = BytecodeCache(File(tempDir, "bc"))
        val cancelTokens = CancelTokenRegistry()
        val ssrfGuard = SsrfGuard(allowLoopbackForTesting = true)

        runtime = AddonRuntime(
            httpClient = httpClient,
            bytecodeCache = bytecodeCache,
            ssrfGuard = ssrfGuard,
            json = json,
            cancelTokenRegistry = cancelTokens,
            httpExecutor = AnimaCronetHttpExecutor(
                baseHttpClient = httpClient,
                ssrfGuard = ssrfGuard,
                cancelTokenRegistry = cancelTokens,
            ),
            swrCacheStore = SwrCacheStore(EngineCacheRoomStorage(engineCacheDao)),
            mirrorRegistryManager = mirrorManager,
            cfChallengeSolver = NoOpCfChallengeSolver,
        )
        val otaManager = OtaUpdateManager(
            addonsRootDir = File(tempDir, "ota_addons"),
            httpClient = httpClient,
            storage = otaStorage,
            bytecodeCache = bytecodeCache,
            json = json,
            bundledAssetSource = assetSource,
        )
        return AddonRepository(
            otaUpdateManager = otaManager,
            mirrorRegistryManager = mirrorManager,
            addonRuntime = runtime,
            preferencesProvider = prefsStore,
            headerRegistry = StreamHeaderRegistry(),
        )
    }

    private data class TestCatalogServices(
        val seedCardCache: SeedCardCache,
        val homeCatalogService: HomeCatalogService,
        val animeDetailService: AnimeDetailService,
        val watchProgressRepository: WatchProgressRepository,
        val catalogRepository: CatalogRepository,
    )

    private fun buildServices(
        addonRepo: AddonRepository,
        prefsStore: UserPreferencesStore,
        catalogCacheDao: CatalogCacheDao = FakeCatalogCacheDao(),
        watchHistoryDao: WatchHistoryDao = FakeWatchHistoryDao(),
        watchlistDao: WatchlistDao = FakeWatchlistDao(),
        playbackPrefsDao: AnimePlaybackPrefsDao = FakeAnimePlaybackPrefsDao(),
        clockMs: () -> Long = System::currentTimeMillis,
    ): TestCatalogServices {
        val seedCardCache = SeedCardCache()
        val detailSupport = AnimeDetailSupport(
            addonRepository = addonRepo,
            catalogCacheDao = catalogCacheDao,
            watchlistDao = watchlistDao,
            hdArtworkResolver = null,
            dubInfoRepository = null,
            json = json,
            ioDispatcher = Dispatchers.IO,
            clockMs = clockMs,
        )
        val homeCatalogService = HomeCatalogService(
            addonRepository = addonRepo,
            catalogCacheDao = catalogCacheDao,
            userPreferencesStore = prefsStore,
            seedCardCache = seedCardCache,
            hdArtworkResolver = null,
            dubInfoRepository = null,
            json = json,
            ioDispatcher = Dispatchers.IO,
            clockMs = clockMs,
        )
        val animeDetailService = AnimeDetailService(
            addonRepository = addonRepo,
            watchHistoryDao = watchHistoryDao,
            catalogCacheDao = catalogCacheDao,
            episodeGuideMerger = EpisodeGuideMerger(),
            dubInfoRepository = null,
            seedCardCache = seedCardCache,
            support = detailSupport,
            json = json,
            ioDispatcher = Dispatchers.IO,
            clockMs = clockMs,
        )
        val watchProgressRepository = WatchProgressRepository(
            watchHistoryDao = watchHistoryDao,
            watchlistDao = watchlistDao,
            playbackPrefsDao = playbackPrefsDao,
            providerMappingDao = FakeProviderMappingDao(),
            clockMs = clockMs,
        )
        val catalogRepository = CatalogRepository(
            watchHistoryDao = watchHistoryDao,
            catalogCacheDao = catalogCacheDao,
            seedCardCache = seedCardCache,
            watchProgressRepository = watchProgressRepository,
            json = json,
            clockMs = clockMs,
        )
        return TestCatalogServices(
            seedCardCache = seedCardCache,
            homeCatalogService = homeCatalogService,
            animeDetailService = animeDetailService,
            watchProgressRepository = watchProgressRepository,
            catalogRepository = catalogRepository,
        )
    }

    @Test
    fun observeHomeFeedsEmitsRoomSwrCacheImmediatelyBeforeRevalidatingViaAniListBatch() = runTest {
        val prefsStore = createUserPreferencesStore("prefs_swr")
        val catalogCacheDao = FakeCatalogCacheDao()
        val cachedHome = HomeFeeds(
            heroSpotlight = listOf(
                AnimeCard(
                    id = "anilist:1",
                    ids = CanonicalIds(primary = "anilist:1", anilist = 1),
                    title = "Cached Spotlight",
                    format = AnimeFormat.TV,
                ),
            ),
            trending = listOf(
                AnimeCard(
                    id = "anilist:1",
                    ids = CanonicalIds(primary = "anilist:1", anilist = 1),
                    title = "Cached Trending",
                ),
            ),
            fetchedAtEpochMs = 1_000L,
        )
        CatalogCacheHelper.writeHomeFeeds(
            dao = catalogCacheDao,
            json = json,
            includeAdult = false,
            feeds = cachedHome,
            fetchedAtEpochMs = 1_000L,
        )

        val graphQlCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.path == "/anilist") {
                    graphQlCalls.incrementAndGet()
                    MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "data": {
                            "c0": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 154587, "idMal": 52991, "title": { "romaji": "Sousou no Frieren", "english": "Frieren" }, "format": "TV", "averageScore": 91, "bannerImage": "https://img.example/frieren_banner.jpg" }
                            ] },
                            "c1": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 1001, "title": { "english": "Seasonal Hit" }, "format": "TV", "averageScore": 82 }
                            ] },
                            "c2": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 1002, "title": { "english": "Popular Hit" }, "format": "TV" }
                            ] },
                            "c3": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 1003, "title": { "english": "Great Movie" }, "format": "MOVIE" }
                            ] },
                            "c4": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 1004, "title": { "english": "Top Rated" }, "format": "TV" }
                            ] },
                            "c5": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 1005, "title": { "english": "Upcoming Show" }, "format": "TV" }
                            ] }
                          }
                        }
                        """.trimIndent(),
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }

        val addonRepo = buildAddonRepository(prefsStore)
        addonRepo.ensureReady()
        val services = buildServices(
            addonRepo = addonRepo,
            prefsStore = prefsStore,
            catalogCacheDao = catalogCacheDao,
        )

        val emissions = services.homeCatalogService.observeHomeFeeds(forceRefresh = true).toList()

        assertTrue("Expected SWR cache + fresh emissions, got $emissions", emissions.size >= 2)
        val first = emissions.first()
        assertTrue(first.isFromCache)
        assertTrue(first.isRefreshing)
        assertEquals("Cached Trending", first.data?.trending?.first()?.title)

        val final = emissions.last()
        assertFalse(final.isFromCache)
        assertFalse(final.isRefreshing)
        assertEquals(1, graphQlCalls.get())
        assertEquals("Frieren", final.data?.trending?.first()?.title)
        assertEquals("Seasonal Hit", final.data?.seasonal?.first()?.title)
        assertEquals("Popular Hit", final.data?.popular?.first()?.title)
        assertEquals("Great Movie", final.data?.movies?.first()?.title)
        assertEquals("Top Rated", final.data?.topRated?.first()?.title)
        assertEquals("Upcoming Show", final.data?.upcoming?.first()?.title)
        assertTrue(final.data?.heroSpotlight?.isNotEmpty() == true)
    }

    @Test
    fun composeAnimeDetailHydratesMetahubLogoAndAppliesAdditiveAnimeFillerOverlay() = runTest {
        val prefsStore = createUserPreferencesStore("prefs_detail")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/anizip/mappings") -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "mappings": {
                            "anilist_id": 154587,
                            "mal_id": 52991,
                            "kitsu_id": 46474,
                            "imdb_id": "tt22248376",
                            "type": "TV"
                          },
                          "episodes": {
                            "1": {
                              "episode": "1",
                              "absoluteEpisodeNumber": 1,
                              "title": { "en": "The Journey's End" },
                              "overview": "AniZip authentic overview",
                              "image": "https://anizip.example/ep1.jpg",
                              "runtime": 24
                            },
                            "2": {
                              "episode": "2",
                              "absoluteEpisodeNumber": 2,
                              "title": { "en": "It Didn't Have to Be Magic..." },
                              "overview": "AniZip authentic overview 2",
                              "image": "https://anizip.example/ep2.jpg",
                              "runtime": 24
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                    p == "/anilist" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "data": {
                            "Media": {
                              "id": 154587,
                              "idMal": 52991,
                              "title": { "romaji": "Sousou no Frieren", "english": "Frieren: Beyond Journey's End" },
                              "format": "TV",
                              "status": "FINISHED",
                              "episodes": 28,
                              "duration": 24,
                              "averageScore": 91,
                              "genres": ["Adventure", "Drama", "Fantasy"]
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                    p.startsWith("/animefiller/api/anime/filler") -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "episodes": [
                            { "number": 1, "type": "canon", "title": "OVERWRITE_ATTEMPT" },
                            { "number": 2, "type": "filler", "title": "ANOTHER_OVERWRITE_ATTEMPT" }
                          ]
                        }
                        """.trimIndent(),
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val addonRepo = buildAddonRepository(prefsStore)
        addonRepo.ensureReady()
        val services = buildServices(addonRepo = addonRepo, prefsStore = prefsStore)

        val detail = services.animeDetailService.composeAnimeDetail("anilist:154587")
        assertNotNull(detail)
        detail!!

        // Step 3: Metahub transparent title logo hydration from reconciled IMDB ID
        assertEquals("tt22248376", detail.ids.imdb)
        assertEquals(
            "https://images.metahub.space/logo/medium/tt22248376/img",
            detail.meta.logoUrl,
        )
        assertEquals("anilist:154587", detail.identity.id)

        // Step 4: Additive animefiller overlay preserves AniZip titles, thumbnails, and synopses
        assertEquals(2, detail.episodeGuide.totalRegular)
        val ep1 = detail.episodeGuide.regularEpisodes[0]
        assertEquals("The Journey's End", ep1.title)
        assertEquals("https://anizip.example/ep1.jpg", ep1.thumbnail)
        assertEquals("AniZip authentic overview", ep1.synopsis)
        assertFalse(ep1.isFiller)

        val ep2 = detail.episodeGuide.regularEpisodes[1]
        assertEquals("It Didn't Have to Be Magic...", ep2.title)
        assertEquals("https://anizip.example/ep2.jpg", ep2.thumbnail)
        assertTrue(ep2.isFiller)
    }

    @Test
    fun metahubLogoHelperDoesNotOverwriteExistingLogoOrInvalidImdb() {
        val withExistingLogo = AnimeMeta(
            id = "anilist:1",
            ids = CanonicalIds(primary = "anilist:1", anilist = 1, imdb = "tt123456"),
            title = "Test",
            logoUrl = "https://cdn.example/custom-logo.png",
        )
        assertEquals(
            "https://cdn.example/custom-logo.png",
            CanonicalIdHelper.enrichWithMetahubLogo(withExistingLogo).logoUrl,
        )

        val withoutValidImdb = AnimeMeta(
            id = "anilist:2",
            ids = CanonicalIds(primary = "anilist:2", anilist = 2, imdb = "not-an-imdb"),
            title = "Test 2",
        )
        assertNull(CanonicalIdHelper.enrichWithMetahubLogo(withoutValidImdb).logoUrl)
    }

    @Test
    fun userPreferencesOtaStatePlaybackPrefsAndRoomSwrStoragePersistCorrectly() = runTest {
        val prefsStore = createUserPreferencesStore("prefs_roundtrip")
        val initial = prefsStore.current()
        assertEquals(AudioCategory.SUB, initial.preferredCategory)
        assertEquals("1080p", initial.preferredQuality)
        assertEquals("en", initial.preferredSubtitleLang)
        assertEquals(17f, initial.subtitleFontSizeSp, 0.01f)
        assertTrue(initial.autoSkipIntro)
        assertFalse(initial.autoSkipOutro)
        assertTrue(initial.autoPlayNext)
        assertTrue(initial.preferLibassSubtitles)
        assertFalse(initial.showAdultContent)

        prefsStore.setPreferredCategory(AudioCategory.DUB)
        prefsStore.setPreferredSubtitleLang("ja")
        prefsStore.setSubtitleFontSizeSp(21f)
        prefsStore.setShowAdultContent(true)
        prefsStore.setAddonEnabled("test.provider", false)

        val updated = prefsStore.current()
        assertEquals(AudioCategory.DUB, updated.preferredCategory)
        assertEquals("ja", updated.preferredSubtitleLang)
        assertEquals(21f, updated.subtitleFontSizeSp, 0.01f)
        assertTrue(updated.showAdultContent)
        assertTrue("test.provider" in updated.disabledAddonIds)
        assertEquals(
            EngineRuntimePreferences.DEFAULT_OTA_MANIFEST_URL,
            prefsStore.currentRuntimePreferences().otaManifestUrl,
        )

        val otaStore = createOtaStateStore("ota_roundtrip")
        otaStore.saveManifest("""{"version":"1.1.0"}""", etag = "\"abc\"", syncedAtEpochMs = 5_000L)
        otaStore.saveMirrors("""{"schemaVersion":1}""", etag = "\"m1\"", syncedAtEpochMs = 6_000L)
        otaStore.saveAddonState(AddonInstallState(addonId = "anilist", activeVersion = "1.1.0", activeSha256 = "deadbeef"))
        assertEquals("\"abc\"", otaStore.getManifestEtag())
        assertEquals("""{"version":"1.1.0"}""", otaStore.getCachedManifestJson())
        assertEquals("""{"schemaVersion":1}""", otaStore.getCachedMirrorsJson())
        assertEquals("1.1.0", otaStore.getAddonState("anilist").activeVersion)

        // Per-anime playback prefs persistence keyed by CanonicalIds
        val playbackPrefsDao = FakeAnimePlaybackPrefsDao()
        val addonRepo = buildAddonRepository(prefsStore)
        val services = buildServices(
            addonRepo = addonRepo,
            prefsStore = prefsStore,
            playbackPrefsDao = playbackPrefsDao,
            clockMs = { 42_000L },
        )

        val frierenIds = CanonicalIds(primary = "anilist:154587", anilist = 154587, mal = 52991, kitsu = 46474)
        services.watchProgressRepository.saveAnimePlaybackPrefs(
            ids = frierenIds,
            addonId = "test.provider",
            server = "edge-1",
            presentation = "softsub",
            audioLang = "jpn",
            subtitleLang = "en",
        )
        val lookedUpByMal = services.watchProgressRepository.getAnimePlaybackPrefs(
            CanonicalIds(primary = "mal:52991", mal = 52991),
        )
        assertNotNull(lookedUpByMal)
        assertEquals("test.provider", lookedUpByMal?.addonId)
        assertEquals("edge-1", lookedUpByMal?.server)
        assertEquals("softsub", lookedUpByMal?.presentation)
        assertEquals("en", lookedUpByMal?.subtitleLang)
        assertEquals("anilist:154587", services.watchProgressRepository.observeAnimePlaybackPrefs(frierenIds).first()?.primaryId)

        // Room SWR cache adapter test
        val engineCacheStorage = EngineCacheRoomStorage(FakeEngineCacheDao())
        engineCacheStorage.upsert(
            SwrCacheRecord(
                addonId = "anilist",
                cacheKey = "trending",
                value = """{"ok":true}""",
                storedAtMs = 1_000L,
                ttlMs = 2_000L,
                swrMs = 3_000L,
            ),
        )
        assertNotNull(engineCacheStorage.getEntry("anilist", "trending"))
        engineCacheStorage.pruneExpired(nowMs = 6_000L)
        assertNull(engineCacheStorage.getEntry("anilist", "trending"))
    }

    @Test
    fun heroSpotlightCuratesQualityAnimeRefreshesDailyAndSeedsDetailsSynchronously() = runTest {
        val prefsStore = createUserPreferencesStore("prefs_daily_hero")
        val catalogCacheDao = FakeCatalogCacheDao()
        val watchHistoryDao = FakeWatchHistoryDao()
        val dayMs = 86_400_000L
        var nowMs = 20_500L * dayMs

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.path == "/anilist") {
                    MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "data": {
                            "c0": { "pageInfo": { "hasNextPage": false, "total": 4 }, "media": [
                              { "id": 101, "title": { "english": "Masterpiece Show" }, "format": "TV", "status": "RELEASING", "averageScore": 91, "popularity": 200000, "coverImage": { "extraLarge": "https://img/101.jpg" }, "bannerImage": "https://img/101_b.jpg" },
                              { "id": 102, "title": { "english": "Unreleased Teaser" }, "format": "TV", "status": "NOT_YET_RELEASED", "averageScore": 95, "popularity": 300000, "coverImage": { "extraLarge": "https://img/102.jpg" } },
                              { "id": 103, "title": { "english": "Music Clip" }, "format": "MUSIC", "status": "FINISHED", "averageScore": 85, "popularity": 100000, "coverImage": { "extraLarge": "https://img/103.jpg" } },
                              { "id": 104, "title": { "english": "Weak Show" }, "format": "TV", "status": "FINISHED", "averageScore": 52, "popularity": 1000, "coverImage": { "extraLarge": "https://img/104.jpg" } }
                            ] },
                            "c1": { "pageInfo": { "hasNextPage": false, "total": 1 }, "media": [
                              { "id": 201, "title": { "english": "Great Seasonal" }, "format": "TV", "status": "RELEASING", "averageScore": 84, "popularity": 90000, "coverImage": { "extraLarge": "https://img/201.jpg" } }
                            ] },
                            "c2": { "pageInfo": { "hasNextPage": false, "total": 0 }, "media": [] },
                            "c3": { "pageInfo": { "hasNextPage": false, "total": 0 }, "media": [] },
                            "c4": { "pageInfo": { "hasNextPage": false, "total": 0 }, "media": [] },
                            "c5": { "pageInfo": { "hasNextPage": false, "total": 0 }, "media": [] }
                          }
                        }
                        """.trimIndent(),
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }

        val addonRepo = buildAddonRepository(prefsStore)
        addonRepo.ensureReady()
        val services = buildServices(
            addonRepo = addonRepo,
            prefsStore = prefsStore,
            catalogCacheDao = catalogCacheDao,
            watchHistoryDao = watchHistoryDao,
            clockMs = { nowMs },
        )

        val day1 = services.homeCatalogService.observeHomeFeeds(forceRefresh = false).toList().last().data!!
        assertEquals(20_500L, day1.heroSpotlightEpochDay)
        val spotlightIds = day1.heroSpotlight.map { it.id }
        assertTrue("anilist:101" in spotlightIds)
        assertTrue("anilist:201" in spotlightIds)
        assertFalse("anilist:102" in spotlightIds)
        assertFalse("anilist:103" in spotlightIds)

        // Synchronous SeedCardCache hit eliminates Detail frame-1 spinner flash
        val seedMeta = services.catalogRepository.findSeedMeta("anilist:101")
        assertNotNull(seedMeta)
        assertEquals("Masterpiece Show", seedMeta?.title)

        // Same day refresh preserves heroSpotlightEpochDay and same-day spotlight
        nowMs += 60 * 60 * 1000L
        val sameDay = services.homeCatalogService.observeHomeFeeds(forceRefresh = true).toList().last().data!!
        assertEquals(20_500L, sameDay.heroSpotlightEpochDay)
        assertEquals(day1.heroSpotlight.map { it.id }, sameDay.heroSpotlight.map { it.id })

        // Next day updates heroSpotlightEpochDay
        nowMs += dayMs
        val nextDay = services.homeCatalogService.observeHomeFeeds(forceRefresh = false).toList().last().data!!
        assertEquals(20_501L, nextDay.heroSpotlightEpochDay)

        // Continue watching items promote completed episode of multi-ep show to Up Next and omit finished movie
        CatalogCacheHelper.writeMeta(
            dao = catalogCacheDao,
            json = json,
            primaryId = "anilist:101",
            meta = AnimeMeta(id = "anilist:101", title = "Masterpiece Show", format = AnimeFormat.TV, status = AnimeStatus.RELEASING, episodeCount = 12, banner = "https://img/101_b.jpg"),
            fetchedAtEpochMs = nowMs,
        )
        CatalogCacheHelper.writeMeta(
            dao = catalogCacheDao,
            json = json,
            primaryId = "anilist:999",
            meta = AnimeMeta(id = "anilist:999", title = "Finished Film", format = AnimeFormat.MOVIE, status = AnimeStatus.FINISHED, episodeCount = 1),
            fetchedAtEpochMs = nowMs,
        )
        watchHistoryDao.upsert(
            WatchHistoryEntity(
                primaryId = "anilist:101",
                anilistId = 101,
                title = "Masterpiece Show",
                episodeNumber = 3,
                positionMs = 1_400_000L,
                durationMs = 1_440_000L,
                completed = true,
                updatedAtEpochMs = nowMs,
            ),
        )
        watchHistoryDao.upsert(
            WatchHistoryEntity(
                primaryId = "anilist:999",
                anilistId = 999,
                title = "Finished Film",
                episodeNumber = 1,
                positionMs = 5_000_000L,
                durationMs = 5_100_000L,
                completed = true,
                updatedAtEpochMs = nowMs - 100L,
            ),
        )
        val cwItems = services.catalogRepository.observeContinueWatchingItems().first()
        assertEquals(1, cwItems.size)
        assertEquals("anilist:101", cwItems.first().primaryId)
        assertTrue(cwItems.first().isUpNext)
        assertEquals(4, cwItems.first().targetEpisodeNumber)
        assertEquals("https://img/101_b.jpg", cwItems.first().backdropUrl)
    }
}
