package com.anima.app.feature.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.components.SkeletonBlock
import com.anima.app.core.designsystem.components.skeleton
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
internal fun ScheduleStatusMessage(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = AnimaColors.TextSecondary,
            )
            if (actionLabel != null && onAction != null) {
                MonochromePill(
                    text = actionLabel,
                    tone = PillTone.Selected,
                    onClick = onAction,
                )
            }
        }
    }
}

@Composable
internal fun ScheduleRowShimmer() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(0.6.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SkeletonBlock(width = 42.dp, height = 14.dp, cornerRadius = 4.dp)
            SkeletonBlock(width = 30.dp, height = 18.dp, cornerRadius = 99.dp)
        }
        Box(
            modifier = Modifier
                .width(54.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .skeleton(RoundedCornerShape(8.dp)),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.78f), height = 15.dp, cornerRadius = 4.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.50f), height = 11.dp, cornerRadius = 4.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBlock(width = 58.dp, height = 18.dp, cornerRadius = 5.dp)
                SkeletonBlock(width = 44.dp, height = 18.dp, cornerRadius = 5.dp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleDatePickerDialog(
    initialSelectedMillis: Long,
    onDismiss: () -> Unit,
    onSelectDate: (Long) -> Unit,
) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialSelectedMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let(onSelectDate)
                    onDismiss()
                },
            ) {
                Text("Go to Date", color = AnimaColors.PrimaryAccent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AnimaColors.TextSecondary)
            }
        },
        colors = DatePickerDefaults.colors(containerColor = Color(0xFF141418)),
    ) {
        DatePicker(
            state = pickerState,
            colors = DatePickerDefaults.colors(
                containerColor = Color(0xFF141418),
                titleContentColor = AnimaColors.TextPrimary,
                headlineContentColor = AnimaColors.TextPrimary,
                weekdayContentColor = AnimaColors.TextMuted,
                dayContentColor = AnimaColors.TextPrimary,
                selectedDayContainerColor = AnimaColors.PrimaryAccent,
                selectedDayContentColor = AnimaColors.OnPrimary,
                todayDateBorderColor = AnimaColors.PrimaryAccent,
                todayContentColor = AnimaColors.PrimaryAccent,
            ),
        )
    }
}
