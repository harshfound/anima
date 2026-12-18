package com.anima.app.core.subtitle

import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.SubtitleTrackKind
import java.util.Locale

/**
 * Subtitle deduplication, zero-loss auto-selection ranking, language-filtered picker shaping,
 * and hardsub guard. Formatting and Media3 parser/Compose overlay live in dedicated siblings.
 */
object SubtitleEngine {

    private val languageAliases = mapOf(
        "en" to "en",
        "eng" to "en",
        "english" to "en",
        "en-us" to "en",
        "en-gb" to "en",
        "ja" to "ja",
        "jpn" to "ja",
        "jp" to "ja",
        "japanese" to "ja",
        "es" to "es",
        "spa" to "es",
        "spanish" to "es",
        "es-la" to "es-419",
        "es-419" to "es-419",
        "latino" to "es-419",
        "pt" to "pt",
        "por" to "pt",
        "pt-br" to "pt-br",
        "portuguese" to "pt",
        "fr" to "fr",
        "fre" to "fr",
        "fra" to "fr",
        "french" to "fr",
        "de" to "de",
        "ger" to "de",
        "deu" to "de",
        "german" to "de",
        "ar" to "ar",
        "ara" to "ar",
        "arabic" to "ar",
        "id" to "id",
        "ind" to "id",
        "indonesian" to "id",
        "vi" to "vi",
        "vie" to "vi",
        "vietnamese" to "vi",
        "zh" to "zh",
        "chi" to "zh",
        "zho" to "zh",
        "chinese" to "zh",
        "ko" to "ko",
        "kor" to "ko",
        "korean" to "ko",
        "ru" to "ru",
        "rus" to "ru",
        "russian" to "ru",
        "it" to "it",
        "ita" to "it",
        "italian" to "it",
    )

    private data class DedupKey(
        val ownerAddon: String,
        val normalizedLang: String,
        val normalizedLabel: String,
        val formatGroup: String,
        val hostAndPath: String,
    )

