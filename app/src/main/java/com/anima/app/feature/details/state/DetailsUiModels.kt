package com.anima.app.feature.details.state

import androidx.compose.runtime.Immutable
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodePage
import com.anima.app.core.model.EpisodeRange
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.model.WatchlistStatus

internal const val EPISODE_PAGE_SIZE = 50

internal enum class DetailsTab(val label: String) {
    EPISODES("Episodes"),
    MORE_LIKE_THIS("More Like This"),
}


@Immutable
data class SeasonRelationChip(
    val animeId: String,
    val label: String,
    val subtitle: String?,
    val isCurrent: Boolean,
    val poster: String? = null,
    val relationBadge: String? = null,
    val shortSeasonLabel: String? = null,
    val metaLine: String? = null,
    val isMainSeason: Boolean = false,
    val format: AnimeFormat = AnimeFormat.TV,
    val episodeCount: Int? = null,
    val year: Int? = null,
)

@Immutable
data class DownloadStreamCandidate(
    val source: StreamSource,
    val addonName: String,
    val sizeLabel: String? = null,
    val subtitleSummary: String? = null,
)

@Immutable
data class EpisodeDownloadPickerState(
    val episode: MergedEpisode,
    val isResolving: Boolean = true,
    val noStreamAddonsConfigured: Boolean = false,
    val selectedCategory: AudioCategory? = null,
    val candidates: List<DownloadStreamCandidate> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val errorMessage: String? = null,
)

@Immutable
data class DetailsUiState(
    val animeId: String = "",
    val activeSeasonId: String = "",
    val activeSeasonTitle: String? = null,
    val detail: AnimeMeta? = null,
    val activeSeasonDetail: AnimeMeta? = null,
    val resolvedIds: CanonicalIds? = null,
    val activeSeasonIds: CanonicalIds? = null,
    val franchiseTitle: String? = null,
    val seasonChips: List<SeasonRelationChip> = emptyList(),
    val episodes: List<MergedEpisode> = emptyList(),
    val specials: List<MergedEpisode> = emptyList(),
    val episodeRanges: List<EpisodeRange> = emptyList(),
    val episodePages: List<EpisodePage> = emptyList(),
    val preferredCategory: AudioCategory = AudioCategory.SUB,
    val preferredQuality: String = "1080p",
    val backgroundMode: DetailsBackgroundMode = DetailsBackgroundMode.CINEMATIC,
    val watchlistStatus: WatchlistStatus? = null,
    val watchHistory: WatchHistoryEntity? = null,
    val downloadsByEpisode: Map<Int, DownloadEntity> = emptyMap(),
    val episodeDownloadPicker: EpisodeDownloadPickerState? = null,
    val isLoadingDetail: Boolean = true,
    val isLoadingEpisodes: Boolean = true,
    val isSwitchingSeason: Boolean = false,
    val isSynopsisExpanded: Boolean = false,
    val showWatchlistPicker: Boolean = false,
    val errorMessage: String? = null,
) {
    val effectiveIds: CanonicalIds? get() = resolvedIds ?: detail?.ids
    val activePlaybackAnimeId: String get() = activeSeasonId.ifBlank { animeId }
    val activePlaybackIds: CanonicalIds? get() = activeSeasonIds ?: activeSeasonDetail?.ids ?: effectiveIds
    val activePlaybackDetail: AnimeMeta? get() = activeSeasonDetail ?: detail
    val displayTopBarTitle: String? get() = franchiseTitle?.takeIf { it.isNotBlank() } ?: detail?.displayTitle
}

@Immutable
data class DetailsCallbacks(
    val onBack: () -> Unit,
    val onNavigateToDetails: (String) -> Unit,
    val onPlayEpisode: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
        forceOnline: Boolean,
        openServersSheet: Boolean,
    ) -> Unit,
    val onRetryLoad: () -> Unit,
    val onToggleSynopsis: () -> Unit,
    val onToggleWatchlist: () -> Unit,
    val onSetWatchlistStatus: (WatchlistStatus?) -> Unit,
    val onSetWatchlistPickerVisible: (Boolean) -> Unit,
    val onSelectSeason: (String) -> Unit,
    val onRefreshEpisodes: () -> Unit,
    val onToggleEpisodeWatched: (MergedEpisode) -> Unit,
    val onMarkPreviousWatched: (MergedEpisode) -> Unit,
    val onEpisodeDownloadClick: (MergedEpisode) -> Unit,
    val onDeleteEpisodeDownload: (Int) -> Unit,
    val onSelectDownloadPickerCategory: (AudioCategory?) -> Unit,
    val onPickDownloadCandidate: (DownloadStreamCandidate) -> Unit,
    val onDismissDownloadPicker: () -> Unit,
)

sealed interface DetailsEffect {
    data class ShowMessage(val message: String) : DetailsEffect
}
