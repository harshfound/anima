package com.anima.app.feature.details.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import com.anima.app.core.model.MergedEpisode
import com.anima.app.feature.details.sheets.EpisodeDownloadPickerSheet
import com.anima.app.feature.details.sheets.MoreDetailsSheet
import com.anima.app.feature.details.sheets.WatchlistPickerSheet
import com.anima.app.feature.details.state.DetailsCallbacks
import com.anima.app.feature.details.state.DetailsUiState

@Composable
internal fun DetailsOverlaysHost(
    state: DetailsUiState,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasHeroArtwork: Boolean,
    showSeasonsSheet: Boolean,
    showMoreDetailsSheet: Boolean,
    rangeChunks: List<List<MergedEpisode>>,
    selectedRangeIndex: Int,
    callbacks: DetailsCallbacks,
    onSelectRange: (Int) -> Unit,
    onDismissSeasonsSheet: () -> Unit,
    onDismissMoreDetailsSheet: () -> Unit,
    onOpenUri: (String) -> Unit,
    onEnsureNotificationPermission: () -> Unit,
) {
    AnimatedVisibility(
        visible = showSeasonsSheet && state.detail != null,
        enter = slideInVertically(initialOffsetY = { it / 4 }, animationSpec = tween(250)) + fadeIn(tween(190)),
        exit = slideOutVertically(targetOffsetY = { it / 4 }, animationSpec = tween(190)) + fadeOut(tween(160)),
    ) {
        state.detail?.let { currentDet ->
            SeasonsFullPage(
                currentTitle = state.displayTopBarTitle ?: currentDet.displayTitle,
                backgroundMode = state.backgroundMode,
                cinematicBackdrop = cinematicBackdrop,
                dominantTint = dominantTint,
                hasHeroArtwork = hasHeroArtwork,
                seasonChips = state.seasonChips,
                totalEpisodes = state.episodes.size,
                rangeChunks = rangeChunks,
                rangeLabels = state.episodeRanges.map { it.label },
                selectedRangeIndex = selectedRangeIndex.coerceIn(0, (rangeChunks.size - 1).coerceAtLeast(0)),
                onSelectRange = onSelectRange,
                onJumpToEpisode = { epNum ->
                    val target = state.episodes.firstOrNull { it.number == epNum }
                    val idx = rangeChunks.indexOfFirst { chunk -> chunk.any { it.number == epNum } }
                    if (idx >= 0) onSelectRange(idx) else onDismissSeasonsSheet()
                    if (target != null) {
                        callbacks.onPlayEpisode(
                            state.activePlaybackAnimeId, target.number, target.id,
                            state.preferredCategory, target.watchPositionMs.takeIf { it > 0L }, false, false,
                        )
                    }
                },
                onSelectMainSeason = { seasonId ->
                    onDismissSeasonsSheet()
                    callbacks.onSelectSeason(seasonId)
                },
                onSelectRelatedAnime = { targetId ->
                    onDismissSeasonsSheet()
                    callbacks.onNavigateToDetails(targetId)
                },
                onDismiss = onDismissSeasonsSheet,
            )
        }
    }

    val animeTitle = state.displayTopBarTitle ?: state.detail?.displayTitle.orEmpty()
    val currentSeasonChip = state.seasonChips.firstOrNull { it.isCurrent }
    val seasonTitle = currentSeasonChip?.shortSeasonLabel ?: currentSeasonChip?.label
    val heroPoster = state.detail?.banner ?: state.detail?.poster

    state.episodeDownloadPicker?.let { picker ->
        EpisodeDownloadPickerSheet(
            picker = picker, animeTitle = animeTitle, seasonLabel = seasonTitle,
            fallbackThumbnail = heroPoster, backgroundMode = state.backgroundMode,
            cinematicBackdrop = cinematicBackdrop, dominantTint = dominantTint,
            hasHeroArtwork = hasHeroArtwork,
            onSelectCategory = callbacks.onSelectDownloadPickerCategory,
            onPickCandidate = { candidate -> onEnsureNotificationPermission(); callbacks.onPickDownloadCandidate(candidate) },
            onDismiss = callbacks.onDismissDownloadPicker,
        )
    }

    if (showMoreDetailsSheet) {
        state.detail?.let { det ->
            MoreDetailsSheet(
                detail = det, franchiseTitle = state.displayTopBarTitle, seasonChips = state.seasonChips,
                backgroundMode = state.backgroundMode, cinematicBackdrop = cinematicBackdrop,
                dominantTint = dominantTint, hasHeroArtwork = hasHeroArtwork,
                onWatchTrailer = det.trailer?.url?.let { url -> { onOpenUri(url) } },
                onOpenExternalLink = onOpenUri,
                onSelectRelatedAnime = { targetId ->
                    onDismissMoreDetailsSheet()
                    callbacks.onNavigateToDetails(targetId)
                },
                onDismiss = onDismissMoreDetailsSheet,
            )
        }
    }

    if (state.showWatchlistPicker) {
        WatchlistPickerSheet(
            currentStatus = state.watchlistStatus,
            onSelectStatus = callbacks.onSetWatchlistStatus,
            onDismiss = { callbacks.onSetWatchlistPickerVisible(false) },
        )
    }
}
