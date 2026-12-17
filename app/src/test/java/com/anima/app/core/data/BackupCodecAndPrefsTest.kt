package com.anima.app.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.anima.app.core.data.BackupCodec.toUserPreferences
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import com.anima.app.core.model.SubtitleStyleConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BackupCodecAndPrefsTest {

    @Test
    fun backupJsonRoundTripPreservesHistoryWatchlistPreferencesAndRepos() {
        val history = listOf(
            WatchHistoryEntity(
                primaryId = "anilist:21",
                anilistId = 21,
                title = "One Piece",
                episodeNumber = 1071,
                positionMs = 420_000L,
                durationMs = 1_440_000L,
                category = "SUB",
                completed = false,
                updatedAtEpochMs = 1_700_000_000_000L,
            ),
        )
        val watchlist = listOf(
            WatchlistEntity(
                primaryId = "anilist:1",
                anilistId = 1,
                title = "Cowboy Bebop",
                status = "COMPLETED",
                episodesWatched = 26,
                ratingScore = 9.0,
                updatedAtEpochMs = 1_700_000_000_000L,
            ),
        )
        val prefs = UserPreferences(
            preferredCategory = AudioCategory.DUB,
            preferredQuality = "720p",
            preferredSubtitleLang = "ja",
            subtitleFontSizeSp = 19f,
            subtitleStyle = SubtitleStyleConfig(
                font = SubtitleFontOption.GANDHI_SANS,
                color = SubtitleColorOption.RETRO_YELLOW,
                outlineWidthPx = 2.4f,
                dropShadowEnabled = false,
                backgroundOpacity = 0.25f,
                fontScale = 1.2f,
                bottomMarginDp = 36,
                assOverrideMode = AssOverrideMode.DIALOGUE_ONLY,
                subtitlesOnDub = true,
            ),
            autoSkipIntro = false,
            autoSkipOutro = true,
            autoPlayNext = false,
            preferLibassSubtitles = true,
            showAdultContent = false,
            navBarStyle = NavBarStyle.DOCKED,
            wifiOnlyDownloads = false,
            customRepoUrls = listOf("https://example.com/manifest.json"),
            disabledAddonIds = setOf("com.example.disabled"),
        )

        val rawJson = BackupCodec.encodeBackup(
            history = history,
            watchlist = watchlist,
            preferences = prefs,
            appVersion = "0.3.0",
            exportedAtEpochMs = 1_700_000_123_000L,
        )

        val decoded = BackupCodec.decodeAndValidate(rawJson).getOrThrow()
        assertEquals(AnimaBackupPayload.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals("0.3.0", decoded.appVersion)
        assertEquals(1, decoded.watchHistory.size)
        assertEquals(1071, decoded.watchHistory.first().episodeNumber)
        assertEquals(1, decoded.watchlist.size)
        assertEquals("Cowboy Bebop", decoded.watchlist.first().title)
        assertEquals("docked", decoded.preferences.navBarStyle)
        assertFalse(decoded.preferences.wifiOnlyDownloads)
        assertEquals(listOf("https://example.com/manifest.json"), decoded.preferences.customRepoUrls)
        assertEquals(setOf("com.example.disabled"), decoded.preferences.disabledAddonIds)
        val restoredPrefs = decoded.preferences.toUserPreferences()
        assertEquals(SubtitleFontOption.GANDHI_SANS, restoredPrefs.subtitleStyle.font)
        assertEquals(SubtitleColorOption.RETRO_YELLOW, restoredPrefs.subtitleStyle.color)
        assertEquals(AssOverrideMode.DIALOGUE_ONLY, restoredPrefs.subtitleStyle.assOverrideMode)
        assertEquals(1.2f, restoredPrefs.subtitleStyle.fontScale, 0.001f)
        assertEquals(36, restoredPrefs.subtitleStyle.bottomMarginDp)
        assertTrue(restoredPrefs.subtitleStyle.subtitlesOnDub)
    }

    @Test
    fun backupCodecRejectsCorruptOrUnsupportedJson() {
        assertTrue(BackupCodec.decodeAndValidate("").isFailure)
        assertTrue(BackupCodec.decodeAndValidate("not json at all").isFailure)
        assertTrue(BackupCodec.decodeAndValidate("[1, 2, 3]").isFailure)
        assertTrue(BackupCodec.decodeAndValidate("""{"schemaVersion": 999}""").isFailure)
        assertTrue(BackupCodec.decodeAndValidate("""{"schemaVersion": 0}""").isFailure)
    }

    @Test
    fun navBarStyleAndWifiOnlyPreferencesPersistAcrossDataStore() = runTest {
        val tempDir = Files.createTempDirectory("anima_prefs_test").toFile()
        try {
            val file = File(tempDir, "prefs.preferences_pb")
            val ds = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + Job()),
                produceFile = { file },
            )
            val store = UserPreferencesStore(ds)

            val defaults = store.preferencesFlow.first()
            assertEquals(NavBarStyle.ADAPTIVE, defaults.navBarStyle)
            assertFalse(defaults.wifiOnlyDownloads)

            store.setNavBarStyle(NavBarStyle.DOCKED)
            store.setWifiOnlyDownloads(true)
            store.setSubtitleStyle(
                SubtitleStyleConfig(
                    font = SubtitleFontOption.CABIN,
                    color = SubtitleColorOption.RETRO_YELLOW,
                    assOverrideMode = AssOverrideMode.FORCE_OVERRIDE_ALL,
                    subtitlesOnDub = true,
                ),
            )

            val updated = store.preferencesFlow.first()
            assertEquals(NavBarStyle.DOCKED, updated.navBarStyle)
            assertTrue(updated.wifiOnlyDownloads)
            assertEquals(SubtitleFontOption.CABIN, updated.subtitleStyle.font)
            assertEquals(SubtitleColorOption.RETRO_YELLOW, updated.subtitleStyle.color)
            assertEquals(AssOverrideMode.FORCE_OVERRIDE_ALL, updated.subtitleStyle.assOverrideMode)
            assertTrue(updated.subtitleStyle.subtitlesOnDub)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
