package com.anima.app.feature.details.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.WatchlistStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchlistPickerSheet(
    currentStatus: WatchlistStatus?,
    onSelectStatus: (WatchlistStatus?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AnimaColors.SurfaceLow,
        contentColor = AnimaColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Library Status",
                style = MaterialTheme.typography.titleLarge,
                color = AnimaColors.TextPrimary,
            )
            WatchlistStatus.entries.forEach { status ->
                val selected = currentStatus == status
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) AnimaColors.SurfaceHigh else AnimaColors.Surface)
                        .border(
                            1.dp,
                            if (selected) AnimaColors.PrimaryAccent else AnimaColors.HairlineBorder,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelectStatus(status) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = AnimaColors.TextPrimary,
                    )
                    if (selected) {
                        Icon(
                            painter = painterResource(AnimaIcons.Check),
                            contentDescription = null,
                            tint = AnimaColors.PrimaryAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (currentStatus != null) {
                TextButton(
                    onClick = { onSelectStatus(null) },
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = "Remove from Library",
                        color = AnimaColors.SemanticError,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
