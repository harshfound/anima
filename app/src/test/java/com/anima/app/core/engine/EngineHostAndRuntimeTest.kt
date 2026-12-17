package com.anima.app.core.engine

import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengePrompt
import com.anima.app.core.network.CfChallengeResult
import com.anima.app.core.network.CfChallengeSolver
import com.anima.app.core.network.DomainCookieJar
import com.anima.app.core.network.NoOpCfChallengeSolver
import com.anima.app.core.network.SsrfGuard
import com.anima.app.core.network.StreamHeaderRegistry
import com.anima.app.core.network.WebViewChallengeOptions

import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamQueryCategory
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class EngineHostAndRuntimeTest {
    private lateinit var tempDir: File
    private lateinit var server: MockWebServer
    private lateinit var assetsDir: File
    private lateinit var runtime: AddonRuntime
    private lateinit var bytecodeCache: BytecodeCache
    private lateinit var cancelTokens: CancelTokenRegistry
    private lateinit var mirrorManager: MirrorRegistryManager

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("engine_runtime_test").toFile()
        assetsDir = File("src/main/assets/addons").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/addons")
        server = MockWebServer()
        server.start()
        bytecodeCache = BytecodeCache(File(tempDir, "bc"))
        cancelTokens = CancelTokenRegistry()
    }

    @After
    fun tearDown() {
        if (this::runtime.isInitialized) runtime.closeAll()
        server.shutdown()
        tempDir.deleteRecursively()
    }

    private fun buildRuntime(
        mirrorsOverrideJson: String? = null,
        maxWarmVms: Int = AddonRuntime.DEFAULT_MAX_WARM_VMS,
        cfSolver: CfChallengeSolver = NoOpCfChallengeSolver,
    ): AddonRuntime {
        val bundledCopy = File(tempDir, "bundled_${System.nanoTime()}").apply { mkdirs() }
        assetsDir.listFiles()?.forEach { f ->
            if (f.isFile) f.copyTo(File(bundledCopy, f.name), overwrite = true)
        }
        if (mirrorsOverrideJson != null) {
            File(bundledCopy, "mirrors.json").writeText(mirrorsOverrideJson)
        }

        val httpClient = AnimaHttpClient(cookieJar = DomainCookieJar()).okHttpClient
        val otaStore = InMemoryOtaMetadataStorage()
        mirrorManager = MirrorRegistryManager(
            storage = otaStore,
            httpClient = httpClient,
            bundledAssetSource = DirectoryBundledAddonAssetSource(bundledCopy),
            json = json,
        )
        val ssrfGuard = SsrfGuard(allowLoopbackForTesting = true)
        return AddonRuntime(
            httpClient = httpClient,
            bytecodeCache = bytecodeCache,
            ssrfGuard = ssrfGuard,
            json = json,
            maxWarmVms = maxWarmVms,
            cancelTokenRegistry = cancelTokens,
            httpExecutor = AnimaCronetHttpExecutor(
                baseHttpClient = httpClient,
                ssrfGuard = ssrfGuard,
                cancelTokenRegistry = cancelTokens,
            ),
            swrCacheStore = SwrCacheStore(InMemorySwrCacheStorage()),
            mirrorRegistryManager = mirrorManager,
            cfChallengeSolver = cfSolver,
        ).also { runtime = it }
    }

    @Test
    fun ssrfGuardBlocksInternalAndAllowsPublic() {
        val guard = SsrfGuard(
            allowLoopbackForTesting = false,
            dnsResolver = { host ->
                when (host) {
                    "api.ani.zip" -> listOf(InetAddress.getByName("104.21.10.20"))
                    else -> listOf(InetAddress.getByName("127.0.0.1"))
                }
            },
        )
        assertEquals("https://api.ani.zip/mappings", guard.validateUrl("https://api.ani.zip/mappings").toString())
        assertTrue(runCatching { guard.validateUrl("http://127.0.0.1:8080/test") }.isFailure)
        assertTrue(runCatching { guard.validateUrl("http://169.254.169.254/latest/meta-data/") }.isFailure)
        assertTrue(runCatching { guard.validateUrl("file:///etc/passwd") }.isFailure)
    }

    @Test
    fun animaHostV110CryptoCompressHtmlAndExactHttpHeadersWorkInQuickJs() = runTest {
        val rt = buildRuntime()
        mirrorManager.preload()

        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", server.url("/next").toString())
                .addHeader("Set-Cookie", "s1=one; Path=/")
                .addHeader("Set-Cookie", "s2=two; Path=/"),
        )
        server.enqueue(
            MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE).setBodyDelay(5, TimeUnit.SECONDS),
        )

        val keyB64 = EngineCrypto.base64Encode("0123456789abcdef0123456789abcdef".encodeToByteArray())
        val ivB64 = EngineCrypto.base64Encode("123456789012".encodeToByteArray())
        val plainB64 = EngineCrypto.base64EncodeUtf8("""{"sealed":true}""")
        val urlRedir = server.url("/redir").toString()
        val urlSlow = server.url("/slow").toString()
        cancelTokens.cancel("cancel-499")

        val script = """
            const enc = await AnimaHost.crypto.aesEncryptBase64("$plainB64", "$keyB64", "$ivB64", "AES-GCM");
            const dec = await AnimaHost.crypto.aesDecryptUtf8(enc, "$keyB64", "$ivB64", "AES-GCM");
            const hkdf = await AnimaHost.crypto.hkdfSha256Base64("$keyB64", "", "gotaku-test", 32);
            const r1 = await AnimaHost.http.request("$urlRedir", { followRedirects: false, headers: { "X-Custom": "1" } });
            const rCancel = await AnimaHost.http.request("$urlRedir", { cancelToken: "cancel-499" });
            const rTimeout = await AnimaHost.http.request("$urlSlow", { timeoutMs: 500 });
            __animaReturn(JSON.stringify({ dec, hkdfLen: hkdf.length, r1, rCancel, rTimeout }));
        """.trimIndent()

        val raw = rt.evaluateRaw("probe", script, asModule = true)!!
        val obj = Json.parseToJsonElement(raw).jsonObject
        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Referer"))
        assertNull(recorded.getHeader("Origin"))
        assertEquals("1", recorded.getHeader("X-Custom"))

        assertEquals("""{"sealed":true}""", obj["dec"]!!.jsonPrimitive.content)
        assertTrue(obj["hkdfLen"]!!.jsonPrimitive.int > 0)
        assertEquals(302, obj["r1"]!!.jsonObject["status"]!!.jsonPrimitive.int)
        assertTrue(obj["r1"]!!.jsonObject["headers"]!!.jsonObject["set-cookie"]!!.jsonPrimitive.content.contains("\n"))
        assertEquals(499, obj["rCancel"]!!.jsonObject["status"]!!.jsonPrimitive.int)
        assertEquals(504, obj["rTimeout"]!!.jsonObject["status"]!!.jsonPrimitive.int)
    }

    @Test
    fun allSixBundledCoreBundlesBootVerifyShaAndRespectBounded4WarmVmLruPool() = runTest {
        val manifest = json.decodeFromString(AddonManifest.serializer(), File(assetsDir, "manifest.json").readText())
        assertEquals(1, manifest.schemaVersion)
        assertEquals(1, manifest.minHostApi)
        assertEquals(6, manifest.addons.size)
        assertTrue(manifest.addons.all { it.isBuiltinCore })
        assertTrue(manifest.resourceIndex[AddonResource.SKIP]?.contains("aniskip") == true)
        assertTrue(manifest.resourceIndex[AddonResource.SUBTITLES]?.contains("opensubtitles") == true)
        assertTrue(manifest.resourceIndex[AddonResource.STREAMS].isNullOrEmpty())

        val rt = buildRuntime(maxWarmVms = 4)
        mirrorManager.preload()

        for (addon in manifest.addons) {
            val file = File(assetsDir, "${addon.id}.mjs")
            assertTrue("Missing bundle ${addon.id}.mjs", file.isFile)
            val source = file.readText()
            assertEquals("SHA-256 mismatch for ${addon.id}", addon.sha256.lowercase(), EngineCrypto.sha256Hex(source).lowercase())

            val logoFile = File(assetsDir, "logos/${addon.id}.png")
            assertTrue("Missing bundled logo for ${addon.id}", logoFile.isFile)

            val settings = rt.getSettingsSchema(addon.id, source)
            assertNotNull(settings)
            assertNotNull("Expected bytecode cached for ${addon.id}", bytecodeCache.get(addon.id, addon.sha256))
            assertTrue("LRU pool must never exceed 4 warm VMs (got ${rt.warmSessionCount()})", rt.warmSessionCount() <= 4)
        }
        assertEquals(4, rt.warmSessionCount())
    }

    @Test
    fun addonRepositoryResolvesPlaybackProgressivelyAcrossExternalStreamAniSkipAndOpenSubtitlesAndLogos() = runTest {
        val baseUrl = server.url("").toString().trimEnd('/')
        val mirrorsJson = """
            {
              "schemaVersion": 1,
              "updatedAt": "2026-12-14",
              "ttlSeconds": 3600,
              "services": {
                "aniskip": { "primary": "$baseUrl/aniskip", "fallbacks": [] },
                "opensubtitles": { "primary": "$baseUrl/opensub", "fallbacks": [] }
              }
            }
        """.trimIndent()

        val bundledCopy = File(tempDir, "repo_bundled").apply { mkdirs() }
        assetsDir.listFiles()?.forEach { f ->
            if (f.isFile) f.copyTo(File(bundledCopy, f.name), overwrite = true)
        }
        File(bundledCopy, "logos").mkdirs()
        File(assetsDir, "logos").listFiles()?.forEach { f ->
            f.copyTo(File(bundledCopy, "logos/${f.name}"), overwrite = true)
        }
        File(bundledCopy, "mirrors.json").writeText(mirrorsJson)

        val externalStreamBundle = """
            export default {
              apiVersion: 1,
              id: "ext_demo",
              name: "External Demo",
              version: "1.0.0",
              resources: ["streams"],
              idPrefixes: ["anilist:"],
              async resolveStreams(req) {
                const res = {
                  addonId: "ext_demo",
                  url: "https://hls.krussdomi.com/op/1/master.m3u8",
                  format: "hls",
                  quality: "1080p",
                  server: "Cat",
                  category: "sub",
                  presentation: "softsub",
                  headers: { "Origin": "https://krussdomi.com" }
                };
                if (req.sink && req.sink.emit) {
                  req.sink.emit({ type: "source", source: res });
                }
                return { data: { sources: [res], subtitles: [], skipMarkers: [] }, diagnostics: [], elapsedMs: 1 };
              }
            };
        """.trimIndent()
        val extSha = EngineCrypto.sha256Hex(externalStreamBundle)

        val seenPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                seenPaths.add(p)
                return when {
                    p == "/ext/ext_demo.mjs" -> MockResponse().setResponseCode(200).setBody(externalStreamBundle)
                    p.startsWith("/aniskip") -> MockResponse().setResponseCode(200).setBody(
                        """{"found":true,"results":[{"skipType":"op","interval":{"startTime":12.0,"endTime":102.0},"episodeLength":1440}]}""",
                    )
                    p.startsWith("/opensub") -> MockResponse().setResponseCode(200).setBody(
                        """{"subtitles":[{"id":"os-1","url":"https://subs.example/op1.srt","lang":"eng"}]}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val httpClient = AnimaHttpClient(cookieJar = DomainCookieJar()).okHttpClient
        val otaStore = InMemoryOtaMetadataStorage()
        val assetSource = DirectoryBundledAddonAssetSource(bundledCopy)
        val mirrorMgr = MirrorRegistryManager(otaStore, httpClient, assetSource, json)
        val ssrfGuard = SsrfGuard(allowLoopbackForTesting = true)
        val rt = AddonRuntime(
            httpClient = httpClient,
            bytecodeCache = bytecodeCache,
            ssrfGuard = ssrfGuard,
            json = json,
            cancelTokenRegistry = cancelTokens,
            httpExecutor = AnimaCronetHttpExecutor(httpClient, ssrfGuard, cancelTokenRegistry = cancelTokens),
            swrCacheStore = SwrCacheStore(InMemorySwrCacheStorage()),
            mirrorRegistryManager = mirrorMgr,
            cfChallengeSolver = object : CfChallengeSolver {
                override val available = true
                override val activePrompt = kotlinx.coroutines.flow.MutableStateFlow<CfChallengePrompt?>(null)
                override suspend fun solve(url: String, options: WebViewChallengeOptions) = CfChallengeResult(
                    solved = true, status = 200, url = url, cookieHeader = "cf_clearance=ok", cookies = mapOf("cf_clearance" to "ok"), userAgent = "Mozilla/5.0",
                )
            },
        )
        runtime = rt
        val otaMgr = OtaUpdateManager(
            addonsRootDir = File(tempDir, "repo_addons"),
            httpClient = httpClient,
            storage = otaStore,
            bytecodeCache = bytecodeCache,
            json = json,
            bundledAssetSource = assetSource,
            ssrfGuard = ssrfGuard,
        )
        val headerRegistry = StreamHeaderRegistry()
        val prefsProvider = EnginePreferencesProvider { EngineRuntimePreferences() }
        val repo = AddonRepository(otaMgr, mirrorMgr, rt, prefsProvider, headerRegistry)
        repo.ensureReady()

        // Install an external stream addon into the clean core-only runtime
        val installStatus = repo.installExternalAddon(
            repoUrl = "$baseUrl/manifest.json",
            entry = ManifestAddon(
                id = "ext_demo",
                name = "External Demo",
                version = "1.0.0",
                resources = listOf(AddonResource.STREAMS),
                idPrefixes = listOf("anilist:"),
                apiVersion = 1,
                sha256 = extSha,
                url = "$baseUrl/ext/ext_demo.mjs",
            ),
        )
        assertTrue(installStatus is AddonUpdateStatus.Updated)

        // Logo asset resolution prefers local file:///android_asset/addons/logos/<id>.png
        val anilistManifest = repo.getManifest()!!.addons.first { it.id == "anilist" }
        assertEquals("file:///android_asset/addons/logos/anilist.png", repo.resolveAddonLogoModel("anilist", anilistManifest))

        // Progressive playback across external stream addon + core aniskip + core opensubtitles
        val events = repo.resolvePlaybackProgressive(
            anime = AnimeIdentity(
                id = "anilist:21",
                ids = CanonicalIds(primary = "anilist:21", anilist = 21, mal = 21, imdb = "tt0388629"),
                title = "One Piece",
                format = AnimeFormat.TV,
                year = 1999,
            ),
            episode = EpisodeRef(number = 1, seasonNumber = 1, seasonEpisodeNumber = 1),
            category = StreamQueryCategory.SUB,
        ).toList()

        val sources = events.filterIsInstance<ProgressiveEvent.Source>().map { it.source }
        val skips = events.filterIsInstance<ProgressiveEvent.Skip>().map { it.marker }
        val subtitles = events.filterIsInstance<ProgressiveEvent.Subtitle>().map { it.subtitle }

        assertEquals("Events=$events Paths=$seenPaths", 1, sources.size)
        assertEquals(StreamPresentation.SOFTSUB, sources.first().presentation)
        assertFalse(headerRegistry.resolve(sources.first().url).containsKey("Referer"))
        assertEquals("https://krussdomi.com", headerRegistry.resolve(sources.first().url)["Origin"])
        assertEquals("Events=$events Paths=$seenPaths", 1, skips.size)
        assertEquals(12.0, skips.first().startSeconds, 0.01)
        assertTrue(subtitles.any { it.isExternal })
    }

    @Test
    fun concurrentPoolNeverEvictsInFlightSessionsAndTrimsIdleBackToCap() = runTest {
        val baseUrl = server.url("").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse()
                    .setBodyDelay(250, TimeUnit.MILLISECONDS)
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"path":"${request.path}"}""")
        }

        runtime = buildRuntime(maxWarmVms = 4)
        val outputs = coroutineScope {
            (1..8).map { idx ->
                val bundle = """
                    export default {
                      apiVersion: 1,
                      id: "conc_$idx",
                      name: "Concurrent $idx",
                      version: "1.0.0",
                      resources: ["meta"],
                      idPrefixes: ["*"],
                      async getMeta() {
                        const r = await AnimaHost.http.request("$baseUrl/p/$idx");
                        return { data: { id: "anilist:$idx", ids: { primary: "anilist:$idx" }, title: "T$idx", titles: { primary: "T$idx" }, format: "TV", status: "FINISHED" }, diagnostics: [], elapsedMs: r.elapsedMs };
                      }
                    };
                """.trimIndent()
                async {
                    runtime.getMeta("conc_$idx", bundle, "anilist:$idx", CanonicalIds(primary = "anilist:$idx"))
                }
            }.awaitAll()
        }

        assertEquals(8, outputs.size)
        outputs.forEachIndexed { i, env ->
            assertEquals("Expected concurrent addon ${i + 1} to complete without mid-flight eviction", "T${i + 1}", env.data?.title)
        }
        assertTrue("Idle QuickJS sessions should trim back to cap <= 4 (got ${runtime.warmSessionCount()})", runtime.warmSessionCount() <= 4)
    }
}
