package com.anima.app.core.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import co.touchlab.kermit.Logger
import com.anima.app.core.datastore.PlaybackBandwidthStore
import com.anima.app.core.model.StreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates playback error classification, connectivity recovery, 15s failover hysteresis,
 * expired CDN stream refresh triggers, and buffering stall detection.
 */
@OptIn(UnstableApi::class)
internal class PlayerFailoverCoordinator(
    context: Context,
    private val bandwidthStore: PlaybackBandwidthStore,
    private val snapshot: MutableStateFlow<Media3PlaybackSnapshot>,
    private val events: MutableSharedFlow<PlayerManagerEvent>,
    private val managerScope: CoroutineScope,
    private val isReleased: () -> Boolean,
    private val onNetworkRecovered: () -> Unit,
    private val onFallbackComposeCues: (StreamSource, Long) -> Unit,
    private val onSwitchToNextSource: (StreamSource, Long) -> Unit,
) {
    private val log = Logger.withTag("PlayerFailoverCoordinator")
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var networkCallbackRegistered = false

    var rankedCandidates: List<StreamSource> = emptyList()
    val failedKeys = linkedSetOf<String>()
    val sameServerRefreshAttemptedKeys = hashSetOf<String>()

    @Volatile
    var firstFrameRendered: Boolean = false
    var lastKnownValidPositionMs: Long = 0L

    private var lastAutoSwitchElapsedMs: Long = 0L
    private var lastBufferingCheckPosMs: Long = -1L
    private var lastBufferingCheckBufMs: Long = -1L
    private var bufferingStallStartElapsedMs: Long = 0L

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (validated && !isReleased() && snapshot.value.waitingForNetwork) {
                managerScope.launch {
                    if (!isReleased() && snapshot.value.waitingForNetwork) {
                        log.i { "Network validated again; resuming paused stream without server switch" }
                        resetStallTracker()
                        snapshot.update { it.copy(waitingForNetwork = false, isBuffering = true, errorMessage = null) }
                        onNetworkRecovered()
                    }
                }
            }
        }
    }

    fun registerNetworkCallbackSafe() {
        val cm = connectivityManager ?: return
        if (networkCallbackRegistered) return
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, networkCallback)
            networkCallbackRegistered = true
        }
    }

    fun unregisterNetworkCallbackSafe() {
        val cm = connectivityManager ?: return
        if (!networkCallbackRegistered) return
        runCatching { cm.unregisterNetworkCallback(networkCallback) }
        networkCallbackRegistered = false
    }

    fun resetStallTracker(startNow: Boolean = true) {
        lastBufferingCheckPosMs = -1L
        lastBufferingCheckBufMs = -1L
        bufferingStallStartElapsedMs = if (startNow) SystemClock.elapsedRealtime() else 0L
    }

    fun evaluateBufferingStall(posMs: Long, bufMs: Long, isBufferingAndPlaying: Boolean) {
        if (!isBufferingAndPlaying) {
            bufferingStallStartElapsedMs = 0L
            if (snapshot.value.waitingForNetwork) {
                snapshot.update { it.copy(waitingForNetwork = false) }
            }
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (!bandwidthStore.hasValidatedInternet()) {
            if (!snapshot.value.waitingForNetwork) {
                snapshot.update { it.copy(waitingForNetwork = true) }
            }
            bufferingStallStartElapsedMs = now
            return
        }

        if (snapshot.value.waitingForNetwork) {
            snapshot.update { it.copy(waitingForNetwork = false) }
        }
        val activeTimeoutMs = if (firstFrameRendered) {
            Media3PlayerManager.MID_PLAYBACK_STALL_TIMEOUT_MS
        } else {
            Media3PlayerManager.STARTUP_STALL_TIMEOUT_MS
        }
        if (posMs != lastBufferingCheckPosMs || bufMs > lastBufferingCheckBufMs + 250L) {
            lastBufferingCheckPosMs = posMs
            lastBufferingCheckBufMs = bufMs
            bufferingStallStartElapsedMs = now
        } else if (bufferingStallStartElapsedMs > 0L && now - bufferingStallStartElapsedMs >= activeTimeoutMs) {
            resetStallTracker()
            val reason = if (firstFrameRendered) "MID_PLAYBACK_STALL" else "STARTUP_TIMEOUT"
            failoverToNextCandidate(reason = reason)
        }
    }

    fun handlePlaybackFailure(error: PlaybackException, canDisableGlAss: Boolean) {
        val current = snapshot.value.activeStream
        val resumePos = lastKnownValidPositionMs

        if (current != null && canDisableGlAss && isVideoEffectsError(error)) {
            log.w(error) { "VideoFrameProcessor failed with ASS GL effect; falling back to Compose cues" }
            onFallbackComposeCues(current, resumePos)
            return
        }

        if (!bandwidthStore.hasValidatedInternet()) {
            log.i { "Playback paused waiting for validated network without switching server" }
            resetStallTracker()
            snapshot.update { it.copy(isBuffering = true, waitingForNetwork = true, errorMessage = null) }
            return
        }

        val reason = classifyErrorReason(error)
        val isAuthOrGone = reason == "HTTP_403" || reason == "HTTP_404" || reason == "HTTP_410"
        if (current != null && firstFrameRendered && isAuthOrGone) {
            val streamKey = StreamSelector.streamIdentityKey(current)
            if (sameServerRefreshAttemptedKeys.add(streamKey)) {
                log.i { "CDN URL expired/403 mid-playback for ${current.server}; attempting same-server refresh" }
                managerScope.launch { events.emit(PlayerManagerEvent.StreamsExpired) }
                return
            }
        }

        failoverToNextCandidate(reason = reason, error = error)
    }

    fun failoverToNextCandidate(reason: String, error: Throwable? = null) {
        if (!bandwidthStore.hasValidatedInternet()) {
            resetStallTracker()
            snapshot.update { it.copy(isBuffering = true, waitingForNetwork = true, errorMessage = null) }
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (firstFrameRendered &&
            lastAutoSwitchElapsedMs > 0L &&
            nowElapsed - lastAutoSwitchElapsedMs < Media3PlayerManager.SWITCH_COOLDOWN_MS
        ) {
            log.d { "Failover suppressed by 15s hysteresis cooldown ($reason)" }
            resetStallTracker()
            return
        }

        val current = snapshot.value.activeStream
        val resumePos = if (firstFrameRendered && lastKnownValidPositionMs > 2_000L) {
            (lastKnownValidPositionMs - 2_000L).coerceAtLeast(0L)
        } else {
            lastKnownValidPositionMs
        }
        if (current != null) {
            failedKeys.add(StreamSelector.streamIdentityKey(current))
        }

        val next = StreamSelector.selectNextFailoverSource(rankedCandidates, failedKeys)
        if (next != null) {
            lastAutoSwitchElapsedMs = nowElapsed
            val fromName = current?.let { StreamLabelSanitizer.formatStreamTitle(it) } ?: "Server"
            val toName = StreamLabelSanitizer.formatStreamTitle(next)
            log.w(error) { "Stream $fromName failed ($reason); failing over to $toName at ${resumePos}ms" }
            managerScope.launch {
                events.emit(PlayerManagerEvent.Failover(fromServer = fromName, toServer = toName, reason = reason))
            }
            onSwitchToNextSource(next, resumePos)
        } else if (rankedCandidates.any { StreamSelector.isExpired(it) }) {
            log.w(error) { "All remaining streams expired; requesting fresh stream resolution" }
            managerScope.launch { events.emit(PlayerManagerEvent.StreamsExpired) }
        } else {
            val msg = "Couldn't play this episode right now. Try switching server."
            log.e(error) { "All ${rankedCandidates.size} stream candidates failed ($reason)" }
            snapshot.update { it.copy(isPlaying = false, isBuffering = false, errorMessage = msg) }
            managerScope.launch { events.emit(PlayerManagerEvent.AllSourcesFailed(msg)) }
        }
    }

    private fun classifyErrorReason(error: PlaybackException): String {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) return "HTTP_${cause.responseCode}"
            cause = cause.cause
        }
        return error.errorCodeName
    }

    private fun isVideoEffectsError(error: PlaybackException): Boolean {
        if (error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED
        ) {
            return true
        }
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause::class.java.simpleName.contains("VideoFrameProcessing", ignoreCase = true)) return true
            cause = cause.cause
        }
        return false
    }
}