    private val NON_DIALOGUE_LABEL_REGEX =
        Regex("""\b(signs?|songs?|sdh|cc|forced|commentary)\b""", RegexOption.IGNORE_CASE)
    private val BRACKETED_REGEX = Regex("""\[[^\]]*]""")
    private val PAREN_REGEX = Regex("""\([^)]*\)""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun normalizeLanguage(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.ROOT).replace('_', '-')
        if (cleaned.isEmpty()) return "und"
        languageAliases[cleaned]?.let { return it }
        val base = cleaned.substringBefore('-')
        return languageAliases[base] ?: base
    }

    fun languagesMatch(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return normalizeLanguage(a) == normalizeLanguage(b)
    }

    fun shouldAutoDisableSoftSubtitles(
        activeSource: StreamSource?,
        preferredSubtitleLang: String,
    ): Boolean {
        if (activeSource == null || activeSource.presentation != StreamPresentation.HARDSUB) {
            return false
        }
        val burned = activeSource.burnedInSubLang?.trim()?.takeIf { it.isNotEmpty() }
        return if (burned != null) {
            languagesMatch(burned, preferredSubtitleLang)
        } else {
            normalizeLanguage(preferredSubtitleLang) == "en"
        }
    }

    fun rankAndDeduplicate(
        tracks: List<SubtitleTrack>,
        preferredLanguage: String = "en",
        activeStreamId: String? = null,
        isDubMode: Boolean = false,
        preferLibass: Boolean = true,
        activeAddonId: String? = null,
    ): List<SubtitleTrack> {
        if (tracks.isEmpty()) return emptyList()
        val normPref = normalizeLanguage(preferredLanguage)

        val byUrl = LinkedHashMap<String, SubtitleTrack>(tracks.size)
        for (track in tracks) {
            val cleanUrl = track.url.trim()
            if (cleanUrl.isEmpty()) continue
            val normalized = if (cleanUrl == track.url) track else track.copy(url = cleanUrl)
            val existing = byUrl[cleanUrl]
            if (existing == null ||
                trackQualityScore(normalized, activeStreamId, isDubMode, preferLibass, activeAddonId) >
                trackQualityScore(existing, activeStreamId, isDubMode, preferLibass, activeAddonId)
            ) {
                byUrl[cleanUrl] = normalized
            }
        }

        val byKey = LinkedHashMap<DedupKey, SubtitleTrack>(byUrl.size)
        for (track in byUrl.values) {
            val owner = (track.sourceAddonId ?: track.addonId).orEmpty().trim().lowercase(Locale.ROOT)
            val normLang = normalizeLanguage(track.language)
            val hostAndPath = extractHostAndPath(track.url)
            val key = DedupKey(
                ownerAddon = owner,
                normalizedLang = normLang,
                normalizedLabel = normalizeLabel(track.label, track.language),
                formatGroup = if (track.format == SubtitleFormat.ASS || track.format == SubtitleFormat.SSA) {
                    "ass"
                } else {
                    track.format.name.lowercase(Locale.ROOT)
                },
                hostAndPath = if (owner.isBlank()) hostAndPath else "",
            )
            val existing = byKey[key]
            if (existing == null ||
                trackQualityScore(track, activeStreamId, isDubMode, preferLibass, activeAddonId) >
                trackQualityScore(existing, activeStreamId, isDubMode, preferLibass, activeAddonId)
            ) {
                byKey[key] = track
            }
        }

        return byKey.values.sortedWith(
            compareByDescending<SubtitleTrack> { normalizeLanguage(it.language) == normPref }
                .thenByDescending { !activeStreamId.isNullOrBlank() && it.boundStreamId == activeStreamId }
                .thenByDescending {
                    trackQualityScore(it, activeStreamId, isDubMode, preferLibass, activeAddonId)
                }
                .thenBy { normalizeLanguage(it.language) }
                .thenBy { it.label.lowercase(Locale.ROOT) },
        )
    }

    fun orderPickerOptionsPinningPreferred(
        options: List<SubtitleOption>,
        preferredLanguage: String,
    ): List<SubtitleOption> {
        val offOption = options.filter { it.isOff }
        val nonOff = options.filterNot { it.isOff }
        val preferred = nonOff.filter { languagesMatch(it.language, preferredLanguage) }
        val englishRest = if (!languagesMatch(preferredLanguage, "en")) {
            nonOff.filter { !languagesMatch(it.language, preferredLanguage) && languagesMatch(it.language, "en") }
        } else {
            emptyList()
        }
        val others = nonOff
            .filter { !languagesMatch(it.language, preferredLanguage) && !languagesMatch(it.language, "en") }
            .sortedWith(compareBy<SubtitleOption> { SubtitleFormatting.friendlyLanguageName(it.language) }.thenBy { it.label })
        return offOption + preferred + englishRest + others
    }

    fun filterPickerOptionsByLanguage(
        options: List<SubtitleOption>,
        preferredLanguage: String,
    ): List<SubtitleOption> {
        val offOption = options.filter { it.isOff }
        val nonOff = options.filterNot { it.isOff }
        val matched = nonOff.filter { languagesMatch(it.language, preferredLanguage) }
        return offOption + matched.ifEmpty { nonOff }
    }

    fun extractOtherLanguageOptions(
        options: List<SubtitleOption>,
        preferredLanguage: String,
    ): List<SubtitleOption> {
        val nonOff = options.filterNot { it.isOff }
        val hasPreferredMatch = nonOff.any { languagesMatch(it.language, preferredLanguage) }
        if (!hasPreferredMatch) return emptyList()
        return nonOff
            .filterNot { languagesMatch(it.language, preferredLanguage) }
            .sortedWith(compareBy<SubtitleOption> { SubtitleFormatting.friendlyLanguageName(it.language) }.thenBy { it.label })
    }

    fun classifyTrackKind(track: SubtitleTrack): SubtitleTrackKind =
        SubtitleFormatting.classifyTrackKind(track)

    fun classifyLabelKind(label: String, isForced: Boolean = false): SubtitleTrackKind =
        SubtitleFormatting.classifyLabelKind(label, isForced)

    fun formatPickerLabel(track: SubtitleTrack): String =
        SubtitleFormatting.formatPickerLabel(track)

    fun formatOriginLabel(
        track: SubtitleTrack,
        boundStream: StreamSource? = null,
        addonNamesById: Map<String, String> = emptyMap(),
    ): String = SubtitleFormatting.formatOriginLabel(track, boundStream, addonNamesById)

    fun toMimeType(format: SubtitleFormat): String =
        SubtitleFormatting.toMimeType(format)

    fun isAssMimeType(mimeType: String?): Boolean =
        SubtitleFormatting.isAssMimeType(mimeType)

    fun inferFormatFromUrlOrMime(url: String?, mimeType: String?): SubtitleFormat =
        SubtitleFormatting.inferFormatFromUrlOrMime(url, mimeType)

    private fun trackQualityScore(
        track: SubtitleTrack,
        activeStreamId: String?,
        isDubMode: Boolean,
        preferLibass: Boolean,
        activeAddonId: String? = null,
    ): Int {
        var score = 0
        if (!activeStreamId.isNullOrBlank() && track.boundStreamId == activeStreamId) score += 1000
        if (!track.isExternal) score += 300
        val isSignsOrSdh = track.isForced || NON_DIALOGUE_LABEL_REGEX.containsMatchIn(track.label)
        if (isDubMode) {
            if (isSignsOrSdh) score += 250 else score -= 50
        } else {
            if (isSignsOrSdh) score -= 300
        }
        if (track.isDefault) score += 50
        if (!activeAddonId.isNullOrBlank() &&
            (track.sourceAddonId ?: track.addonId).equals(activeAddonId, ignoreCase = true)
        ) {
            score += 40
        }
        if (track.headers.isNotEmpty()) score += 20
        score += when (track.format) {
            SubtitleFormat.ASS -> if (preferLibass) 120 else 70
            SubtitleFormat.SSA -> if (preferLibass) 115 else 65
            SubtitleFormat.VTT -> 80
            SubtitleFormat.SRT -> 60
        }
        return score
    }

    private fun extractHostAndPath(url: String): String {
        val noQuery = url.substringBefore('?').substringBefore('#')
        return noQuery.substringAfter("://", noQuery).lowercase(Locale.ROOT)
    }

    private fun normalizeLabel(label: String, lang: String): String {
        val trimmed = label.trim().lowercase(Locale.ROOT)
            .replace(BRACKETED_REGEX, "")
            .replace(PAREN_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return trimmed.ifEmpty { normalizeLanguage(lang) }
    }
}
