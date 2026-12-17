package com.anima.app.core.subtitle

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.SubtitleStyleConfig
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import java.util.Locale

@OptIn(UnstableApi::class)
internal class HybridSubtitleParserFactory(
    assHandler: AssHandler,
    private val preferLibassProvider: () -> Boolean,
    private val subtitleDelayMsProvider: () -> Long = { 0L },
    private val subtitleStyleProvider: () -> SubtitleStyleConfig = { SubtitleStyleConfig() },
) : SubtitleParser.Factory {

    private val assFactory = AssSubtitleParserFactory(assHandler)
    private val defaultFactory = DefaultSubtitleParserFactory()

    override fun supportsFormat(format: Format): Boolean {
        val normalized = normalizeAssFormat(format)
        return assFactory.supportsFormat(normalized) || defaultFactory.supportsFormat(normalized)
    }

    override fun getCueReplacementBehavior(format: Format): Int {
        val normalized = normalizeAssFormat(format)
        return if (SubtitleEngine.isAssMimeType(normalized.sampleMimeType) && preferLibassProvider()) {
            assFactory.getCueReplacementBehavior(normalized)
        } else {
            defaultFactory.getCueReplacementBehavior(normalized)
        }
    }

    override fun create(format: Format): SubtitleParser {
        val normalized = normalizeAssFormat(format)
        return if (SubtitleEngine.isAssMimeType(normalized.sampleMimeType) && preferLibassProvider()) {
            DelayAwareAssParser(
                delegate = assFactory.create(normalized),
                delayMsProvider = subtitleDelayMsProvider,
                styleProvider = subtitleStyleProvider,
            )
        } else {
            DelayAwareCueParser(defaultFactory.create(normalized), subtitleDelayMsProvider)
        }
    }

    private fun normalizeAssFormat(format: Format): Format =
        if (SubtitleEngine.isAssMimeType(format.sampleMimeType) && format.sampleMimeType != MimeTypes.TEXT_SSA) {
            format.buildUpon().setSampleMimeType(MimeTypes.TEXT_SSA).build()
        } else {
            format
        }
}

@OptIn(UnstableApi::class)
private class DelayAwareCueParser(
    private val delegate: SubtitleParser,
    private val delayMsProvider: () -> Long,
) : SubtitleParser {
    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>,
    ) {
        val delayUs = delayMsProvider() * 1_000L
        if (delayUs == 0L) {
            delegate.parse(data, offset, length, outputOptions, output)
            return
        }
        delegate.parse(data, offset, length, outputOptions) { cuesWithTiming ->
            val shiftedStart = (cuesWithTiming.startTimeUs + delayUs).coerceAtLeast(0L)
            output.accept(
                CuesWithTiming(
                    cuesWithTiming.cues,
                    shiftedStart,
                    cuesWithTiming.durationUs,
                ),
            )
        }
    }

    override fun getCueReplacementBehavior(): Int = delegate.cueReplacementBehavior

    override fun reset() = delegate.reset()
}

@OptIn(UnstableApi::class)
private class DelayAwareAssParser(
    private val delegate: SubtitleParser,
    private val delayMsProvider: () -> Long,
    private val styleProvider: () -> SubtitleStyleConfig,
) : SubtitleParser {
    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>,
    ) {
        if (length <= 0) {
            delegate.parse(data, offset, length, outputOptions, output)
            return
        }
        val delayMs = delayMsProvider()
        val styleConfig = styleProvider()
        if (delayMs == 0L && styleConfig.assOverrideMode == AssOverrideMode.NATIVE) {
            delegate.parse(data, offset, length, outputOptions, output)
            return
        }
        val slice = if (delayMs != 0L) {
            AssDelayShifter.shiftAssDialogues(data, offset, length, delayMs)
        } else {
            data.copyOfRange(offset, offset + length)
        }
        val styled = AssStyleOverrider.applyOverride(slice, styleConfig)
        delegate.parse(styled, 0, styled.size, outputOptions, output)
    }

    override fun getCueReplacementBehavior(): Int = delegate.cueReplacementBehavior

    override fun reset() = delegate.reset()
}

internal object AssDelayShifter {
    private val DIALOGUE_TIME_REGEX = Regex(
        """^(Dialogue:\s*\d+\s*,)(\d+:\d{2}:\d{2}\.\d{2})(\s*,\s*)(\d+:\d{2}:\d{2}\.\d{2})(,.*)$""",
        RegexOption.IGNORE_CASE,
    )

    fun shiftAssDialogues(data: ByteArray, offset: Int, length: Int, delayMs: Long): ByteArray {
        if (delayMs == 0L || length <= 0) return data.copyOfRange(offset, offset + length)
        val raw = runCatching {
            String(data, offset, length, Charsets.UTF_8)
        }.getOrNull() ?: return data.copyOfRange(offset, offset + length)

        if (!raw.contains("Dialogue:", ignoreCase = true)) {
            return data.copyOfRange(offset, offset + length)
        }
        val out = buildString(raw.length + 16) {
            for (line in raw.lineSequence()) {
                val match = DIALOGUE_TIME_REGEX.matchEntire(line)
                if (match != null) {
                    val (prefix, startStr, mid, endStr, suffix) = match.destructured
                    append(prefix)
                    append(shiftAssTimestamp(startStr, delayMs))
                    append(mid)
                    append(shiftAssTimestamp(endStr, delayMs))
                    append(suffix)
                } else {
                    append(line)
                }
                append('\n')
            }
        }
        return out.toByteArray(Charsets.UTF_8)
    }

    private fun shiftAssTimestamp(timestamp: String, delayMs: Long): String {
        val parts = timestamp.split(':')
        if (parts.size != 3) return timestamp
        val h = parts[0].toLongOrNull() ?: return timestamp
        val m = parts[1].toLongOrNull() ?: return timestamp
        val secParts = parts[2].split('.')
        if (secParts.size != 2) return timestamp
        val s = secParts[0].toLongOrNull() ?: return timestamp
        val cs = secParts[1].toLongOrNull() ?: return timestamp

        val originalMs = ((h * 3600L + m * 60L + s) * 1000L) + (cs * 10L)
        val shiftedMs = (originalMs + delayMs).coerceAtLeast(0L)
        val totalCs = shiftedMs / 10L
        val outCs = totalCs % 100L
        val totalSec = totalCs / 100L
        val outS = totalSec % 60L
        val outM = (totalSec / 60L) % 60L
        val outH = totalSec / 3600L
        return String.format(Locale.US, "%d:%02d:%02d.%02d", outH, outM, outS, outCs)
    }
}
