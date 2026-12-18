package com.anima.app.feature.player.state

import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.playback.AudioTrackOption
import com.anima.app.core.playback.PlayerTrackDefaults
import com.anima.app.core.playback.StreamBadge
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.VideoQualityOption

@Immutable
data class ServerCardModel(
    val stream: StreamSource,
    val badges: List<StreamBadge>,
    val isSelected: Boolean,
)

@Immutable
data class ProviderStreamGroup(
    val addonId: String,
    val addonName: String,
    val logoModel: String? = null,
    val isLoading: Boolean = false,
    val servers: List<ServerCardModel> = emptyList(),
)

@Immutable
data class EpisodeRangeTab(
    val label: String,
    val startEpisode: Int,
    val endEpisode: Int,
)

@Immutable
data class WatchOrderItem(
    val animeId: String,
    val title: String,
    val badge: String,
    val metaLine: String? = null,
    val posterUrl: String? = null,
    val isCurrent: Boolean = false,
)

enum class VideoResizeMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom"),
}

enum class SubFilterMode(val label: String) {
    ALL("All"),
    SOFTSUB_ONLY("Softsub"),
    HARDSUB_ONLY("Hardsub"),
}

enum class PlaybackDrawer {
    NONE,
    SERVERS,
    EPISODES,
    AUDIO_SUBS,
    SETTINGS,
    SUB_DUB,
}

enum class AudioSubsTab(val label: String) {
    TRACKS("Tracks"),
    STYLE("Style"),
}

/**
 * Structural player state strictly decoupled from high-frequency playback timestamps
 * (which live in `PlayerViewModel.progressState` to keep playback scrolling and overlays at 60/120fps).
 */
@OptIn(UnstableApi::class)
@Immutable
data class PlayerUiState(
    val animeId: String = "",
    val canonicalIds: CanonicalIds? = null,
    val animeTitle: String = "",
    val posterUrl: String? = null,
    val logoUrl: String? = null,
    val animeFormat: AnimeFormat = AnimeFormat.UNKNOWN,
    val episodeNumber: Int = 1,
    val episodeTitle: String? = null,
    val totalEpisodes: Int? = null,
    val episodes: List<MergedEpisode> = emptyList(),
    val episodeRanges: List<EpisodeRangeTab> = emptyList(),
    val selectedEpisodeRangeIndex: Int = 0,
    val seasonNodes: List<WatchOrderItem> = emptyList(),
    val watchOrderItems: List<WatchOrderItem> = emptyList(),
    val hasPrevEpisode: Boolean = false,
    val hasNextEpisode: Boolean = false,
    val isBookmarked: Boolean = false,
    val category: PlayCategory = PlayCategory.SUB,
    val availableCategories: List<PlayCategory> = listOf(PlayCategory.SUB, PlayCategory.DUB),
    val subFilterMode: SubFilterMode = SubFilterMode.ALL,
    val subCount: Int = 0,
    val dubCount: Int = 0,
    val dualAudioCount: Int = 0,
    val hasHardsubInSub: Boolean = false,
    val isLoading: Boolean = true,
    val isResolvingStreams: Boolean = false,
    val isBuffering: Boolean = false,
    val waitingForNetwork: Boolean = false,
    val isPlaying: Boolean = false,
    val videoAspectRatio: Float = 16f / 9f,
    val resizeMode: VideoResizeMode = VideoResizeMode.FIT,
    val playerAudioLevel: Float = 1.0f,
    val playbackSpeed: Float = 1.0f,
    val is2xSpeedActive: Boolean = false,
    val isScreenLocked: Boolean = false,
    val streams: List<StreamSource> = emptyList(),
    val activeStream: StreamSource? = null,
    val activeAddonName: String? = null,
    val isAutoBestStream: Boolean = true,
    val switchingStreamUrl: String? = null,
    val streamSizes: Map<String, StreamSizeState> = emptyMap(),
    val providerGroups: List<ProviderStreamGroup> = emptyList(),
    val availableAddons: List<ManifestAddon> = emptyList(),
    val activeAddonId: String? = null,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val activeAudioTrackId: String? = null,
    val subtitles: List<SubtitleOption> = emptyList(),
    val otherSubtitles: List<SubtitleOption> = emptyList(),
    val activeSubtitleId: String = SUBTITLE_OFF_ID,
    val preferredSubtitleLang: String = "en",
    val subtitleFontSizeSp: Float = 17f,
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val subtitleDelayMs: Long = 0L,
    val subtitleScale: Float = 1.0f,
    val qualities: List<VideoQualityOption> = emptyList(),
    val activeQualityId: String = QUALITY_AUTO_ID,
    val skipMarkers: List<SkipMarker> = emptyList(),
    val activeSkip: SkipMarker? = null,
    val activeCues: List<Cue> = emptyList(),
    val isLibassActive: Boolean = false,
    val preferLibassSubtitles: Boolean = true,
    val autoSkipIntro: Boolean = true,
    val autoSkipOutro: Boolean = false,
    val autoPlayNext: Boolean = true,
    val showControls: Boolean = true,
    val controlsInteractionTick: Int = 0,
    val isInPipMode: Boolean = false,
    val isOfflinePlayback: Boolean = false,
    val currentDownload: DownloadEntity? = null,
    val activeDrawer: PlaybackDrawer = PlaybackDrawer.NONE,
    val audioSubsTab: AudioSubsTab = AudioSubsTab.TRACKS,
    val statusBanner: String? = null,
    val noStreamAddonsConfigured: Boolean = false,
    val errorMessage: String? = null,
) {
    val shouldShowWatchOrderFeed: Boolean
        get() = (animeFormat == AnimeFormat.MOVIE || episodes.size <= 1) && watchOrderItems.isNotEmpty()

    companion object {
        const val QUALITY_AUTO_ID = PlayerTrackDefaults.QUALITY_AUTO_ID
        const val SUBTITLE_OFF_ID = PlayerTrackDefaults.SUBTITLE_OFF_ID
    }
}

sealed interface PlayerEffect {
    data class ShowToast(val message: String) : PlayerEffect
    data object NavigateBack : PlayerEffect
    data object EnterPip : PlayerEffect
    data class EpisodeChanged(val episodeNumber: Int) : PlayerEffect
}
