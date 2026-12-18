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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    /** First frame of the *current source* (reset on every prepare). */
    @Volatile
    var firstFrameRendered: Boolean = false

    /** First frame of this media session; survives failover/switch re-prepares. */
    @Volatile
    var sessionFirstFrameRendered: Boolean = false
        private set

    var lastKnownValidPositionMs: Long = 0L

    private var lastAutoSwitchElapsedMs: Long = 0L
    private var lastBufferingCheckPosMs: Long = -1L
    private var lastBufferingCheckBufMs: Long = -1L
    private var bufferingStallStartElapsedMs: Long = 0L

    /** Absolute tap-to-first-frame deadline; trickle progress never extends it. */
    private var startupDeadlineElapsedMs: Long = 0L
    private var autoCandidatesTried: Int = 0
    private var waitingForNetworkSinceElapsedMs: Long = 0L
    private var pendingFailoverJob: Job? = null
    private val streamRefreshTimestampsMs = ArrayDeque<Long>()

    fun onFirstFrameRendered() {
        firstFrameRendered = true
        sessionFirstFrameRendered = true
        startupDeadlineElapsedMs = 0L
        waitingForNetworkSinceElapsedMs = 0L
    }

    /** New episode/media: cooldown, candidate budget and deadline all reset. */
    fun beginNewMediaSession() {
        sessionFirstFrameRendered = false
        firstFrameRendered = false
        lastAutoSwitchElapsedMs = 0L
        autoCandidatesTried = 0
        waitingForNetworkSinceElapsedMs = 0L
        pendingFailoverJob?.cancel()
        pendingFailoverJob = null
        startupDeadlineElapsedMs = SystemClock.elapsedRealtime() + Media3PlayerManager.STARTUP_DEADLINE_MS
    }

    /** Manual source switch gets a fresh startup window and candidate budget. */
    fun beginManualSwitch() {
        autoCandidatesTried = 0
        lastAutoSwitchElapsedMs = 0L
        pendingFailoverJob?.cancel()
        pendingFailoverJob = null
        if (!sessionFirstFrameRendered) {
            startupDeadlineElapsedMs = SystemClock.elapsedRealtime() + Media3PlayerManager.STARTUP_DEADLINE_MS
        }
    }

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

        // Absolute deadline first: no amount of trickle progress extends it.
        if (!sessionFirstFrameRendered && startupDeadlineElapsedMs > 0L && now >= startupDeadlineElapsedMs) {
            resetStallTracker()
            terminalFailure(reason = "STARTUP_DEADLINE", error = null)
            return
        }

        if (!bandwidthStore.hasValidatedInternet()) {
            if (waitingForNetworkSinceElapsedMs == 0L) waitingForNetworkSinceElapsedMs = now
            val waitedMs = now - waitingForNetworkSinceElapsedMs
            if (waitedMs < Media3PlayerManager.NETWORK_SUPPRESSION_CAP_MS) {
                if (!snapshot.value.waitingForNetwork) {
                    snapshot.update { it.copy(waitingForNetwork = true) }
                }
                bufferingStallStartElapsedMs = now
                return
            }
            // Cap reached: the flag may be captive-portal/OEM lag. Try anyway
            // instead of holding the user on a spinner forever.
            log.w { "Unvalidated network for ${waitedMs}ms; failing over anyway" }
            waitingForNetworkSinceElapsedMs = 0L
            resetStallTracker()
            failoverToNextCandidate(reason = "NETWORK_UNVALIDATED_TIMEOUT")
            return
        }

        waitingForNetworkSinceElapsedMs = 0L
        if (snapshot.value.waitingForNetwork) {
            snapshot.update { it.copy(waitingForNetwork = false) }
        }
        val activeTimeoutMs = if (sessionFirstFrameRendered) {
            Media3PlayerManager.MID_PLAYBACK_STALL_TIMEOUT_MS
        } else {
            Media3PlayerManager.STARTUP_STALL_TIMEOUT_MS
        }
        // Only meaningful progress resets the relative stall timer: playhead
        // advancing, or >=2s of new buffer. A 250ms trickle does not.
        val meaningfulProgress = posMs > lastBufferingCheckPosMs + MEANINGFUL_POS_ADVANCE_MS ||
            bufMs > lastBufferingCheckBufMs + MEANINGFUL_BUFFER_GAIN_MS
        if (meaningfulProgress) {
            lastBufferingCheckPosMs = posMs
            lastBufferingCheckBufMs = bufMs
            bufferingStallStartElapsedMs = now
        } else if (bufferingStallStartElapsedMs > 0L && now - bufferingStallStartElapsedMs >= activeTimeoutMs) {
            resetStallTracker()
            val reason = if (sessionFirstFrameRendered) "MID_PLAYBACK_STALL" else "STARTUP_TIMEOUT"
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

        if (shouldSuppressForUnvalidatedNetwork()) {
            log.i { "Playback paused waiting for validated network without switching server" }
            resetStallTracker()
            snapshot.update { it.copy(isBuffering = true, waitingForNetwork = true, errorMessage = null) }
            return
        }

        val reason = classifyErrorReason(error)
        val isAuthOrGone = reason == "HTTP_403" || reason == "HTTP_404" || reason == "HTTP_410"
        if (current != null && sessionFirstFrameRendered && isAuthOrGone) {
            val streamKey = StreamSelector.streamIdentityKey(current)
            if (sameServerRefreshAttemptedKeys.add(streamKey) && tryAcquireStreamRefresh()) {
                log.i { "CDN URL expired/403 mid-playback for ${current.server}; attempting same-server refresh" }
                managerScope.launch { events.emit(PlayerManagerEvent.StreamsExpired) }
                return
            }
        }

        failoverToNextCandidate(reason = reason, error = error)
    }

    fun failoverToNextCandidate(reason: String, error: Throwable? = null) {
        if (shouldSuppressForUnvalidatedNetwork()) {
            resetStallTracker()
            snapshot.update { it.copy(isBuffering = true, waitingForNetwork = true, errorMessage = null) }
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (sessionFirstFrameRendered &&
            lastAutoSwitchElapsedMs > 0L &&
            nowElapsed - lastAutoSwitchElapsedMs < Media3PlayerManager.SWITCH_COOLDOWN_MS
        ) {
            // Cooldown delays, never drops: queue the failover so playback
            // cannot strand frozen with no error UI.
            if (pendingFailoverJob?.isActive != true) {
                val delayMs = Media3PlayerManager.SWITCH_COOLDOWN_MS - (nowElapsed - lastAutoSwitchElapsedMs)
                log.d { "Failover queued behind cooldown for ${delayMs}ms ($reason)" }
                snapshot.update { it.copy(isBuffering = true, errorMessage = null) }
                pendingFailoverJob = managerScope.launch {
                    delay(delayMs)
                    if (!isReleased()) failoverToNextCandidate(reason = reason, error = error)
                }
            }
            resetStallTracker()
            return
        }
        pendingFailoverJob?.cancel()
        pendingFailoverJob = null

        val current = snapshot.value.activeStream
        val resumePos = if (sessionFirstFrameRendered && lastKnownValidPositionMs > 2_000L) {
            (lastKnownValidPositionMs - 2_000L).coerceAtLeast(0L)
        } else {
            lastKnownValidPositionMs
        }
        if (current != null) {
            failedKeys.add(StreamSelector.streamIdentityKey(current))
        }

        // Candidate cap before first frame: after this many auto tries the
        // user gets the error card with remedies, not another spinner.
        if (!sessionFirstFrameRendered) {
            autoCandidatesTried++
            if (autoCandidatesTried >= Media3PlayerManager.MAX_AUTO_CANDIDATES) {
                terminalFailure(reason, error)
                return
            }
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
        } else if (rankedCandidates.any { StreamSelector.isExpired(it) } && tryAcquireStreamRefresh()) {
            log.w(error) { "All remaining streams expired; requesting fresh stream resolution" }
            managerScope.launch { events.emit(PlayerManagerEvent.StreamsExpired) }
        } else {
            terminalFailure(reason, error)
        }
    }

    private fun terminalFailure(reason: String, error: Throwable?) {
        val msg = "Couldn't play this episode right now. Try another source, or switch Sub/Dub."
        log.e(error) { "All stream candidates failed ($reason); tried=$autoCandidatesTried" }
        startupDeadlineElapsedMs = 0L
        snapshot.update { it.copy(isPlaying = false, isBuffering = false, waitingForNetwork = false, errorMessage = msg) }
        managerScope.launch { events.emit(PlayerManagerEvent.AllSourcesFailed(msg)) }
    }

    /**
     * True while an unvalidated-network flag may still suppress failover.
     * After [Media3PlayerManager.NETWORK_SUPPRESSION_CAP_MS] the flag is
     * treated as stale and playback recovery proceeds regardless.
     */
    private fun shouldSuppressForUnvalidatedNetwork(): Boolean {
        if (bandwidthStore.hasValidatedInternet()) {
            waitingForNetworkSinceElapsedMs = 0L
            return false
        }
        val now = SystemClock.elapsedRealtime()
        if (waitingForNetworkSinceElapsedMs == 0L) waitingForNetworkSinceElapsedMs = now
        return now - waitingForNetworkSinceElapsedMs < Media3PlayerManager.NETWORK_SUPPRESSION_CAP_MS
    }

    /** At most 2 expired-stream re-resolutions per 10 minutes; no refresh loops. */
    private fun tryAcquireStreamRefresh(): Boolean {
        val now = SystemClock.elapsedRealtime()
        while (streamRefreshTimestampsMs.isNotEmpty() &&
            now - streamRefreshTimestampsMs.first() > STREAM_REFRESH_WINDOW_MS
        ) {
            streamRefreshTimestampsMs.removeFirst()
        }
        if (streamRefreshTimestampsMs.size >= MAX_STREAM_REFRESHES) return false
        streamRefreshTimestampsMs.addLast(now)
        return true
    }

    private fun classifyErrorReason(error: PlaybackException): String {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) return "HTTP_${cause.responseCode}"
            cause = cause.cause
        }
        return error.errorCodeName
    }

    private companion object {
        const val MEANINGFUL_POS_ADVANCE_MS = 500L
        const val MEANINGFUL_BUFFER_GAIN_MS = 2_000L
        const val MAX_STREAM_REFRESHES = 2
        const val STREAM_REFRESH_WINDOW_MS = 10 * 60_000L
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
