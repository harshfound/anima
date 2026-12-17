package com.anima.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.core.net.toUri
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.AnimaTheme

/**
 * Isolated crash recovery screen (`:crash` process) letting users copy or report diagnostics locally.
 */
class CrashActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val report = intent?.getStringExtra(EXTRA_REPORT)
            ?: "Anima ${BuildConfig.VERSION_NAME} encountered an unexpected error."

        setContent {
            AnimaTheme {
                CrashScreen(
                    report = report,
                    onRestartApp = {
                        val launch = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        }
                        startActivity(launch)
                        finish()
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_REPORT = "extra_crash_report"
        internal const val GITHUB_ISSUES_URL = "https://github.com/rawsilex/anima/issues/new"
    }
}

@Composable
private fun CrashScreen(
    report: String,
    onRestartApp: () -> Unit,
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Something went wrong",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextPrimary,
        )
        Text(
            text = "Anima closed unexpectedly. No crash data was sent anywhere—you can copy the log below or share it on GitHub.",
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextSecondary,
        )

        Surface(
            color = AnimaColors.SurfaceLow,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AnimaColors.HairlineBorder),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text(
                    text = report,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = AnimaColors.TextSecondary,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Anima Crash Log", report))
                    copied = true
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = if (copied) "Copied!" else "Copy Crash Log",
                    color = AnimaColors.TextPrimary,
                )
            }

            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Anima Crash Log", report))
                    val uri = CrashActivity.GITHUB_ISSUES_URL.toUri()
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("Report on GitHub", color = AnimaColors.TextPrimary)
            }
        }

        Button(
            onClick = onRestartApp,
            colors = ButtonDefaults.buttonColors(
                containerColor = AnimaColors.PrimaryAccent,
                contentColor = AnimaColors.OnPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Restart Anima", fontWeight = FontWeight.SemiBold)
        }
    }
}
