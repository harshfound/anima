package com.anima.app.feature.details.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.EpisodeRowShimmer
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.components.SkeletonBlock
import com.anima.app.core.designsystem.components.skeleton
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
internal fun DetailsLoadingState() {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().height(380.dp).skeleton(RectangleShape)) {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.55f to AnimaColors.Background.copy(alpha = 0.55f),
                        1.0f to AnimaColors.Background,
                    ),
                ),
            )
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBlock(modifier = Modifier.fillMaxWidth(0.56f), height = 38.dp, cornerRadius = 8.dp)
                SkeletonBlock(width = 160.dp, height = 14.dp, cornerRadius = 6.dp)
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 50.dp, cornerRadius = 999.dp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                repeat(4) { Box(modifier = Modifier.size(44.dp).skeleton(CircleShape)) }
            }
            SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 14.dp, cornerRadius = 6.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.82f), height = 14.dp, cornerRadius = 6.dp)
        }
        Spacer(modifier = Modifier.height(10.dp))
        repeat(3) { EpisodeRowShimmer() }
    }
}

@Composable
internal fun DetailsErrorState(message: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodyLarge, color = AnimaColors.TextSecondary)
            MonochromePill(text = "Retry", tone = PillTone.Selected, onClick = onRetry)
        }
    }
}
