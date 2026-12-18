package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.subtitle.SubtitleEngine
import java.util.Locale

internal data class MappedTrackOptions(
    val qualities: List<VideoQualityOption>,
    val activeQualityId: String,
    val hasVideoOverride: Boolean,
    val audioTracks: List<AudioTrackOption>,
    val activeAudioTrackId: String?,
    val pickerSubtitles: List<SubtitleOption>,
    val otherPickerSubtitles: List<SubtitleOption>,
    val rawTextOptions: List<SubtitleOption>,
    val selectedSubtitleId: String,
    val isTextDisabled: Boolean,
    val assTrackSelected: Boolean,
)

@OptIn(UnstableApi::class)
internal object PlayerTrackMapper {

    fun mapTracks(
        tracks: Tracks,
        selectionParams: TrackSelectionParameters,
        subtitleTrackMeta: Map<String, SubtitleTrack>,
        allExternalSubtitles: List<SubtitleTrack> = emptyList(),
        preferredSubtitleLang: String,
        effectiveLibassEnabled: Boolean,
        knownStreams: List<StreamSource> = emptyList(),
        addonNamesById: Map<String, String> = emptyMap(),
    ): MappedTrackOptions {
        val videoAudio = PlayerVideoAudioMapper.mapVideoAndAudio(tracks, selectionParams)
        val streamById = knownStreams.filter { it.streamId.isNotBlank() }.associateBy { it.streamId }
        val offOption = SubtitleOption(
            id = PlayerTrackDefaults.SUBTITLE_OFF_ID,
            label = "Off",
            language = "",
            isOff = true,
        )

        val rawTextOptions = mutableListOf<SubtitleOption>()
        var selectedSubtitleId = PlayerTrackDefaults.SUBTITLE_OFF_ID
        var assTrackSelected = false
        val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val isTextDisabled = selectionParams.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

        textGroups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                val format = runCatching { group.getTrackFormat(tIdx) }.getOrNull() ?: continue
                val rawMime = format.sampleMimeType
                val rawId = format.id?.trim()?.takeIf { it.isNotBlank() }.orEmpty()
                val trackMeta = rawId.takeIf { it.isNotEmpty() }?.let { subtitleTrackMeta[it] }
                val detectedFormat = trackMeta?.format
                    ?: SubtitleEngine.inferFormatFromUrlOrMime(url = trackMeta?.url, mimeType = rawMime)
                val isAss = SubtitleEngine.isAssMimeType(rawMime) ||
                    detectedFormat == SubtitleFormat.ASS ||
                    detectedFormat == SubtitleFormat.SSA
                val lang = format.language?.trim()?.takeIf { it.isNotBlank() } ?: "und"
                val optionId = "sub_${gIdx}_${tIdx}_$rawId"
                val fallbackNum = rawTextOptions.size + 1
                val label = trackMeta?.let { SubtitleEngine.formatPickerLabel(it) }
                    ?: format.label?.trim()?.takeIf { it.isNotBlank() }
                    ?: if (lang == "und") {
                        "Unknown Track #$fallbackNum"
                    } else {
                        SubtitleEngine.formatPickerLabel(
                            SubtitleTrack(
                                url = optionId,
                                language = lang,
                                label = lang.uppercase(Locale.ROOT),
                                format = detectedFormat,
                            ),
                        )
                    }

                val isSelected = !isTextDisabled && group.isTrackSelected(tIdx)
                if (isSelected) {
                    selectedSubtitleId = optionId
                    assTrackSelected = isAss && effectiveLibassEnabled
                }
                val isForcedFlag = trackMeta?.isForced ?: ((format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0)
                val kind = SubtitleEngine.classifyLabelKind(label, isForced = isForcedFlag)
                val boundStream = trackMeta?.boundStreamId?.let { streamById[it] }
                val originLabel = trackMeta?.let {
                    SubtitleEngine.formatOriginLabel(
                        track = it,
                        boundStream = boundStream,
                        addonNamesById = addonNamesById,
                    )
                } ?: if (isAss) "Embedded · ASS" else "Embedded"

                rawTextOptions.add(
                    SubtitleOption(
                        id = optionId,
                        label = label,
                        language = lang,
                        format = detectedFormat,
                        addonId = trackMeta?.addonId,
                        kind = kind,
                        originLabel = originLabel,
                        isAss = isAss,
                        isForced = isForcedFlag,
                        isExternal = trackMeta?.isExternal ?: false,
                        isOff = false,
                        groupIndex = gIdx,
                        trackIndex = tIdx,
                        externalTrack = trackMeta,
                    ),
                )
            }
        }

        val mountedUrls = HashSet<String>()
        rawTextOptions.forEach { opt ->
            opt.externalTrack?.url?.trim()?.takeIf { it.isNotEmpty() }?.let { mountedUrls += it }
        }

        val unmountedExternalOptions = mutableListOf<SubtitleOption>()
        allExternalSubtitles.forEachIndexed { idx, track ->
            val cleanUrl = track.url.trim()
            if (cleanUrl.isEmpty() || !mountedUrls.add(cleanUrl)) return@forEachIndexed
            val isAss = track.format == SubtitleFormat.ASS || track.format == SubtitleFormat.SSA
            val boundStream = track.boundStreamId?.let { streamById[it] }
            unmountedExternalOptions.add(
                SubtitleOption(
                    id = "unmounted_${idx}_${cleanUrl.hashCode()}",
                    label = SubtitleEngine.formatPickerLabel(track),
                    language = SubtitleEngine.normalizeLanguage(track.language),
                    format = track.format,
                    addonId = track.addonId,
                    kind = SubtitleEngine.classifyTrackKind(track),
                    originLabel = SubtitleEngine.formatOriginLabel(
                        track = track,
                        boundStream = boundStream,
                        addonNamesById = addonNamesById,
                    ),
                    isAss = isAss,
                    isForced = track.isForced,
                    isExternal = track.isExternal,
                    isOff = false,
                    groupIndex = null,
                    trackIndex = null,
                    externalTrack = track,
                ),
            )
        }

        val allCombinedOptions = listOf(offOption) + rawTextOptions + unmountedExternalOptions
        val pickerSubtitles = SubtitleEngine.filterPickerOptionsByLanguage(
            options = allCombinedOptions,
            preferredLanguage = preferredSubtitleLang,
        )
        val otherPickerSubtitles = SubtitleEngine.extractOtherLanguageOptions(
            options = allCombinedOptions,
            preferredLanguage = preferredSubtitleLang,
        )

        return MappedTrackOptions(
            qualities = videoAudio.qualities,
            activeQualityId = videoAudio.activeQualityId,
            hasVideoOverride = videoAudio.hasVideoOverride,
            audioTracks = videoAudio.audioTracks,
            activeAudioTrackId = videoAudio.activeAudioTrackId,
            pickerSubtitles = pickerSubtitles,
            otherPickerSubtitles = otherPickerSubtitles,
            rawTextOptions = rawTextOptions,
            selectedSubtitleId = selectedSubtitleId,
            isTextDisabled = isTextDisabled,
            assTrackSelected = assTrackSelected,
        )
    }
}
