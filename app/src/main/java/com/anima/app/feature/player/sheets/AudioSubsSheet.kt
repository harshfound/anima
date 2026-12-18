package com.anima.app.feature.player.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.SubtitleStyleEditor
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.playback.AudioTrackOption
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.SubtitleTrackKind
import com.anima.app.feature.player.state.AudioSubsTab
import com.anima.app.feature.player.state.PlayerUiState
import java.util.Locale

private val SurfaceCard = Color(0xFF151515)
private val SegmentActiveBg = Color(0xFF282828)

@Composable
internal fun AudioSubsPanelContent(
    uiState: PlayerUiState,
    onSelectTab: (AudioSubsTab) -> Unit,
    onSelectAudio: (AudioTrackOption) -> Unit,
    onSelectSubtitle: (SubtitleOption) -> Unit,
    onSubtitleDelayChange: (Long) -> Unit,
    onSubtitleStyleChange: (SubtitleStyleConfig) -> Unit,
    onPickLocalSubtitle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showOtherLanguages by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceCard)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AudioSubsTab.entries.forEach { tab ->
                val selected = uiState.audioSubsTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) SegmentActiveBg else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelectTab(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.50f),
                    )
                }
            }
        }

        if (uiState.audioSubsTab == AudioSubsTab.STYLE) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                SubtitleStyleEditor(style = uiState.subtitleStyle, onStyleChange = onSubtitleStyleChange, compact = true)
            }
        } else {
            val offTracks = remember(uiState.subtitles) { uiState.subtitles.filter { it.isOff } }
            val dialogueSubs = remember(uiState.subtitles) {
                uiState.subtitles.filter { !it.isOff && it.kind != SubtitleTrackKind.SIGNS_AND_SONGS }
            }
            val signsSubs = remember(uiState.subtitles) {
                uiState.subtitles.filter { !it.isOff && it.kind == SubtitleTrackKind.SIGNS_AND_SONGS }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (uiState.audioTracks.isNotEmpty()) {
                    item(key = "hdr_audio", contentType = "hdr") {
                        Text(
                            text = "Audio",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.50f),
                        )
                    }
                    item(key = "audio_chips_row", contentType = "audio_chips") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                            items(uiState.audioTracks, key = { "aud_${it.id}_${it.groupIndex}_${it.trackIndex}" }) { audio ->
                                val selected = uiState.activeAudioTrackId == audio.id
                                val lang = audio.language.takeIf { it.isNotBlank() && it != "und" }?.uppercase(Locale.ROOT)
                                val chipLabel = if (lang != null && !audio.label.contains(lang, ignoreCase = true)) {
                                    "${audio.label} · $lang"
                                } else {
                                    audio.label
                                }
                                Box(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) Color.White else SurfaceCard)
                                        .clickable(role = Role.Button) { onSelectAudio(audio) }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = chipLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        color = if (selected) Color.Black else Color.White.copy(alpha = 0.82f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "hdr_subs", contentType = "hdr") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Subtitles",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.50f),
                        )
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClick = onPickLocalSubtitle)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+ Load Local File",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                        }
                    }
                }

                items(offTracks, key = { "sub_off_${it.id}" }, contentType = { "track_row" }) { sub ->
                    SelectableTrackRow(
                        label = sub.label,
                        selected = uiState.activeSubtitleId == sub.id,
                        onClick = { onSelectSubtitle(sub) },
                    )
                }

                if (dialogueSubs.isNotEmpty() && signsSubs.isNotEmpty()) {
                    item(key = "hdr_sub_dialogue", contentType = "sub_hdr") {
                        Text(
                            text = "Full & SDH Subtitles",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.42f),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                items(dialogueSubs, key = { "sub_dlg_${it.id}_${it.externalTrack?.url.orEmpty()}" }, contentType = { "track_row" }) { sub ->
                    SelectableTrackRow(
                        label = sub.label,
                        subtitle = sub.originLabel,
                        badge = subtitleFormatBadge(sub),
                        selected = uiState.activeSubtitleId == sub.id,
                        onClick = { onSelectSubtitle(sub) },
                    )
                }

                if (signsSubs.isNotEmpty()) {
                    item(key = "hdr_sub_signs", contentType = "sub_hdr") {
                        Text(
                            text = "Signs & Songs",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.42f),
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(signsSubs, key = { "sub_sgn_${it.id}_${it.externalTrack?.url.orEmpty()}" }, contentType = { "track_row" }) { sub ->
                        SelectableTrackRow(
                            label = sub.label,
                            subtitle = sub.originLabel,
                            badge = subtitleFormatBadge(sub) ?: "Signs",
                            selected = uiState.activeSubtitleId == sub.id,
                            onClick = { onSelectSubtitle(sub) },
                        )
                    }
                }

                if (uiState.otherSubtitles.isNotEmpty()) {
                    item(key = "other_langs_toggle", contentType = "toggle") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceCard)
                                .clickable(role = Role.Button) { showOtherLanguages = !showOtherLanguages }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Other Languages (${uiState.otherSubtitles.size})",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                            Icon(
                                imageVector = if (showOtherLanguages) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.60f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (showOtherLanguages) {
                        items(uiState.otherSubtitles, key = { "osub_${it.id}_${it.externalTrack?.url.orEmpty()}" }, contentType = { "track_row" }) { sub ->
                            SelectableTrackRow(
                                label = sub.label,
                                subtitle = sub.originLabel,
                                badge = subtitleFormatBadge(sub),
                                selected = uiState.activeSubtitleId == sub.id,
                                onClick = { onSelectSubtitle(sub) },
                            )
                        }
                    }
                }

                item(key = "sub_sync_row", contentType = "sync") {
                    SubtitleSyncStepper(delayMs = uiState.subtitleDelayMs, onDelayChange = onSubtitleDelayChange)
                }
            }
        }
    }
}
