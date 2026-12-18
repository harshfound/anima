package com.anima.app.core.subtitle

import androidx.media3.common.MimeTypes
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.core.playback.SubtitleTrackKind
import java.util.Locale

/**
 * Subtitle track label formatting, kind classification, MIME inference, and origin display.
 */
internal object SubtitleFormatting {

    private val SIGNS_ONLY_REGEX =
        Regex("""\b(signs?(?:\s*[&+/]\s*songs?)?|songs?|typeset|lyrics?|karaoke|forced|title\s*cards?)\b""", RegexOption.IGNORE_CASE)

    private val SDH_LABEL_REGEX =
        Regex("""\b(sdh|cc|closed\s*captions?|hearing[\s-]*impaired)\b""", RegexOption.IGNORE_CASE)

    private val PURE_LANG_CODE_REGEX = Regex("""^[a-z]{2,3}(?:[-_][a-z0-9]{2,4})?$""", RegexOption.IGNORE_CASE)

    fun classifyTrackKind(track: SubtitleTrack): SubtitleTrackKind =
        classifyLabelKind(label = track.label, isForced = track.isForced)

    fun classifyLabelKind(label: String, isForced: Boolean = false): SubtitleTrackKind {
        val clean = label.trim()
        return when {
            isForced || SIGNS_ONLY_REGEX.containsMatchIn(clean) -> SubtitleTrackKind.SIGNS_AND_SONGS
            SDH_LABEL_REGEX.containsMatchIn(clean) -> SubtitleTrackKind.SDH
            else -> SubtitleTrackKind.FULL
        }
    }

    fun formatPickerLabel(track: SubtitleTrack): String {
        val langDisplay = friendlyLanguageName(track.language)
        val raw = track.label.trim()
            .replace(Regex("""\.(ass|ssa|vtt|srt)$""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (raw.isEmpty() || PURE_LANG_CODE_REGEX.matches(raw)) {
            return if (track.isForced) "$langDisplay (Signs & Songs)" else langDisplay
        }
        val kind = classifyTrackKind(track)
        val hasLangPrefix = raw.contains(langDisplay, ignoreCase = true) ||
            (langDisplay == "Spanish" && raw.contains("español", ignoreCase = true)) ||
            (langDisplay == "Portuguese" && raw.contains("portugu", ignoreCase = true))
        val formatted = if (hasLangPrefix || langDisplay == "Unknown") raw else "$langDisplay ($raw)"
        return if (kind == SubtitleTrackKind.SIGNS_AND_SONGS &&
            !formatted.contains("sign", ignoreCase = true) &&
            !formatted.contains("song", ignoreCase = true) &&
            !formatted.contains("forced", ignoreCase = true)
        ) {
            "$formatted · Signs & Songs"
        } else {
            formatted
        }
    }

    fun formatOriginLabel(
        track: SubtitleTrack,
        boundStream: StreamSource? = null,
        addonNamesById: Map<String, String> = emptyMap(),
    ): String {
        val ownerId = track.sourceAddonId?.takeIf { it.isNotBlank() }
            ?: track.addonId?.takeIf { it.isNotBlank() }
            ?: boundStream?.addonId
        val provider = when {
            ownerId.equals("local", ignoreCase = true) -> "Local"
            ownerId != null -> StreamFormatting.addonDisplayName(
                rawName = addonNamesById[ownerId],
                addonId = ownerId,
            )
            else -> null
        }
        val server = boundStream?.let { StreamFormatting.formatStreamTitle(it) }
            ?.takeIf { it.isNotBlank() && !it.equals(provider, ignoreCase = true) }
        val fmt = track.format.name
        return listOfNotNull(provider, server, fmt).distinct().joinToString(" · ")
    }

    fun toMimeType(format: SubtitleFormat): String = when (format) {
        SubtitleFormat.ASS, SubtitleFormat.SSA -> MimeTypes.TEXT_SSA
        SubtitleFormat.VTT -> MimeTypes.TEXT_VTT
        SubtitleFormat.SRT -> MimeTypes.APPLICATION_SUBRIP
    }

    fun isAssMimeType(mimeType: String?): Boolean {
        val norm = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return norm == MimeTypes.TEXT_SSA ||
            norm == "text/x-ass" ||
            norm == "text/ass" ||
            norm == "application/x-ass" ||
            norm == "text/ssa"
    }

    fun inferFormatFromUrlOrMime(url: String?, mimeType: String?): SubtitleFormat {
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        if (mime.contains("ssa") || mime.contains("ass")) return SubtitleFormat.ASS
        if (mime.contains("vtt")) return SubtitleFormat.VTT
        if (mime.contains("subrip") || mime.contains("srt")) return SubtitleFormat.SRT

        val cleanUrl = url?.substringBefore('?')?.lowercase(Locale.ROOT).orEmpty()
        return when {
            cleanUrl.endsWith(".ass") -> SubtitleFormat.ASS
            cleanUrl.endsWith(".ssa") -> SubtitleFormat.SSA
            cleanUrl.endsWith(".srt") -> SubtitleFormat.SRT
            else -> SubtitleFormat.VTT
        }
    }

    fun friendlyLanguageName(raw: String): String = when (SubtitleEngine.normalizeLanguage(raw)) {
        "en" -> "English"
        "ja" -> "Japanese"
        "es", "es-419" -> "Spanish"
        "pt", "pt-br" -> "Portuguese"
        "fr" -> "French"
        "de" -> "German"
        "ar" -> "Arabic"
        "id" -> "Indonesian"
        "ko" -> "Korean"
        "zh" -> "Chinese"
        "ru" -> "Russian"
        "it" -> "Italian"
        "vi" -> "Vietnamese"
        else -> raw.trim().replaceFirstChar { it.uppercase(Locale.ROOT) }.ifBlank { "Unknown" }
    }
}
