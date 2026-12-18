package com.anima.app.core.playback

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.DefaultExtractorsFactory
import com.anima.app.core.datastore.PlaybackBandwidthStore
import com.anima.app.core.subtitle.HybridSubtitleParserFactory
import com.anima.app.core.subtitle.PlayerSubtitleController
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.kt.withAssMkvSupport
import io.github.peerless2012.ass.media.kt.withAssSupport
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory

/**
 * Constructs and configures the [ExoPlayer] pipeline with hybrid libass/Media3 subtitle
 * rendering, two-phase failover load policy, RAM-aware pooled buffering, and fast sync seeking.
 */
@OptIn(UnstableApi::class)
internal object Media3ExoPlayerFactory {

    private const val CHUNK_SIZE_BYTES = 64 * 1024

    fun create(
        context: Context,
        dataSourceRouter: PlayerDataSourceRouter,
        bandwidthStore: PlaybackBandwidthStore,
        bandwidthMeter: DefaultBandwidthMeter,
        assHandler: AssHandler,
        subtitleController: PlayerSubtitleController,
        failoverCoordinator: PlayerFailoverCoordinator,
    ): ExoPlayer {
        val hybridParserFactory = HybridSubtitleParserFactory(
            assHandler = assHandler,
            preferLibassProvider = subtitleController::effectiveLibassEnabled,
            subtitleDelayMsProvider = { subtitleController.activeSubtitleDelayMs },
            subtitleStyleProvider = { subtitleController.activeSubtitleStyle },
        )
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .withAssMkvSupport(AssSubtitleParserFactory(assHandler), assHandler)
        val loadErrorPolicy = TwoPhaseLoadErrorPolicy(
            isFirstFrameRendered = { failoverCoordinator.sessionFirstFrameRendered },
            hasValidatedNetwork = { bandwidthStore.hasValidatedInternet() },
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceRouter.createIsolatedDataSourceFactory(), extractorsFactory)
            .setSubtitleParserFactory(hybridParserFactory)
            .setLoadErrorHandlingPolicy(loadErrorPolicy)
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .apply { forceEnableMediaCodecAsynchronousQueueing() }
            .withAssSupport(assHandler)

        val loadControl = buildAdaptiveLoadControl(
            context = context,
            isUnmeteredWifi = bandwidthStore.isCurrentlyUnmeteredWifi(),
        )
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setBandwidthMeter(bandwidthMeter)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        assHandler.renderCallback = { render -> runCatching { render?.setFontScale(subtitleController.activeSubtitleScale) } }
        assHandler.init(player)
        return player
    }

    private fun buildAdaptiveLoadControl(
        context: Context,
        isUnmeteredWifi: Boolean,
    ): DefaultLoadControl {
        val totalRamGb = deviceRamBytes(context) / (1024L * 1024L * 1024L)
        val targetBufferMb = when {
            totalRamGb >= 6L -> 96
            totalRamGb >= 3L -> 64
            else -> 32
        }
        val minBufferMs = when {
            totalRamGb >= 6L -> 25_000
            totalRamGb >= 3L -> 20_000
            else -> 15_000
        }
        val maxLookaheadMs = if (isUnmeteredWifi) 90_000 else 60_000
        val targetBytes = targetBufferMb * 1024 * 1024

        return DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, CHUNK_SIZE_BYTES, 64))
            .setTargetBufferBytes(targetBytes)
            .setBufferDurationsMs(minBufferMs, maxLookaheadMs, 800, 2_000)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(15_000, true)
            .build()
    }

    private fun deviceRamBytes(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem
    }
}
