package com.anima.app.feature.player.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaFilterChip
import com.anima.app.core.designsystem.components.AnimaSegmentedSwitch
import com.anima.app.core.designsystem.components.SegmentedOption
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.feature.player.state.PlayerUiState
import java.util.Locale

private val SheetBg = Color(0xFF0D0D0D)
private val ChipUnselectedBg = Color(0xFF1B1B1B)
private val LiveDotGreen = Color(0xFF34D399)

@Composable
internal fun ServerPickerContent(
    uiState: PlayerUiState,
    onSwitchCategory: (PlayCategory) -> Unit,
    onSelectAutoBest: () -> Unit,
    onSelectStream: (StreamSource) -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    var selectedAddonId by rememberSaveable { mutableStateOf<String?>(null) }
    val visibleGroups = remember(uiState.providerGroups, selectedAddonId) {
        if (selectedAddonId == null) uiState.providerGroups
        else uiState.providerGroups.filter { it.addonId == selectedAddonId }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Streams",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
                Text(
                    text = "${uiState.streams.size}",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.40f),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimaSegmentedSwitch(
                    options = listOf(PlayCategory.SUB, PlayCategory.DUB).map { cat ->
                        SegmentedOption(value = cat, label = cat.name, enabled = cat in uiState.availableCategories)
                    },
                    selectedValue = uiState.category,
                    onSelect = onSwitchCategory,
                )
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (uiState.providerGroups.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "filter_all") {
                        AnimaFilterChip(
                            label = "All",
                            selected = selectedAddonId == null,
                            onClick = { selectedAddonId = null },
                            modifier = Modifier.height(34.dp),
                            selectedContainerColor = Color.White,
                            unselectedContainerColor = ChipUnselectedBg,
                            selectedContentColor = Color.Black,
                            unselectedContentColor = Color.White.copy(alpha = 0.80f),
                            selectedBorderColor = null,
                            unselectedBorderColor = null,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            textStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                        )
                    }
                    items(uiState.providerGroups, key = { "filter_${it.addonId}" }) { group ->
                        val isPlayingAddon = group.servers.any { it.isSelected } ||
                            (uiState.activeAddonId == group.addonId && uiState.activeStream != null && !uiState.isAutoBestStream)
                        val isEmpty = group.servers.isEmpty() && !group.isLoading
                        val isSelected = selectedAddonId == group.addonId
                        AnimaFilterChip(
                            label = StreamFormatting.addonDisplayName(group.addonName, group.addonId),
                            selected = isSelected,
                            onClick = { selectedAddonId = if (isSelected) null else group.addonId },
                            modifier = Modifier.height(34.dp).alpha(if (isEmpty && !isSelected) 0.38f else 1f),
                            selectedContainerColor = Color.White,
                            unselectedContainerColor = ChipUnselectedBg,
                            selectedContentColor = Color.Black,
                            unselectedContentColor = Color.White.copy(alpha = 0.80f),
                            selectedBorderColor = null,
                            unselectedBorderColor = null,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            textStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                            leadingContent = when {
                                group.isLoading -> {
                                    {
                                        CircularProgressIndicator(
                                            color = if (isSelected) Color.Black else Color.White,
                                            strokeWidth = 1.4.dp,
                                            modifier = Modifier.size(10.dp),
                                        )
                                    }
                                }
                                isPlayingAddon -> {
                                    { Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(LiveDotGreen)) }
                                }
                                else -> null
                            },
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(20.dp)
                        .height(34.dp)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent, SheetBg))),
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedAddonId == null && uiState.streams.isNotEmpty()) {
                item(key = "srv_auto_best", contentType = "auto_best") {
                    AutoBestToggleStrip(
                        isEnabled = uiState.isAutoBestStream,
                        onToggle = {
                            if (!uiState.isAutoBestStream) onSelectAutoBest()
                            else uiState.activeStream?.let(onSelectStream)
                        },
                    )
                }
            }

            if (uiState.isResolvingStreams && uiState.streams.isEmpty()) {
                items(4, key = { "shimmer_stream_$it" }) {
                    StreamCardShimmerSkeleton()
                }
            } else {
                visibleGroups.forEach { group ->
                    if (selectedAddonId == null && (group.servers.isNotEmpty() || group.isLoading)) {
                        item(key = "srv_hdr_${group.addonId}", contentType = "group_hdr") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = StreamFormatting.addonDisplayName(group.addonName, group.addonId).uppercase(Locale.ROOT),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp),
                                    color = Color.White.copy(alpha = 0.45f),
                                )
                                if (group.isLoading) {
                                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.75f), strokeWidth = 1.5.dp, modifier = Modifier.size(11.dp))
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = group.servers,
                        key = { idx, card -> "${group.addonId}_${idx}_${card.stream.streamId}_${card.stream.url.hashCode()}" },
                        contentType = { _, _ -> "server_card" },
                    ) { _, card ->
                        ExtensionStreamCard(
                            stream = card.stream,
                            isSelected = card.isSelected,
                            isSwitching = uiState.switchingStreamUrl == card.stream.url,
                            sizeState = uiState.streamSizes[card.stream.url],
                            onClick = { onSelectStream(card.stream) },
                        )
                    }
                }
            }
        }
    }
}
