package com.anima.app.core.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoPhaseLoadErrorPolicyTest {

    @Test
    fun phaseOneStartupFailsFastOnHttp403AndExhaustedRetries() {
        assertEquals(
            C.TIME_UNSET,
            TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
                firstFrameRendered = false,
                hasNetwork = true,
                errorCount = 1,
                httpStatusCode = 403,
            ),
        )
        assertEquals(
            C.TIME_UNSET,
            TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
                firstFrameRendered = false,
                hasNetwork = true,
                errorCount = 1,
                httpStatusCode = 429,
            ),
        )
        assertEquals(
            500L,
            TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
                firstFrameRendered = false,
                hasNetwork = true,
                errorCount = 1,
                httpStatusCode = null,
            ),
        )
        assertEquals(
            1_000L,
            TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
                firstFrameRendered = false,
                hasNetwork = true,
                errorCount = 2,
                httpStatusCode = null,
            ),
        )
        assertEquals(
            C.TIME_UNSET,
            TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
                firstFrameRendered = false,
                hasNetwork = true,
                errorCount = 3,
                httpStatusCode = null,
            ),
        )
    }

    @Test
    fun phaseTwoMidPlaybackToleratesEightTransientErrorsWithExponentialBackoff() {
        val policy = TwoPhaseLoadErrorPolicy(isFirstFrameRendered = { true })
        assertEquals(8, policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))

        val d1 = TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
            firstFrameRendered = true,
            hasNetwork = true,
            errorCount = 1,
            httpStatusCode = null,
            jitterMs = 0L,
        )
        val d5 = TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
            firstFrameRendered = true,
            hasNetwork = true,
            errorCount = 5,
            httpStatusCode = null,
            jitterMs = 0L,
        )
        val d8 = TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
            firstFrameRendered = true,
            hasNetwork = true,
            errorCount = 8,
            httpStatusCode = null,
            jitterMs = 0L,
        )
        val d9 = TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
            firstFrameRendered = true,
            hasNetwork = true,
            errorCount = 9,
            httpStatusCode = null,
            jitterMs = 0L,
        )

        assertEquals(400L, d1)
        assertEquals(4_000L, d5)
        assertEquals(5_000L, d8)
        assertEquals(C.TIME_UNSET, d9)
    }

    @Test
    fun rateLimitAndOfflineBehaviorHoldWithoutPrematureFailover() {
        val r429 = TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
            firstFrameRendered = true,
            hasNetwork = true,
            errorCount = 1,
            httpStatusCode = 429,
            jitterMs = 0L,
        )
        assertEquals(2_000L, r429)

        val offline = TwoPhaseLoadErrorPolicy.computeRetryDelayMs(
            firstFrameRendered = true,
            hasNetwork = false,
            errorCount = 10,
            httpStatusCode = null,
        )
        assertTrue(offline > 0L && offline != C.TIME_UNSET)
    }
}
