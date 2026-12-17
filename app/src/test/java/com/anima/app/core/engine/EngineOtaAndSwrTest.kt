package com.anima.app.core.engine

import com.anima.app.core.network.AnimaHttpClient

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import java.util.concurrent.atomic.AtomicLong

class EngineOtaAndSwrTest {
    private lateinit var tempDir: File
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("engine_ota_swr_test").toFile()
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun swrCacheHandlesFreshStaleExpiredAndRoomStorageHydration() = runTest {
        val now = AtomicLong(1_000L)
        val storage = InMemorySwrCacheStorage()
        val store = SwrCacheStore(storage = storage, nowMs = { now.get() })

        store.set("anilist", "batch:home", """{"items":[1]}""", ttlMs = 500L, staleWhileRevalidateMs = 1_000L)
        store.set("kitsu", "batch:home", """{"items":[2]}""", ttlMs = 500L, staleWhileRevalidateMs = 1_000L)

        now.set(1_200L)
        assertEquals("""{"items":[1]}""", store.get("anilist", "batch:home"))
        assertEquals("fresh", store.getEntry("anilist", "batch:home")?.state)
        assertEquals("""{"items":[2]}""", store.get("kitsu", "batch:home"))

        now.set(1_800L)
        assertNull(store.get("anilist", "batch:home"))
        val coldStore = SwrCacheStore(storage = storage, nowMs = { now.get() })
        assertEquals("stale", coldStore.getEntry("anilist", "batch:home")?.state)

        now.set(2_600L)
        assertNull(coldStore.getEntry("anilist", "batch:home"))
        assertNull(storage.getEntry("anilist", "batch:home"))
    }

    @Test
    fun otaSeedsSixCoreAddonsPromotesNewerSemVerAndEnforcesTwoStrikeRollback() = runTest {
        val bundledDir = File(tempDir, "bundled").apply { mkdirs() }
        val assetsDir = File("src/main/assets/addons").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/addons")
        assetsDir.listFiles()?.forEach { f ->
            if (f.isFile) f.copyTo(File(bundledDir, f.name))
        }

        val storage = InMemoryOtaMetadataStorage()
        val addonsRoot = File(tempDir, "addons")
        val bytecodeCache = BytecodeCache(File(tempDir, "bc"))
        val manager = OtaUpdateManager(
            addonsRootDir = addonsRoot,
            httpClient = AnimaHttpClient().okHttpClient,
            storage = storage,
            bytecodeCache = bytecodeCache,
            bundledAssetSource = DirectoryBundledAddonAssetSource(bundledDir),
        )

        manager.ensureSeededFromAssets()
        val manifest = manager.getCachedManifest()!!
        assertEquals(6, manifest.addons.size)
        assertTrue(manifest.addons.all { it.isBuiltinCore })
        assertEquals("1.2.0", manager.getInstallState("anilist").activeVersion)
        assertNotNull(manager.readActiveBundle("anilist"))
        assertNull(manager.readActiveBundle("gotaku"))

        // Remote upgrade v1.2.1 with bad primary SHA -> mirror fallback -> 2-strike rollback -> v1.2.0
        val v121Bundle = """export default { apiVersion: 1, id: "anilist", name: "AniList", version: "1.2.1", resources: ["catalog"], idPrefixes: ["anilist:"] };"""
        val v121Sha = EngineCrypto.sha256Hex(v121Bundle)
        val remoteManifest = """
            {
              "schemaVersion": 1,
              "minHostApi": 1,
              "version": "1.2.1",
              "resourceIndex": { "catalog": ["anilist"] },
              "addons": [
                {
                  "id": "anilist",
                  "name": "AniList",
                  "version": "1.2.1",
                  "resources": ["catalog"],
                  "idPrefixes": ["anilist:"],
                  "apiVersion": 1,
                  "sha256": "$v121Sha",
                  "url": "${server.url("/dist/anilist-bad.mjs")}",
                  "mirrors": ["${server.url("/dist/anilist-good.mjs")}"],
                  "enabled": true
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setHeader("ETag", "\"m-121\"").setBody(remoteManifest))
        server.enqueue(MockResponse().setResponseCode(200).setBody("tampered"))
        server.enqueue(MockResponse().setResponseCode(200).setHeader("ETag", "\"a-121\"").setBody(v121Bundle))

        val report = manager.sync(server.url("/manifest.json").toString(), mirrorManifestUrl = null)
        val status = report.addonStatuses["anilist"]
        assertTrue(status is AddonUpdateStatus.Updated && status.fromMirror && status.version == "1.2.1")

        val strike1 = manager.recordExecutionFailure("anilist")
        assertFalse(strike1.rolledBack)
        assertEquals(1, strike1.strikes)

        val strike2 = manager.recordExecutionFailure("anilist")
        assertTrue(strike2.rolledBack)
        assertEquals("1.2.1", strike2.quarantinedVersion)
        assertEquals("1.2.0", strike2.restoredVersion)
    }
}
