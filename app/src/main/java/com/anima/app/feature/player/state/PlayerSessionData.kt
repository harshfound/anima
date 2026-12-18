package com.anima.app.feature.player.state

import com.anima.app.core.data.AnimePlaybackPrefsEntity
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.SkipKind
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.PlayerLaunchArgs

internal class PlayerSessionData {
    var currentArgs: PlayerLaunchArgs? = null
    var resolvedMeta: AnimeMeta? = null
    var resolvedIds: CanonicalIds? = null
    var currentEpisodeMeta: MergedEpisode? = null
    var cachedEpisodes: List<MergedEpisode> = emptyList()
    var addonPriorityById: Map<String, Int> = emptyMap()
    var addonById: Map<String, ManifestAddon> = emptyMap()

    val dismissedSkipKinds = mutableSetOf<SkipKind>()
    val autoSkippedKinds = mutableSetOf<SkipKind>()
    var normalPlaybackSpeed: Float = 1.0f
    var currentPrefs: UserPreferences = UserPreferences()
    var currentAnimePrefs: AnimePlaybackPrefsEntity? = null
    var subtitlesExplicitlyOff: Boolean = false

    val sessionStreams = mutableListOf<StreamSource>()
    val sessionSubtitles = mutableListOf<SubtitleTrack>()
    val sessionLoadingAddons = linkedSetOf<String>()
    var resolvedEpisodeNumberForStreams: Int = -1
    var loadGeneration: Long = 0L

    fun resetAnimeMetadata(canonical: CanonicalIds) {
        resolvedMeta = null
        resolvedIds = canonical
        cachedEpisodes = emptyList()
        currentAnimePrefs = null
    }

    fun resetEpisodeMarkers() {
        dismissedSkipKinds.clear()
        autoSkippedKinds.clear()
    }
}
