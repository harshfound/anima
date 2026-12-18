package com.anima.app.feature.player.sheets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.playback.StreamLabelSanitizer
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.state.StreamSizeState

private val SheetBg = Color(0xFF0D0D0D)
private val CardBg = Color(0xFF151515)
private val CardSelectedBg = Color(0xFF202020)
private val ChipUnselectedBg = Color(0xFF1B1B1B)
private val GroupBadgeBg = Color(0xFF262626)
private val FormatPillBg = Color(0xFF1E1E1E)
private val SegmentedContainerBg = Color(0xFF1A1A1A)
private val SegmentedActiveBg = Color(0xFF2E2E2E)
private val LiveDotGreen = Color(0xFF34D399)
private val HardsubGold = Color(0xFFE5B84B)
private val HardsubGoldBg = Color(0x24E5B84B)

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

    val visibleGroups = if (selectedAddonId == null) {
        uiState.providerGroups
    } else {
        uiState.providerGroups.filter { it.addonId == selectedAddonId }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Streams",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
                Text(
                    text = "${uiState.streams.size}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.40f),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StreamsSubDubToggle(
                    activeCategory = uiState.category,
                    availableCategories = uiState.availableCategories,
                    onSelect = onSwitchCategory,
                )
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (uiState.providerGroups.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
            ) {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "filter_all") {
                        AddonFilterChip(
                            label = "All",
                            selected = selectedAddonId == null,
                            isPlaying = false,
                            isLoading = false,
                            isEmpty = false,
                            onClick = { selectedAddonId = null },
                        )
                    }
                    items(uiState.providerGroups, key = { "filter_${it.addonId}" }) { group ->
                        val isPlayingAddon = group.servers.any { it.isSelected } ||
                            (uiState.activeAddonId == group.addonId && uiState.activeStream != null && !uiState.isAutoBestStream)
                        AddonFilterChip(
                            label = StreamLabelSanitizer.addonDisplayName(group.addonName, group.addonId),
                            selected = selectedAddonId == group.addonId,
                            isPlaying = isPlayingAddon,
                            isLoading = group.isLoading,
                            isEmpty = group.servers.isEmpty() && !group.isLoading,
                            onClick = {
                                selectedAddonId = if (selectedAddonId == group.addonId) null else group.addonId
                            },
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(20.dp)
                        .height(34.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, SheetBg),
                            ),
                        ),
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedAddonId == null && uiState.streams.isNotEmpty()) {
                item(key = "srv_auto_best", contentType = "auto_best") {
                    AutoBestToggleStrip(
                        isEnabled = uiState.isAutoBestStream,
                        onToggle = {
                            if (!uiState.isAutoBestStream) {
                                onSelectAutoBest()
                            } else {
                                uiState.activeStream?.let(onSelectStream)
                            }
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = StreamLabelSanitizer.addonDisplayName(group.addonName, group.addonId).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.5.sp,
                                    ),
                                    color = Color.White.copy(alpha = 0.45f),
                                )
                                if (group.isLoading) {
                                    CircularProgressIndicator(
                                        color = Color.White.copy(alpha = 0.75f),
                                        strokeWidth = 1.5.dp,
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = group.servers,
                        key = { "${group.addonId}_${it.stream.streamId}_${it.stream.server}_${it.stream.url.hashCode()}" },
                        contentType = { "server_card" },
                    ) { card ->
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

@Composable
private fun StreamsSubDubToggle(
    activeCategory: PlayCategory,
    availableCategories: List<PlayCategory>,
    onSelect: (PlayCategory) -> Unit,
) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(SegmentedContainerBg)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(PlayCategory.SUB, PlayCategory.DUB).forEach { cat ->
            val selected = activeCategory == cat
            val available = cat in availableCategories
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (selected) SegmentedActiveBg else Color.Transparent)
                    .clickable(enabled = available, role = Role.Tab) { onSelect(cat) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cat.name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = when {
                        selected -> Color.White
                        available -> Color.White.copy(alpha = 0.55f)
                        else -> Color.White.copy(alpha = 0.25f)
                    },
                )
            }
        }
    }
}

@Composable
private fun AddonFilterChip(
    label: String,
    selected: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    isEmpty: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .alpha(if (isEmpty && !selected) 0.38f else 1f)
            .clip(CircleShape)
            .background(if (selected) Color.White else ChipUnselectedBg)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = if (selected) Color.Black else Color.White,
                strokeWidth = 1.4.dp,
                modifier = Modifier.size(10.dp),
            )
        } else if (isPlaying) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(LiveDotGreen),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.80f),
            maxLines = 1,
        )
    }
}

@Composable
private fun AutoBestToggleStrip(
    isEnabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Auto-Best",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White,
                maxLines = 1,
            )
            if (isEnabled) {
                Text(
                    text = "· Best available source",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.50f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        MonochromeTogglePill(checked = isEnabled)
    }
}

@Composable
private fun MonochromeTogglePill(checked: Boolean) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color.White else Color(0xFF2A2A2A),
        animationSpec = tween(160),
        label = "toggle_track",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color.Black else Color(0xFF888888),
        animationSpec = tween(160),
        label = "toggle_thumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = tween(160),
        label = "toggle_offset",
    )
    Box(
        modifier = Modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(18.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
private fun StreamCardShimmerSkeleton() {
    val transition = rememberInfiniteTransition(label = "stream_shimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "stream_shimmer_x",
    )
    val brush = Brush.linearGradient(
        colors = listOf(Color(0xFF141414), Color(0xFF1E1E1E), Color(0xFF141414)),
        start = Offset(shift - 300f, 0f),
        end = Offset(shift, 0f),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(brush)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(14.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.32f)
                .height(10.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.06f)),
        )
    }
}

@Composable
private fun ExtensionStreamCard(
    stream: StreamSource,
    isSelected: Boolean,
    isSwitching: Boolean,
    sizeState: StreamSizeState?,
    onClick: () -> Unit,
) {
    val groupTag = stream.serverGroup?.trim()?.takeIf { it.isNotEmpty() }
    val serverLabel = StreamLabelSanitizer.formatServerName(stream)
    val qualityText = stream.quality.trim().ifBlank { "auto" }
    val protocolTag = stream.format.name
    val isHardsub = stream.presentation == StreamPresentation.HARDSUB

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(if (isSelected) CardSelectedBg else CardBg)
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.07f),
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (groupTag != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(GroupBadgeBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = groupTag,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    text = serverLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = qualityText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 1,
                )
                if (isSwitching) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 1.6.dp,
                        modifier = Modifier.size(14.dp),
                    )
                } else if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(5.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(FormatPillBg)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text(
                    text = protocolTag,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.50f),
                    maxLines = 1,
                )
            }
            if (sizeState is StreamSizeState.Ready) {
                Text(
                    text = sizeState.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            } else if (sizeState is StreamSizeState.Probing) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                )
            }
            if (isHardsub) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(HardsubGoldBg)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "HARDSUB",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = HardsubGold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
