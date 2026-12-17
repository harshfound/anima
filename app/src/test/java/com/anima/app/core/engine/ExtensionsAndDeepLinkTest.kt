package com.anima.app.core.engine

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.NoOpCfChallengeSolver
import com.anima.app.core.network.RepoDeepLinkParseResult
import com.anima.app.core.network.RepoDeepLinkValidator
import com.anima.app.core.network.RepoUrlValidationResult
import com.anima.app.core.network.SsrfGuard
import com.anima.app.core.network.StreamHeaderRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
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

class ExtensionsAndDeepLinkTest {
    private lateinit var tempDir: File
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("ext_deeplink_test").toFile()
        server = MockWebServer()
        server.start()
        scope = CoroutineScope(Dispatchers.IO + Job())
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun coreAddonsCanBeToggledOnOffButNeverUninstalled() = runTest {
        val bundledDir = copyBundledCoreAssets()
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            File(tempDir, "prefs.preferences_pb")
        }
        val prefsStore = UserPreferencesStore(dataStore)
        val otaStore = InMemoryOtaMetadataStorage()
        val httpClient = AnimaHttpClient().okHttpClient
        val bytecodeCache = BytecodeCache(File(tempDir, "bc"))
        val ssrfGuard = SsrfGuard(allowLoopbackForTesting = true)
        val mirrorManager = MirrorRegistryManager(otaStore, httpClient, DirectoryBundledAddonAssetSource(bundledDir), ssrfGuard = ssrfGuard)
        val cancelTokens = CancelTokenRegistry()
        val runtime = AddonRuntime(
            httpClient = httpClient,
            bytecodeCache = bytecodeCache,
            ssrfGuard = ssrfGuard,
            cancelTokenRegistry = cancelTokens,
            httpExecutor = AnimaCronetHttpExecutor(httpClient, ssrfGuard, cancelTokenRegistry = cancelTokens),
            swrCacheStore = SwrCacheStore(InMemorySwrCacheStorage()),
            mirrorRegistryManager = mirrorManager,
            cfChallengeSolver = NoOpCfChallengeSolver,
        )
        val otaManager = OtaUpdateManager(
            addonsRootDir = File(tempDir, "addons"),
            httpClient = httpClient,
            storage = otaStore,
            bytecodeCache = bytecodeCache,
            bundledAssetSource = DirectoryBundledAddonAssetSource(bundledDir),
            ssrfGuard = ssrfGuard,
        )
        val repo = AddonRepository(
            otaUpdateManager = otaManager,
            mirrorRegistryManager = mirrorManager,
            addonRuntime = runtime,
            preferencesProvider = prefsStore,
            headerRegistry = StreamHeaderRegistry(),
        )
        repo.ensureReady()

        assertTrue(repo.isCoreAddon("anilist"))
        assertTrue(repo.getEnabledAddons(AddonResource.CATALOG).any { it.id == "anilist" })

        // Core addons can be toggled OFF and back ON
        prefsStore.setAddonEnabled("anilist", false)
        assertFalse(repo.getEnabledAddons(AddonResource.CATALOG).any { it.id == "anilist" })

        prefsStore.setAddonEnabled("anilist", true)
        assertTrue(repo.getEnabledAddons(AddonResource.CATALOG).any { it.id == "anilist" })

        // Uninstalling a core addon is strictly rejected
        val uninstallResult = repo.uninstallAddon("anilist")
        assertEquals(UninstallAddonResult.RejectedCoreAddon, uninstallResult)
        assertNotNull(otaManager.readActiveBundle("anilist"))

