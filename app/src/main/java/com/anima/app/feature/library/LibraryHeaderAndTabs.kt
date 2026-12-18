package com.anima.app.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaGlassIconButton
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import java.util.Locale

@Composable
internal fun LibraryTopHeader(
    summaryText: String,
    state: LibraryUiState,
    onToggleSearch: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onCycleSort: () -> Unit,
    onToggleViewMode: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = AnimaColors.TextPrimary,
            )
            if (summaryText.isNotBlank()) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = AnimaColors.TextSecondary,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimaGlassIconButton(
                iconRes = if (state.isSearchVisible) AnimaIcons.Close else AnimaIcons.Search,
                contentDescription = "Search Library",
                active = state.isSearchVisible,
                size = 48.dp,
                iconSize = 18.dp,
                onClick = onToggleSearch,
            )

            if (state.selectedTab == LibraryTab.HISTORY && state.historyEntries.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(AnimaColors.SemanticError.copy(alpha = 0.12f))
                        .border(0.6.dp, AnimaColors.SemanticError.copy(alpha = 0.35f), CircleShape)
                        .clickable(onClick = onRequestClearHistory)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.SemanticError,
                    )
                }
            } else if (state.selectedTab == LibraryTab.WATCHLIST) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable(onClick = onCycleSort)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painter = painterResource(AnimaIcons.Sort),
                        contentDescription = "Sort",
                        tint = AnimaColors.TextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = state.sort.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                    )
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable(onClick = onToggleViewMode)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (state.isGridView) "List" else "Grid",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LibrarySearchField(
    visible: Boolean,
    query: String,
    selectedTabLabel: String,
    onQueryChange: (String) -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Filter ${selectedTabLabel.lowercase(Locale.US)} by title...",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextMuted,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = AnimaColors.TextPrimary),
                cursorBrush = SolidColor(AnimaColors.PrimaryAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun LibraryUnderlineTabBar(
    selectedTab: LibraryTab,
    tabCounts: Map<LibraryTab, Int>,
    onSelectTab: (LibraryTab) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            LibraryTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                val count = tabCounts[tab] ?: 0
                val label = if (count > 0) "${tab.label} ($count)" else tab.label
                Column(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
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
        HorizontalDivider(thickness = 0.5.dp, color = AnimaColors.HairlineBorderSubtle)
    }
}

@Composable
internal fun LibraryEmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = AnimaColors.TextMuted,
            )
        }
    }
}
