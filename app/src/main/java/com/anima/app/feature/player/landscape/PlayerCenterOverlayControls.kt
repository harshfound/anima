package com.anima.app.feature.player.landscape

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.theme.AnimaColors

internal enum class CenterPlaybackState {
    INITIAL_RESOLVING,
    SWITCHING_STREAM,
    BUFFERING,
    READY,
}

@Composable
internal fun LockedOverlayPill(
    visible: Boolean,
    safeInsets: Modifier,
    onToggleLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(safeInsets)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xE60E0E0E))
                    .border(0.75.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onToggleLock)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = "Unlock screen",
                    tint = AnimaColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Tap to Unlock",
                    style = MaterialTheme.typography.labelMedium,
                    color = AnimaColors.TextPrimary,
                )
            }
        }
    }
}

@Composable
internal fun CenterTransportControls(
    isLandscape: Boolean,
    isPlaying: Boolean,
    showPlayPause: Boolean,
    onSeekBy: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seekIconSize = if (isLandscape) 34.dp else 28.dp
    val seekTouchSize = if (isLandscape) 52.dp else 48.dp
    val playIconSize = if (isLandscape) 54.dp else 44.dp
    val playTouchSize = if (isLandscape) 68.dp else 60.dp

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 52.dp else 36.dp),
    ) {
        WeightlessTransportButton(touchSize = seekTouchSize, onClick = { onSeekBy(-10_000L) }) {
            Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White, modifier = Modifier.size(seekIconSize))
        }
        if (showPlayPause) {
            WeightlessTransportButton(touchSize = playTouchSize, onClick = onTogglePlayPause) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(playIconSize),
                )
            }
        } else {
            Spacer(Modifier.size(playTouchSize))
        }
        WeightlessTransportButton(touchSize = seekTouchSize, onClick = { onSeekBy(10_000L) }) {
            Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(seekIconSize))
        }
    }
}

@Composable
internal fun BoxScope.CenterLoadingIndicator(centerState: CenterPlaybackState) {
    when (centerState) {
        CenterPlaybackState.INITIAL_RESOLVING,
        CenterPlaybackState.SWITCHING_STREAM -> {
            val statusText = if (centerState == CenterPlaybackState.SWITCHING_STREAM) "Switching stream…" else "Finding streams…"
            Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
        }
        CenterPlaybackState.BUFFERING -> {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(34.dp),
            )
        }
        CenterPlaybackState.READY -> Unit
    }
}
