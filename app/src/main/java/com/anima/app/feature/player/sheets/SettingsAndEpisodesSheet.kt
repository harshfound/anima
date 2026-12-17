package com.anima.app.feature.player.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.playback.VideoQualityOption
import kotlin.math.abs
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.state.VideoResizeMode

private val SpeedOptions = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@Composable
internal fun PlayerSettingsPanelContent(
    uiState: PlayerUiState,
    isPipSupported: Boolean,
    onSelectSpeed: (Float) -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onSelectResize: (VideoResizeMode) -> Unit,
    onToggleAutoNext: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Playback Speed", style = MaterialTheme.typography.labelMedium, color = AnimaColors.TextSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SpeedOptions, key = { it }) { speed ->
                val selected = abs(uiState.playbackSpeed - speed) < 0.02f
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AnimaColors.PrimaryAccent else AnimaColors.SurfaceHigh)
                        .clickable(role = Role.Button) { onSelectSpeed(speed) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${speed}x".removeSuffix(".0x").let { if (it.endsWith("x")) it else "${speed}x" },
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                    )
                }
            }
        }

        if (uiState.qualities.isNotEmpty()) {
            Text("Quality", style = MaterialTheme.typography.labelMedium, color = AnimaColors.TextSecondary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(uiState.qualities, key = { it.id }) { q ->
                    val selected = uiState.activeQualityId == q.id
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) AnimaColors.PrimaryAccent else AnimaColors.SurfaceHigh)
                            .clickable(role = Role.Button) { onSelectQuality(q) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = q.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                        )
                    }
                }
            }
        }

        Text("Aspect Ratio", style = MaterialTheme.typography.labelMedium, color = AnimaColors.TextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoResizeMode.entries.forEach { mode ->
                val selected = uiState.resizeMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AnimaColors.PrimaryAccent else AnimaColors.SurfaceHigh)
                        .clickable(role = Role.Button) { onSelectResize(mode) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                    )
                }
            }
        }

        HorizontalDivider(color = AnimaColors.HairlineBorderSubtle)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(role = Role.Switch, onClick = onToggleAutoNext)
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Auto-Play Next Episode", style = MaterialTheme.typography.bodyMedium, color = AnimaColors.TextPrimary)
            Switch(
                checked = uiState.autoPlayNext,
                onCheckedChange = { onToggleAutoNext() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = AnimaColors.OnPrimary,
                    checkedTrackColor = AnimaColors.PrimaryAccent,
                    uncheckedThumbColor = AnimaColors.TextSecondary,
                    uncheckedTrackColor = AnimaColors.SurfaceHigh,
                ),
            )
        }

        if (isPipSupported) {
            SettingsRowButton(icon = Icons.Rounded.PictureInPictureAlt, label = "Picture in Picture", onClick = onEnterPip)
        }
        SettingsRowButton(icon = Icons.Rounded.PlayArrow, label = "Open in External Player", onClick = onOpenExternalPlayer)
    }
}

@Composable
internal fun EpisodeDrawerList(
    uiState: PlayerUiState,
    onSelectEpisode: (MergedEpisode) -> Unit,
    onSelectRange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeRange = uiState.episodeRanges.getOrNull(uiState.selectedEpisodeRangeIndex)
    val visibleEpisodes = remember(uiState.episodes, activeRange) {
        if (activeRange == null) uiState.episodes
        else uiState.episodes.filter { it.number in activeRange.startEpisode..activeRange.endEpisode }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (uiState.episodeRanges.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(uiState.episodeRanges.indices.toList(), key = { it }) { idx ->
                    val range = uiState.episodeRanges[idx]
                    val selected = idx == uiState.selectedEpisodeRangeIndex
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) AnimaColors.PrimaryAccent else AnimaColors.SurfaceHigh)
                            .clickable(role = Role.Tab) { onSelectRange(idx) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = range.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(visibleEpisodes, key = { "ep_${it.number}_${it.id.orEmpty()}" }, contentType = { "ep_drawer_row" }) { ep ->
                val isPlaying = ep.number == uiState.episodeNumber
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isPlaying) AnimaColors.SurfacePressed else AnimaColors.SurfaceHigh)
                        .border(0.75.dp, if (isPlaying) AnimaColors.PrimaryAccent else AnimaColors.HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onSelectEpisode(ep) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${ep.number}",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                        color = if (isPlaying) AnimaColors.PrimaryAccent else AnimaColors.TextSecondary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ep.title ?: "Episode ${ep.number}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (ep.isFiller) {
                            Text("Filler", style = MaterialTheme.typography.labelSmall, color = AnimaColors.SemanticFiller)
                        }
                    }
                    if (isPlaying) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Playing",
                            tint = AnimaColors.PrimaryAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRowButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AnimaColors.SurfaceHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = AnimaColors.TextPrimary, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AnimaColors.TextPrimary)
    }
}
