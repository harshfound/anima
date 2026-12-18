package com.anima.app.core.download

import android.annotation.SuppressLint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale

internal object HlsMediaRemuxer {

    fun mapKey(spec: HlsMapSpec): String =
        "${spec.uri}|${spec.byteRange?.offset ?: 0L}:${spec.byteRange?.length ?: -1L}"

    fun segmentFileName(index: Int): String = "seg_%05d.bin".format(Locale.US, index)

    fun concatenateTrackFiles(
        segments: List<HlsSegmentSpec>,
        segsDir: File,
        mapsCache: Map<String, ByteArray>,
        outFile: File,
    ) {
        val writtenMaps = HashSet<String>()
        FileOutputStream(outFile).buffered(256 * 1024).use { out ->
            for (seg in segments) {
                val map = seg.map
                if (map != null) {
                    val mk = mapKey(map)
                    if (writtenMaps.add(mk)) {
                        mapsCache[mk]?.let { out.write(it) }
                    }
                }
                val chunkFile = File(segsDir, segmentFileName(seg.index))
                if (!chunkFile.isFile) throw IOException("Missing segment file ${chunkFile.name}")
                chunkFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 128 * 1024)
                }
            }
        }
    }

    @SuppressLint("WrongConstant")
    fun remuxToMp4Lossless(
        videoInput: File,
        audioInput: File?,
        outputMp4: File,
    ): Boolean {
        val videoExtractor = MediaExtractor()
        val audioExtractor = if (audioInput != null) MediaExtractor() else null
        var muxer: MediaMuxer? = null

        return try {
            videoExtractor.setDataSource(videoInput.absolutePath)
            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var muxVideoTrack = -1
            var srcVideoTrack = -1
            var muxAudioFromVideo = -1
            var srcAudioFromVideo = -1

            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") && srcVideoTrack == -1 -> {
                        srcVideoTrack = i
                        muxVideoTrack = muxer.addTrack(fmt)
                    }
                    mime.startsWith("audio/") && audioExtractor == null && srcAudioFromVideo == -1 -> {
                        srcAudioFromVideo = i
                        muxAudioFromVideo = muxer.addTrack(fmt)
                    }
                }
            }
            if (srcVideoTrack == -1) return false

            var muxSeparateAudioTrack = -1
            var srcSeparateAudioTrack = -1
            if (audioExtractor != null && audioInput != null) {
                audioExtractor.setDataSource(audioInput.absolutePath)
                for (i in 0 until audioExtractor.trackCount) {
                    val fmt = audioExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/") && srcSeparateAudioTrack == -1) {
                        srcSeparateAudioTrack = i
                        muxSeparateAudioTrack = muxer.addTrack(fmt)
                        break
                    }
                }
            }

            muxer.start()
            val sampleBuf = ByteBuffer.allocate(2 * 1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()

            videoExtractor.selectTrack(srcVideoTrack)
            if (srcAudioFromVideo != -1) videoExtractor.selectTrack(srcAudioFromVideo)
            while (true) {
                val sampleSize = videoExtractor.readSampleData(sampleBuf, 0)
                if (sampleSize < 0) break
                val targetTrack = when (videoExtractor.sampleTrackIndex) {
                    srcVideoTrack -> muxVideoTrack
                    srcAudioFromVideo -> muxAudioFromVideo
                    else -> -1
                }
                if (targetTrack >= 0) {
                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = videoExtractor.sampleTime
                    bufferInfo.flags = videoExtractor.sampleFlags
                    sampleBuf.position(0)
                    sampleBuf.limit(sampleSize)
                    muxer.writeSampleData(targetTrack, sampleBuf, bufferInfo)
                }
                videoExtractor.advance()
            }

            if (audioExtractor != null && srcSeparateAudioTrack != -1 && muxSeparateAudioTrack >= 0) {
                audioExtractor.selectTrack(srcSeparateAudioTrack)
                while (true) {
                    val sampleSize = audioExtractor.readSampleData(sampleBuf, 0)
                    if (sampleSize < 0) break
                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = audioExtractor.sampleTime
                    bufferInfo.flags = audioExtractor.sampleFlags
                    sampleBuf.position(0)
                    sampleBuf.limit(sampleSize)
                    muxer.writeSampleData(muxSeparateAudioTrack, sampleBuf, bufferInfo)
                    audioExtractor.advance()
                }
            }
            true
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor?.release() }
        }
    }

    fun writeLocalUnencryptedHlsManifest(
        workDir: File,
        videoFile: File,
        videoDurationSec: Double,
        audioFile: File?,
        audioDurationSec: Double,
    ): File {
        val durInt = maxOf(1, videoDurationSec.toInt())
        val videoChild = File(workDir, "local_video.m3u8")
        videoChild.writeText(
            buildString {
                appendLine("#EXTM3U")
                appendLine("#EXT-X-VERSION:6")
                appendLine("#EXT-X-TARGETDURATION:$durInt")
                appendLine("#EXT-X-PLAYLIST-TYPE:VOD")
                appendLine("#EXTINF:${String.format(Locale.US, "%.3f", maxOf(1.0, videoDurationSec))},")
                appendLine("file://${videoFile.absolutePath}")
                appendLine("#EXT-X-ENDLIST")
            },
        )
        if (audioFile == null) return videoChild

        val audioDurInt = maxOf(1, audioDurationSec.toInt())
        val audioChild = File(workDir, "local_audio.m3u8")
        audioChild.writeText(
            buildString {
                appendLine("#EXTM3U")
                appendLine("#EXT-X-VERSION:6")
                appendLine("#EXT-X-TARGETDURATION:$audioDurInt")
                appendLine("#EXT-X-PLAYLIST-TYPE:VOD")
                appendLine("#EXTINF:${String.format(Locale.US, "%.3f", maxOf(1.0, audioDurationSec))},")
                appendLine("file://${audioFile.absolutePath}")
                appendLine("#EXT-X-ENDLIST")
            },
        )

        val masterFile = File(workDir, "local_master.m3u8")
        masterFile.writeText(
            buildString {
                appendLine("#EXTM3U")
                appendLine("#EXT-X-VERSION:6")
                appendLine("""#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Default",DEFAULT=YES,AUTOSELECT=YES,URI="file://${audioChild.absolutePath}"""")
                appendLine("""#EXT-X-STREAM-INF:BANDWIDTH=4000000,AUDIO="audio"""")
                appendLine("file://${videoChild.absolutePath}")
            },
        )
        return masterFile
    }
}
