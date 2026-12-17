package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import kotlin.random.Random

/**
 * Two-phase Media3 load error policy eliminating premature server switches on 4G dips:
 * - Phase 1 (Startup, `!isFirstFrameRendered`): fast 2-retry policy (~500ms/1000ms) for quick failover.
 * - Phase 2 (Mid-Playback, `isFirstFrameRendered`): patient 8-retry policy with jittered backoff
 *   (`400ms` -> `5s`), `429` throttling, and same-server token expiry detection on `403`/`404`/`410`.
 */
@OptIn(UnstableApi::class)
internal class TwoPhaseLoadErrorPolicy(
    private val isFirstFrameRendered: () -> Boolean,
    private val hasValidatedNetwork: () -> Boolean = { true },
) : DefaultLoadErrorHandlingPolicy() {

    override fun getMinimumLoadableRetryCount(dataType: Int): Int {
        val startup = !isFirstFrameRendered()
        return if (startup) {
            if (dataType == C.DATA_TYPE_MANIFEST) 1 else STARTUP_MAX_RETRIES
        } else {
            when (dataType) {
                C.DATA_TYPE_MEDIA -> MID_PLAYBACK_MEDIA_RETRIES
                C.DATA_TYPE_MANIFEST -> 4
                else -> 4
            }
        }
    }

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val statusCode = extractHttpStatusCode(loadErrorInfo.exception)
        return computeRetryDelayMs(
            firstFrameRendered = isFirstFrameRendered(),
            hasNetwork = hasValidatedNetwork(),
            errorCount = loadErrorInfo.errorCount,
            httpStatusCode = statusCode,
        )
    }

    private fun extractHttpStatusCode(throwable: Throwable): Int? {
        var cur: Throwable? = throwable
        while (cur != null) {
            if (cur is HttpDataSource.InvalidResponseCodeException) {
                return cur.responseCode
            }
            cur = cur.cause
        }
        return null
    }

    companion object {
        const val STARTUP_MAX_RETRIES = 2
        const val MID_PLAYBACK_MEDIA_RETRIES = 8

        private val MID_PLAYBACK_BACKOFF_MS = longArrayOf(
            400L,
            800L,
            1_500L,
            2_500L,
            4_000L,
            5_000L,
            5_000L,
            5_000L,
        )

        private val RATE_LIMIT_BACKOFF_MS = longArrayOf(2_000L, 4_000L, 6_000L)

        fun computeRetryDelayMs(
            firstFrameRendered: Boolean,
            hasNetwork: Boolean,
            errorCount: Int,
            httpStatusCode: Int?,
            jitterMs: Long = Random.nextLong(0L, 250L),
        ): Long {
            val attemptIdx = (errorCount - 1).coerceAtLeast(0)

            // No internet right now -> wait calmly instead of burning retries into a false switch.
            if (!hasNetwork) {
                return 2_500L
            }

            if (!firstFrameRendered) {
                if (httpStatusCode in listOf(403, 404, 410, 429)) {
                    return C.TIME_UNSET
                }
                return if (attemptIdx < STARTUP_MAX_RETRIES) {
                    (500L * (attemptIdx + 1))
                } else {
                    C.TIME_UNSET
                }
            }

            return when (httpStatusCode) {
                403, 404, 410 -> {
                    // Two fast probes in case CDN edge hit a transient miss; then let manager refresh token.
                    if (attemptIdx < 2) 500L * (attemptIdx + 1) else C.TIME_UNSET
                }
                429 -> {
                    if (attemptIdx < RATE_LIMIT_BACKOFF_MS.size) {
                        RATE_LIMIT_BACKOFF_MS[attemptIdx] + jitterMs
                    } else {
                        C.TIME_UNSET
                    }
                }
                else -> {
                    if (attemptIdx < MID_PLAYBACK_MEDIA_RETRIES) {
                        val base = MID_PLAYBACK_BACKOFF_MS[attemptIdx.coerceAtMost(MID_PLAYBACK_BACKOFF_MS.lastIndex)]
                        base + jitterMs
                    } else {
                        C.TIME_UNSET
                    }
                }
            }
        }
    }
}
