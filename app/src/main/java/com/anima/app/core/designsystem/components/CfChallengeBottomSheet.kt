package com.anima.app.core.designsystem.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.network.CfChallengePrompt
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CfChallengeBottomSheet(
    prompt: CfChallengePrompt,
) {
    var pageFinished by remember(prompt.id) { mutableStateOf(false) }
    var webViewRef by remember(prompt.id) { mutableStateOf<WebView?>(null) }

    LaunchedEffect(prompt.id) {
        val cookieManager = CookieManager.getInstance()
        while (true) {
            val view = webViewRef
            val rawCookies = cookieManager.getCookie(prompt.url).orEmpty()
            val title = view?.title.orEmpty()
            val hasClearance = rawCookies.contains("${prompt.waitForCookie}=")
            val clearedPage = pageFinished &&
                title.isNotBlank() &&
                !title.contains("Just a moment", ignoreCase = true) &&
                !title.contains("Attention Required", ignoreCase = true)
            if (hasClearance || clearedPage) {
                prompt.onSolved(
                    rawCookies,
                    view?.url ?: prompt.url,
                    view?.settings?.userAgentString ?: prompt.userAgent,
                )
                break
            }
            delay(350L)
        }
    }

    DisposableEffect(prompt.id) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = { prompt.onDismissed() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AnimaColors.SurfaceLow,
        contentColor = AnimaColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = AnimaColors.TextPrimary,
                    )
                    Text(
                        text = prompt.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextSecondary,
                    )
                }
                TextButton(
                    onClick = { prompt.onDismissed() },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(12.dp)),
                factory = { ctx ->
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    WebView(ctx).apply {
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        if (prompt.userAgent.isNotBlank()) {
                            settings.userAgentString = prompt.userAgent
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageFinished = true
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                // Continue polling; user may retry or dismiss.
                            }
                        }
                        loadUrl(prompt.url)
                        webViewRef = this
                    }
                },
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
