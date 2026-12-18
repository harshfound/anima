package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import java.util.Locale

internal data class MappedVideoAudioTracks(
    val qualities: List<VideoQualityOption>,
    val activeQualityId: String,
    val hasVideoOverride: Boolean,
    val audioTracks: List<AudioTrackOption>,
    val activeAudioTrackId: String?,
)

@OptIn(UnstableApi::class)
internal object PlayerVideoAudioMapper {

    fun mapVideoAndAudio(
        tracks: Tracks,
        selectionParams: TrackSelectionParameters,
    ): MappedVideoAudioTracks {
        val qualityList = mutableListOf(
            VideoQualityOption(
                id = PlayerTrackDefaults.QUALITY_AUTO_ID,
                label = "Auto",
                isAuto = true,
            ),
        )
        var selectedQualityId = PlayerTrackDefaults.QUALITY_AUTO_ID
        val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        val hasVideoOverride = selectionParams.overrides.keys.any { it.type == C.TRACK_TYPE_VIDEO }
        val bestByHeight = linkedMapOf<Int, VideoQualityOption>()

        videoGroups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                val format = runCatching { group.getTrackFormat(tIdx) }.getOrNull() ?: continue
                val height = format.height.takeIf { it > 0 } ?: 0
                val width = format.width.takeIf { it > 0 } ?: 0
                if (height <= 0) continue
                val optionId = "vid_${gIdx}_$tIdx"
                val isSelected = hasVideoOverride && group.isTrackSelected(tIdx)
                val candidate = VideoQualityOption(
                    id = optionId,
                    label = if (height >= 2160) "4K" else "${height}p",
                    width = width,
                    height = height,
                    bitrate = format.bitrate,
                    groupIndex = gIdx,
                    trackIndex = tIdx,
                    isAuto = false,
                )
                val existing = bestByHeight[height]
                if (isSelected) {
                    selectedQualityId = optionId
                    bestByHeight[height] = candidate
                } else if (existing == null ||
                    (existing.id != selectedQualityId && candidate.bitrate > existing.bitrate)
                ) {
                    bestByHeight[height] = candidate
                }
            }
        }
        qualityList.addAll(bestByHeight.values)
        val sortedQualities = listOf(qualityList.first()) +
            qualityList.drop(1).sortedWith(
                compareByDescending<VideoQualityOption> { it.height }
                    .thenByDescending { it.bitrate },
            )

        val audioOptions = mutableListOf<AudioTrackOption>()
        var selectedAudioId: String? = null
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val seenAudioKeys = HashSet<String>()
        audioGroups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                val format = runCatching { group.getTrackFormat(tIdx) }.getOrNull() ?: continue
                val lang = format.language?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: "und"
                val baseLabel = format.label?.trim()?.takeIf { it.isNotBlank() }
                    ?: formatAudioLanguageName(lang, audioOptions.size + 1)
                val channelSuffix = if (format.channelCount >= 6) " · 5.1" else ""
                val displayLabel = "$baseLabel$channelSuffix"
                val dedupKey = "${lang}_${displayLabel.lowercase(Locale.ROOT)}_${format.codecs.orEmpty()}"
                if (!seenAudioKeys.add(dedupKey)) continue
                val rawId = format.id?.trim()?.takeIf { it.isNotBlank() }.orEmpty()
                val optionId = "aud_${gIdx}_${tIdx}_$rawId"
                if (group.isTrackSelected(tIdx)) {
                    selectedAudioId = optionId
                }
                audioOptions.add(
                    AudioTrackOption(
                        id = optionId,
                        label = displayLabel,
                        language = lang,
                        channels = format.channelCount.coerceAtLeast(0),
                        isDefault = (format.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0,
                        groupIndex = gIdx,
                        trackIndex = tIdx,
                    ),
                )
            }
        }

        return MappedVideoAudioTracks(
            qualities = sortedQualities,
            activeQualityId = if (hasVideoOverride) selectedQualityId else PlayerTrackDefaults.QUALITY_AUTO_ID,
            hasVideoOverride = hasVideoOverride,
            audioTracks = audioOptions,
            activeAudioTrackId = selectedAudioId ?: audioOptions.firstOrNull()?.id,
        )
    }

    private fun formatAudioLanguageName(code: String, index: Int): String = when {
        code == "ja" || code == "jpn" || code == "jp" -> "Japanese"
        code == "en" || code == "eng" || code.startsWith("en-") -> "English"
        code == "es" || code == "spa" -> "Spanish"
        code == "fr" || code == "fra" || code == "fre" -> "French"
        code == "de" || code == "deu" || code == "ger" -> "German"
        code == "pt" || code == "por" -> "Portuguese"
        code == "ko" || code == "kor" -> "Korean"
        code == "zh" || code == "zho" || code == "chi" -> "Chinese"
        code == "und" || code.isBlank() -> "Unknown Track #$index"
        else -> code.uppercase(Locale.ROOT)
    }
}
