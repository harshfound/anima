@file:OptIn(ExperimentalMaterial3Api::class)

package com.anima.app.feature.settings.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.feature.settings.components.AnimaSettingsRipple
import com.anima.app.feature.settings.components.SettingsSwitchRow
import com.anima.app.navigation.AnimaRoute
import com.anima.app.navigation.bar.AnimaBottomBar
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Composable
internal fun NavigationBarSettingsSheet(
    selectedStyle: NavBarStyle,
    glowEnabled: Boolean,
    onStyleSelected: (NavBarStyle) -> Unit,
    onGlowChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var previewRoute by remember { mutableStateOf<AnimaRoute>(AnimaRoute.Home) }
    val previewHaze = rememberHazeState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AnimaColors.SurfaceLow,
        contentColor = AnimaColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            CompositionLocalProvider(LocalRippleConfiguration provides AnimaSettingsRipple) {
                Text(
                    text = "Navigation Bar",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap or drag across the preview bar to test the feel",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextMuted,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(116.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(0.5.dp, AnimaColors.HairlineBorder, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .hazeSource(previewHaze)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF0E141B),
                                        Color(0xFF1A1D24),
                                        Color(0xFF09090B),
                                    ),
                                ),
                            ),
                    )
                    AnimaBottomBar(
                        currentRoute = previewRoute,
                        navBarStyle = selectedStyle,
                        hazeState = previewHaze,
                        glowEnabled = glowEnabled,
                        onSelectRoute = { previewRoute = it },
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                NavBarStyle.entries.forEachIndexed { index, style ->
                    val selected = style == selectedStyle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clickable(role = Role.RadioButton) { onStyleSelected(style) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = style.displayLabel,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = AnimaColors.TextPrimary,
                            )
                            Text(
                                text = styleDescription(style),
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextMuted,
                            )
                        }
                        if (selected) {
                            Icon(
                                painter = painterResource(AnimaIcons.Check),
                                contentDescription = "Selected",
                                tint = AnimaColors.PrimaryAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (index < NavBarStyle.entries.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            thickness = 0.5.dp,
                            color = AnimaColors.HairlineBorderSubtle,
                        )
                    }
                }

                AnimatedVisibility(visible = selectedStyle != NavBarStyle.DOCKED) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = AnimaColors.HairlineBorderSubtle)
                        SettingsSwitchRow(
                            title = "Liquid Glass Glow",
                            subtitle = "Refractive edge highlight and touch aura on floating pill",
                            checked = glowEnabled,
                            onCheckedChange = onGlowChanged,
                        )
                    }
                }
            }
        }
    }
}

private fun styleDescription(style: NavBarStyle): String = when (style) {
    NavBarStyle.ADAPTIVE -> "Floating pill that collapses labels while scrolling"
    NavBarStyle.EXPANDED -> "Floating pill with labels always visible"
    NavBarStyle.COMPACT -> "Sleek icon-only floating pill"
    NavBarStyle.DOCKED -> "Edge-to-edge OLED glass bar with Jelly pill"
}