        runtime.closeAll()
    }

    @Test
    fun externalRepoManifestInstallUpdateAndUninstallLifecycle() = runTest {
        val bundledDir = copyBundledCoreAssets()
        val baseUrl = server.url("").toString().trimEnd('/')

        val extBundleV1 = """
            export default {
              apiVersion: 1,
              id: "ext_stream",
              name: "Community Stream",
              version: "1.0.0",
              resources: ["streams"],
              idPrefixes: ["anilist:"]
            };
        """.trimIndent()
        val extBundleV2 = """
            export default {
              apiVersion: 1,
              id: "ext_stream",
              name: "Community Stream",
              version: "1.1.0",
              resources: ["streams"],
              idPrefixes: ["anilist:"]
            };
        """.trimIndent()

        var serveV2 = false
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when (p) {
                    "/repo/manifest.json" -> {
                        val ver = if (serveV2) "1.1.0" else "1.0.0"
                        val sha = EngineCrypto.sha256Hex(if (serveV2) extBundleV2 else extBundleV1)
                        val body = """
                            {
                              "schemaVersion": 1,
                              "minHostApi": 1,
                              "version": "$ver",
                              "addons": [
                                {
                                  "id": "ext_stream",
                                  "name": "Community Stream",
                                  "version": "$ver",
                                  "resources": ["streams"],
                                  "idPrefixes": ["anilist:"],
                                  "apiVersion": 1,
                                  "sha256": "$sha",
                                  "url": "$baseUrl/repo/ext_stream_$ver.mjs",
                                  "enabled": true
                                }
                              ]
                            }
                        """.trimIndent()
                        MockResponse().setResponseCode(200).setBody(body)
                    }
                    "/repo/ext_stream_1.0.0.mjs" -> MockResponse().setResponseCode(200).setBody(extBundleV1)
                    "/repo/ext_stream_1.1.0.mjs" -> MockResponse().setResponseCode(200).setBody(extBundleV2)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            File(tempDir, "ext_prefs.preferences_pb")
        }
        val prefsStore = UserPreferencesStore(dataStore)
        val otaStore = InMemoryOtaMetadataStorage()
        val httpClient = AnimaHttpClient().okHttpClient
        val bytecodeCache = BytecodeCache(File(tempDir, "ext_bc"))
        val ssrfGuard = SsrfGuard(allowLoopbackForTesting = true)
        val mirrorManager = MirrorRegistryManager(otaStore, httpClient, DirectoryBundledAddonAssetSource(bundledDir), ssrfGuard = ssrfGuard)
        val cancelTokens = CancelTokenRegistry()
        val runtime = AddonRuntime(
            httpClient = httpClient,
            bytecodeCache = bytecodeCache,
            ssrfGuard = ssrfGuard,
            cancelTokenRegistry = cancelTokens,
            httpExecutor = AnimaCronetHttpExecutor(httpClient, ssrfGuard, cancelTokenRegistry = cancelTokens),
            swrCacheStore = SwrCacheStore(InMemorySwrCacheStorage()),
            mirrorRegistryManager = mirrorManager,
            cfChallengeSolver = NoOpCfChallengeSolver,
        )
        val otaManager = OtaUpdateManager(
            addonsRootDir = File(tempDir, "ext_addons"),
            httpClient = httpClient,
            storage = otaStore,
            bytecodeCache = bytecodeCache,
            bundledAssetSource = DirectoryBundledAddonAssetSource(bundledDir),
            ssrfGuard = ssrfGuard,
        )
        val repo = AddonRepository(
            otaUpdateManager = otaManager,
            mirrorRegistryManager = mirrorManager,
            addonRuntime = runtime,
            preferencesProvider = prefsStore,
            headerRegistry = StreamHeaderRegistry(),
        )
        repo.ensureReady()

        // Initially 0 stream addons exist (DMCA-safe shell)
        assertTrue(repo.getEnabledAddons(AddonResource.STREAMS).isEmpty())

        // Fetch external repo manifest — does NOT force-install until user taps Install
        val repoUrl = "$baseUrl/repo/manifest.json"
        val outcome = repo.fetchRepository(repoUrl)
        assertTrue(outcome is RepoFetchOutcome.Success)
        val repoManifest = (outcome as RepoFetchOutcome.Success).manifest
        assertEquals(1, repoManifest.addons.size)
        assertTrue(repo.getEnabledAddons(AddonResource.STREAMS).isEmpty())

        // Install external addon v1.0.0
        val v1Entry = repoManifest.addons.first()
        val installStatus = repo.installExternalAddon(repoUrl, v1Entry)
        assertTrue(installStatus is AddonUpdateStatus.Updated && installStatus.version == "1.0.0")
        assertEquals(listOf("ext_stream"), repo.getEnabledAddons(AddonResource.STREAMS).map { it.id })
        assertFalse(repo.isCoreAddon("ext_stream"))

        // Upgrade to v1.1.0
        serveV2 = true
        prefsStore.addCustomRepoUrl(repoUrl)
        val syncReport = repo.syncAddons()
        val updateStatus = syncReport.addonStatuses["ext_stream"]
        assertTrue(updateStatus is AddonUpdateStatus.Updated && updateStatus.version == "1.1.0")
        assertEquals("1.1.0", repo.getInstallState("ext_stream").activeVersion)

        // Uninstall external addon
        val uninstallOutcome = repo.uninstallAddon("ext_stream")
        assertEquals(UninstallAddonResult.Uninstalled, uninstallOutcome)
        assertTrue(repo.getEnabledAddons(AddonResource.STREAMS).isEmpty())
        assertNull(otaManager.readActiveBundle("ext_stream"))

        runtime.closeAll()
    }

    @Test
    fun deepLinkParserValidatesHttpsReposAndBlocksUnsafeUrls() {
        val guard = SsrfGuard()

        val valid = RepoDeepLinkValidator.parseDeepLink(
            "anima://add-repo?url=https%3A%2F%2Fraw.githubusercontent.com%2Fexample%2Frepo%2Fmain%2Fmanifest.json",
            ssrfGuard = guard,
        )
        assertEquals(
            RepoDeepLinkParseResult.Valid("https://raw.githubusercontent.com/example/repo/main/manifest.json"),
            valid,
        )

        val cleartext = RepoDeepLinkValidator.parseDeepLink(
            "anima://add-repo?url=http%3A%2F%2Fexample.com%2Fmanifest.json",
            ssrfGuard = guard,
        )
        assertTrue(cleartext is RepoDeepLinkParseResult.Invalid)

        val ssrfPrivateIp = RepoDeepLinkValidator.parseDeepLink(
            "anima://add-repo?url=https%3A%2F%2F192.168.1.50%2Fmanifest.json",
            ssrfGuard = guard,
        )
        assertTrue(ssrfPrivateIp is RepoDeepLinkParseResult.Invalid)

        val ssrfLoopback = RepoDeepLinkValidator.parseDeepLink(
            "anima://add-repo?url=https%3A%2F%2F127.0.0.1%2Fmanifest.json",
            ssrfGuard = guard,
        )
        assertTrue(ssrfLoopback is RepoDeepLinkParseResult.Invalid)

        val missingUrl = RepoDeepLinkValidator.parseDeepLink("anima://add-repo", ssrfGuard = guard)
        assertTrue(missingUrl is RepoDeepLinkParseResult.Invalid)

        val unrelated = RepoDeepLinkValidator.parseDeepLink("https://example.com/anime/1", ssrfGuard = guard)
        assertEquals(RepoDeepLinkParseResult.NotAddRepoLink, unrelated)

        val manualInvalid = RepoDeepLinkValidator.validateRepoUrl("not a url", guard)
        assertTrue(manualInvalid is RepoUrlValidationResult.Invalid)
    }

    @Test
    fun prebundledRepoAndDefaultDisabledAddonsSeedOnce() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(scope = this) {
            File(tempDir, "defaults_prefs.preferences_pb")
        }
        val prefsStore = UserPreferencesStore(dataStore)

        // Fresh install seeds the official Cloudflare Worker repo URL
        assertEquals(
            listOf(UserPreferencesStore.DEFAULT_WORKER_REPO_URL),
            prefsStore.current().customRepoUrls,
        )

        // Removing the pre-bundled repo persists an empty list
        prefsStore.removeCustomRepoUrl(UserPreferencesStore.DEFAULT_WORKER_REPO_URL)
        assertTrue(prefsStore.current().customRepoUrls.isEmpty())

        // Default-disabled addons are disabled once and respect user re-enable
        prefsStore.seedDefaultDisabledAddons(setOf("miruro", "gotaku"))
        assertEquals(setOf("miruro", "gotaku"), prefsStore.current().disabledAddonIds)

        prefsStore.setAddonEnabled("miruro", enabled = true)
        assertEquals(setOf("gotaku"), prefsStore.current().disabledAddonIds)

        // Re-seeding does NOT re-disable miruro
        prefsStore.seedDefaultDisabledAddons(setOf("miruro", "gotaku"))
        assertEquals(setOf("gotaku"), prefsStore.current().disabledAddonIds)
    }

    private fun copyBundledCoreAssets(): File {
        val bundledDir = File(tempDir, "bundled_${System.nanoTime()}").apply { mkdirs() }
        val assetsDir = File("src/main/assets/addons").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/addons")
        assetsDir.listFiles()?.forEach { f ->
            if (f.isFile) f.copyTo(File(bundledDir, f.name), overwrite = true)
        }
        return bundledDir
    }
}
