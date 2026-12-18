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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.feature.player.state.StreamSizeState

private val StreamCardBg = Color(0xFF151515)
private val StreamCardSelectedBg = Color(0xFF202020)
private val StreamGroupBadgeBg = Color(0xFF262626)
private val StreamFormatPillBg = Color(0xFF1E1E1E)
private val HardsubGold = Color(0xFFE5B84B)
private val HardsubGoldBg = Color(0x24E5B84B)

@Composable
internal fun AutoBestToggleStrip(
    isEnabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StreamCardBg)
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
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(
                text = "Auto-Best",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
            )
            if (isEnabled) {
                Text(
                    text = "· Optimal stream",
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
    val trackColor by animateColorAsState(if (checked) Color.White else Color(0xFF2A2A2A), tween(160), label = "toggle_track")
    val thumbColor by animateColorAsState(if (checked) Color.Black else Color(0xFF888888), tween(160), label = "toggle_thumb")
    val thumbOffset by animateDpAsState(if (checked) 18.dp else 0.dp, tween(160), label = "toggle_offset")
    Box(
        modifier = Modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(modifier = Modifier.offset(x = thumbOffset).size(18.dp).clip(CircleShape).background(thumbColor))
    }
}

@Composable
internal fun StreamCardShimmerSkeleton() {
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
        Box(modifier = Modifier.fillMaxWidth(0.55f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f)))
        Box(modifier = Modifier.fillMaxWidth(0.32f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.06f)))
    }
}

@Composable
internal fun ExtensionStreamCard(
    stream: StreamSource,
    isSelected: Boolean,
    isSwitching: Boolean,
    sizeState: StreamSizeState?,
    onClick: () -> Unit,
) {
    val groupTag = stream.serverGroup?.trim()?.takeIf { it.isNotEmpty() }
    val serverLabel = StreamFormatting.formatServerName(stream)
    val qualityText = stream.quality.trim().ifBlank { "auto" }
    val protocolTag = stream.format.name
    val isHardsub = stream.presentation == StreamPresentation.HARDSUB

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(if (isSelected) StreamCardSelectedBg else StreamCardBg)
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.07f),
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (groupTag != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(StreamGroupBadgeBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = groupTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    text = serverLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = qualityText,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 1,
                )
                if (isSwitching) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 1.6.dp, modifier = Modifier.size(14.dp))
                } else if (isSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(Modifier.height(5.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(StreamFormatPillBg)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text(
                    text = protocolTag,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.50f),
                    maxLines = 1,
                )
            }
            when (sizeState) {
                is StreamSizeState.Ready -> Text(
                    text = sizeState.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                )
                is StreamSizeState.Probing -> Box(
                    modifier = Modifier.width(36.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f)),
                )
                else -> Unit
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
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = HardsubGold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
