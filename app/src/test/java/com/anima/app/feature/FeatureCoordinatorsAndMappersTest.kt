package com.anima.app.feature

import com.anima.app.core.data.SeasonGraphNode
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeRelation
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.RelationType
import com.anima.app.core.model.SettingField
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.feature.details.state.DetailsDownloadResolver
import com.anima.app.feature.details.state.DetailsSeasonMapper
import com.anima.app.feature.extensions.ActiveExtensionSettingsSheet
import com.anima.app.feature.extensions.ExtensionsStateAssembler
import com.anima.app.feature.player.state.PlayerStreamHelper
import com.anima.app.feature.player.state.SubFilterMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureCoordinatorsAndMappersTest {

    @Test
    fun `DetailsSeasonMapper deduplicates main chain and sorts extra relations by year`() {
        val meta = AnimeMeta(
            id = "anilist:10",
            title = "Main Show",
            relations = listOf(
                AnimeRelation(
                    id = "anilist:20",
                    relationType = RelationType.SEQUEL,
                    title = "Season 2",
                    format = AnimeFormat.TV,
                    year = 2024,
                ),
                AnimeRelation(
                    id = "anilist:99",
                    relationType = RelationType.SPIN_OFF,
                    title = "Later Spin-off",
                    format = AnimeFormat.ONA,
                    year = 2025,
                ),
                AnimeRelation(
                    id = "anilist:98",
                    relationType = RelationType.SIDE_STORY,
                    title = "Earlier Movie",
                    format = AnimeFormat.MOVIE,
                    year = 2023,
                    episodeCount = 1,
                ),
            ),
        )
        val chain = listOf(
            SeasonGraphNode(
                animeId = "anilist:10",
                title = "Main Show",
                seasonLabel = "Season 1",
                format = AnimeFormat.TV,
                year = 2022,
                episodeCount = 12,
                poster = null,
                isCurrent = true,
            ),
            SeasonGraphNode(
                animeId = "anilist:20",
                title = "Season 2",
                seasonLabel = "Season 2",
                format = AnimeFormat.TV,
                year = 2024,
                episodeCount = 12,
                poster = null,
                isCurrent = false,
            ),
        )

        val chips = DetailsSeasonMapper.mapSeasonChainToChips(meta, chain)
        assertEquals(4, chips.size)
        assertEquals("Season 1 · Current", chips[0].relationBadge)
        assertTrue(chips[0].isMainSeason)
        assertEquals("Movie", chips[2].relationBadge)
        assertFalse(chips[2].isMainSeason)
        assertEquals("anilist:98", chips[2].animeId)
        assertEquals("anilist:99", chips[3].animeId)
    }

    @Test
    fun `DetailsDownloadResolver buildCandidateSnapshot annotates hardsub ASS and size labels`() {
        val softHls = StreamSource(
            streamId = "s1",
            url = "https://cdn.example.com/master.m3u8",
            format = StreamFormat.HLS,
            quality = "1080p",
            addonId = "addon.alpha",
            server = "Alpha",
            presentation = StreamPresentation.SOFTSUB,
        )
        val hardMp4 = StreamSource(
            streamId = "s2",
            url = "https://cdn.example.com/video.mp4",
            format = StreamFormat.MP4,
            quality = "720p",
            addonId = "addon.beta",
            server = "Beta",
            presentation = StreamPresentation.HARDSUB,
        )
        val subs = listOf(
            SubtitleTrack(
                url = "https://cdn.example.com/en.ass",
                language = "en",
                label = "English",
                format = SubtitleFormat.ASS,
                boundStreamId = "s1",
            ),
        )

        val snapshot = DetailsDownloadResolver.buildCandidateSnapshot(
            rawSources = listOf(hardMp4, softHls),
            rawSubtitles = subs,
            sizeLabels = mapOf(
                com.anima.app.core.playback.StreamSelector.streamIdentityKey(hardMp4) to "320 MB",
            ),
            addonNames = mapOf("addon.alpha" to "Alpha Provider", "addon.beta" to "Beta Provider"),
            addonPriority = mapOf("addon.alpha" to 1, "addon.beta" to 2),
            preferredQuality = "1080p",
        )

        assertEquals(2, snapshot.size)
        val hlsCard = snapshot.first { it.source.streamId == "s1" }
        assertEquals("HLS", hlsCard.sizeLabel)
        assertEquals("1 sub · ASS", hlsCard.subtitleSummary)
        val mp4Card = snapshot.first { it.source.streamId == "s2" }
        assertEquals("320 MB", mp4Card.sizeLabel)
        assertEquals("Hardsub", mp4Card.subtitleSummary)
    }

    @Test
    fun `PlayerStreamHelper filters sub presentation builds arc and chunk tabs and watch order`() {
        val soft = StreamSource(
            streamId = "soft",
            url = "https://example.com/soft.m3u8",
            quality = "1080p",
            addonId = "a1",
            server = "S1",
            category = AudioCategory.SUB,
            presentation = StreamPresentation.SOFTSUB,
        )
        val hard = soft.copy(
            streamId = "hard",
            url = "https://example.com/hard.m3u8",
            presentation = StreamPresentation.HARDSUB,
        )
        val dub = soft.copy(
            streamId = "dub",
            url = "https://example.com/dub.m3u8",
            category = AudioCategory.DUB,
            presentation = StreamPresentation.DUB,
        )

        val softOnly = PlayerStreamHelper.applyCategoryAndSubFilter(
            sources = listOf(soft, hard, dub),
            category = AudioCategory.SUB,
            subFilterMode = SubFilterMode.SOFTSUB_ONLY,
            preferredQuality = "1080p",
            animePrefs = null,
            addonPriorityById = mapOf("a1" to 1),
        )
        assertEquals(listOf("soft"), softOnly.map { it.streamId })

        val counts = PlayerStreamHelper.computeStreamCounts(listOf(soft, hard, dub))
        assertEquals(2, counts.subCount)
        assertEquals(1, counts.dubCount)
        assertTrue(counts.hasHardsubInSub)

        val manyEpisodes = (1..120).map { MergedEpisode(number = it, id = "ep-$it") }
        val chunks = PlayerStreamHelper.buildEpisodeRanges(manyEpisodes, chunkSize = 50)
        assertEquals(listOf("1–50", "51–100", "101–120"), chunks.map { it.label })

        val arcEpisodes = listOf(
            MergedEpisode(number = 1, id = "ep1", seasonName = "Prologue"),
            MergedEpisode(number = 2, id = "ep2", seasonName = "Prologue"),
            MergedEpisode(number = 3, id = "ep3", seasonName = "Main Arc"),
        )
        val arcTabs = PlayerStreamHelper.buildEpisodeRanges(arcEpisodes)
        assertEquals(listOf("Prologue (1–2)", "Main Arc (3)"), arcTabs.map { it.label })

        val watchMeta = AnimeMeta(
            id = "anilist:1",
            ids = CanonicalIds(primary = "anilist:1", anilist = 1),
            title = "Root",
            relations = listOf(
                AnimeRelation(id = "anilist:1", relationType = RelationType.PARENT, title = "Root"),
                AnimeRelation(id = "anilist:2", relationType = RelationType.SIDE_STORY, title = "OVA", year = 2024),
            ),
        )
        val nodes = listOf(
            SeasonGraphNode("anilist:1", "Root", "Season 1", AnimeFormat.TV, 2023, 12, null, isCurrent = true),
        )
        val (seasons, combined) = PlayerStreamHelper.buildWatchOrderItems(watchMeta, nodes)
        assertEquals(1, seasons.size)
        assertEquals(listOf("anilist:1", "anilist:2"), combined.map { it.animeId })
    }

    @Test
    fun `ExtensionsStateAssembler encodes toggle and clamped numeric settings cleanly`() {
        val sheet = ActiveExtensionSettingsSheet(
            addonId = "test.addon",
            addonName = "Test",
            fields = listOf(
                SettingField(key = "useHls", label = "Use HLS", type = "toggle"),
                SettingField(key = "timeoutSec", label = "Timeout", type = "number", min = 5.0, max = 30.0),
                SettingField(key = "qualityBias", label = "Bias", type = "number", min = 0.5, max = 2.0),
                SettingField(key = "mirror", label = "Mirror", type = "text"),
            ),
            values = mapOf(
                "useHls" to "true",
                "timeoutSec" to "99",
                "qualityBias" to "1.25",
                "mirror" to "cdn2",
            ),
        )
        val encoded = ExtensionsStateAssembler.encodeAddonSettingsJson(sheet)
        val obj = Json.parseToJsonElement(encoded).jsonObject
        assertEquals(true, obj["useHls"]?.jsonPrimitive?.boolean)
        assertEquals(30L, obj["timeoutSec"]?.jsonPrimitive?.long)
        assertEquals(1.25, obj["qualityBias"]?.jsonPrimitive?.double ?: 0.0, 0.001)
        assertEquals("cdn2", obj["mirror"]?.jsonPrimitive?.content)
        assertEquals("yes", ExtensionsStateAssembler.primitiveToString(JsonPrimitive("yes")))
    }
}
