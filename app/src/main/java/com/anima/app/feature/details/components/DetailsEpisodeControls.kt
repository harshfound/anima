package com.anima.app.feature.details.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.feature.details.state.DetailsTab
import com.anima.app.feature.details.state.SeasonRelationChip

@Composable
internal fun UnderlineTabBar(
    activeTab: DetailsTab,
    hasRecommendations: Boolean,
    onSelectTab: (DetailsTab) -> Unit,
) {
    val tabs = if (hasRecommendations) DetailsTab.entries else listOf(DetailsTab.EPISODES)

    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            tabs.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                        color = if (selected) AnimaColors.TextPrimary else AnimaColors.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (selected) AnimaColors.PrimaryAccent else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
    }
}

@Composable
internal fun EpisodeHeaderControls(
    episodeCount: Int,
    activeRangeLabel: String?,
    mainSeasons: List<SeasonRelationChip>,
    hasExtraSeasonsSheet: Boolean,
    sortDescending: Boolean,
    compactGridMode: Boolean,
    showSortMenu: Boolean,
    onSelectSeason: (String) -> Unit,
    onOpenSeasonPicker: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onDismissSortMenu: () -> Unit,
    onSelectSortOrder: (Boolean) -> Unit,
    onToggleGridMode: () -> Unit,
    onRefreshEpisodes: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220))
            .padding(top = 10.dp),
    ) {
        if (mainSeasons.size > 1) {
            SeasonSelectorStrip(
                mainSeasons = mainSeasons,
                hasExtraSeasonsSheet = hasExtraSeasonsSheet,
                onSelectSeason = onSelectSeason,
                onOpenSeasonPicker = onOpenSeasonPicker,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (episodeCount == 1) "1 Episode" else "$episodeCount Episodes",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                )
                if (!activeRangeLabel.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .animaPressScale(pressedScale = 0.95f, onClick = onOpenSeasonPicker)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(activeRangeLabel, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = AnimaColors.TextPrimary)
                        Icon(painterResource(AnimaIcons.ChevronDown), "Select episode range", tint = AnimaColors.TextSecondary, modifier = Modifier.size(12.dp))
                    }
                } else if (mainSeasons.size <= 1 && hasExtraSeasonsSheet) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .animaPressScale(pressedScale = 0.95f, onClick = onOpenSeasonPicker)
                            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("Related", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = AnimaColors.TextPrimary)
                        Icon(painterResource(AnimaIcons.ChevronRight), "View related movies and specials", tint = AnimaColors.TextSecondary, modifier = Modifier.size(12.dp))
                    }
                }
            }

            Box {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onOpenSortMenu)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(painterResource(AnimaIcons.Sort), "Sort and view options", tint = AnimaColors.TextPrimary, modifier = Modifier.size(16.dp))
                    Text(
                        text = buildString {
                            append(if (sortDescending) "Newest" else "Oldest")
                            if (compactGridMode) append(" · Grid")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = AnimaColors.TextSecondary,
                    )
                }

                DropdownMenu(expanded = showSortMenu, onDismissRequest = onDismissSortMenu, containerColor = AnimaColors.SurfaceHigh) {
                    DropdownMenuItem(
                        text = { Text("Oldest first (1 → N)", color = if (!sortDescending) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary) },
                        onClick = { onSelectSortOrder(false) },
                    )
                    DropdownMenuItem(
                        text = { Text("Newest first (N → 1)", color = if (sortDescending) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary) },
                        onClick = { onSelectSortOrder(true) },
                    )
                    DropdownMenuItem(
                        text = { Text(if (compactGridMode) "Switch to List view" else "Switch to Grid view", color = AnimaColors.TextPrimary) },
                        onClick = onToggleGridMode,
                    )
                    DropdownMenuItem(
                        text = { Text("Refresh episodes", color = AnimaColors.TextPrimary) },
                        onClick = onRefreshEpisodes,
                    )
                }
            }
        }
    }
}
