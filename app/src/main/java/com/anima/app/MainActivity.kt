package com.anima.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.anima.app.core.network.RepoDeepLinkParseResult
import com.anima.app.core.network.RepoDeepLinkValidator
import com.anima.app.core.network.SsrfGuard
import com.anima.app.core.playback.PipHelper
import com.anima.app.core.designsystem.theme.AnimaTheme
import com.anima.app.navigation.AnimaNavHost
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val ssrfGuard: SsrfGuard by inject()

    private var isPlayerDestinationActive: Boolean = false
    private var pendingDeepLinkRepoUrl by mutableStateOf<String?>(null)
    private var deepLinkErrorMessage by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        handleDeepLinkIntent(intent)

        setContent {
            AnimaTheme {
                AnimaNavHost(
                    pendingRepoUrl = pendingDeepLinkRepoUrl,
                    deepLinkError = deepLinkErrorMessage,
                    onConsumePendingRepoUrl = { pendingDeepLinkRepoUrl = null },
                    onConsumeDeepLinkError = { deepLinkErrorMessage = null },
                    onPlayerRouteChanged = { active ->
                        isPlayerDestinationActive = active
                        if (!active) {
                            PipHelper.updatePipParams(this@MainActivity, autoEnter = false)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!isPlayerDestinationActive) {
            PipHelper.updatePipParams(this, autoEnter = false)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlayerDestinationActive && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            PipHelper.enterPip(this)
        }
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val rawUri = intent?.dataString ?: return
        when (val result = RepoDeepLinkValidator.parseDeepLink(rawUri, ssrfGuard)) {
            is RepoDeepLinkParseResult.Valid -> {
                pendingDeepLinkRepoUrl = result.repoUrl
                deepLinkErrorMessage = null
                intent.data = null
            }
            is RepoDeepLinkParseResult.Invalid -> {
                pendingDeepLinkRepoUrl = null
                deepLinkErrorMessage = result.reason
                intent.data = null
            }
            RepoDeepLinkParseResult.NotAddRepoLink -> Unit
        }
    }
}
