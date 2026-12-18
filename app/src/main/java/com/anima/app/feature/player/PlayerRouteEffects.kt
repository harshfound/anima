package com.anima.app.feature.player

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.anima.app.core.playback.PipHelper
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.feature.player.state.PlaybackDrawer
import com.anima.app.feature.player.state.PlayerEffect
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.state.PlayerViewModel
import kotlinx.coroutines.delay

@Composable
internal fun rememberLocalSubtitlePicker(
    context: Context,
    onSubtitlePicked: (uriString: String, displayName: String?) -> Unit,
) = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
) { uri: Uri? ->
    if (uri != null) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        onSubtitlePicked(uri.toString(), resolveDocumentDisplayName(context, uri))
    }
}

@Composable
internal fun PlayerRouteSideEffects(
    args: PlayerLaunchArgs,
    uiState: PlayerUiState,
    isLandscape: Boolean,
    isScrubbing: Boolean,
    brightnessFraction: Float,
    context: Context,
    activity: ComponentActivity?,
    view: View,
    lifecycleOwner: LifecycleOwner,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
) {
    val currentAspectRatio by rememberUpdatedState(uiState.videoAspectRatio)
    val currentOnBack by rememberUpdatedState(onBack)

    LaunchedEffect(args) { viewModel.load(args) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlayerEffect.ShowToast -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                }
                PlayerEffect.NavigateBack -> currentOnBack()
                PlayerEffect.EnterPip -> activity?.let {
                    PipHelper.enterPip(it, currentAspectRatio)
                }
                is PlayerEffect.EpisodeChanged -> Unit
            }
        }
    }

    LaunchedEffect(
        uiState.showControls,
        uiState.isPlaying,
        uiState.activeDrawer,
        uiState.isScreenLocked,
        uiState.controlsInteractionTick,
        isScrubbing,
    ) {
        if (uiState.showControls &&
            uiState.isPlaying &&
            uiState.activeDrawer == PlaybackDrawer.NONE &&
            !isScrubbing
        ) {
            delay(if (uiState.isScreenLocked) 2_500L else 4_000L)
            viewModel.setControlsVisible(false)
        }
    }

    LaunchedEffect(isLandscape, uiState.isInPipMode, brightnessFraction) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        val target = if (isLandscape && !uiState.isInPipMode) {
            brightnessFraction.coerceIn(0.02f, 1.0f)
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        if (lp.screenBrightness != target) {
            lp.screenBrightness = target
            window.attributes = lp
        }
    }

    LaunchedEffect(isLandscape) {
        if (!isLandscape && activity?.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) {
            delay(600L)
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(isLandscape, uiState.isInPipMode) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (isLandscape && !uiState.isInPipMode) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(uiState.videoAspectRatio, uiState.isPlaying, uiState.isScreenLocked, uiState.isLoading, uiState.errorMessage) {
        activity?.let {
            PipHelper.updatePipParams(
                activity = it,
                aspectRatioFloat = uiState.videoAspectRatio,
                autoEnter = uiState.isPlaying && !uiState.isScreenLocked && !uiState.isLoading && uiState.errorMessage == null,
            )
        }
    }

    DisposableEffect(activity) {
        val unregisterPip = activity?.let {
            PipHelper.observePipMode(it) { inPip -> viewModel.setPipMode(inPip) }
        }
        onDispose {
            unregisterPip?.invoke()
            activity?.let { act ->
                runCatching {
                    PipHelper.updatePipParams(act, autoEnter = false)
                    val lp = act.window.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    act.window.attributes = lp
                    WindowCompat.getInsetsController(act.window, view).show(WindowInsetsCompat.Type.systemBars())
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.onPauseOrExit()
                Lifecycle.Event.ON_STOP -> {
                    val inPip = activity?.isInPictureInPictureMode == true
                    if (!inPip) viewModel.pause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            uiState.activeDrawer != PlaybackDrawer.NONE -> viewModel.openDrawer(PlaybackDrawer.NONE)
            uiState.isScreenLocked -> viewModel.setControlsVisible(true)
            isLandscape -> {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
            else -> {
                viewModel.onPauseOrExit()
                onBack()
            }
        }
    }
}

internal fun readSystemBrightnessFraction(context: Context): Float = runCatching {
    val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
    (raw / 255f).coerceIn(0.05f, 1.0f)
}.getOrDefault(0.5f)

internal fun resolveDocumentDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
    }
}.getOrNull()
