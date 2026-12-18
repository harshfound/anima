package com.anima.app.core.subtitle

import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.SubtitleStyleConfig
import java.util.Locale

/**
 * Pure Kotlin 3-mode ASS/SSA script restyling engine:
 * - [AssOverrideMode.NATIVE]: keeps script bytes completely untouched.
 * - [AssOverrideMode.DIALOGUE_ONLY]: updates only dialogue-like `[V4+ Styles]` entries
 *   (`Default`, `Main`, `Dialogue`, `Subtitle`, `Speech`, etc.) while preserving signs/posters/songs.
 * - [AssOverrideMode.FORCE_OVERRIDE_ALL]: rewrites all styles uniformly and strips conflicting
 *   inline font/color/border/shadow ASS tags from `Dialogue:` events while retaining `\pos`/`\an`.
 */
object AssStyleOverrider {

    private val DIALOGUE_STYLE_TOKENS = setOf(
        "default",
        "main",
        "dialogue",
        "dialog",
        "subtitle",
        "subtitles",
        "speech",
        "italics",
        "italic",
        "flashback",
        "narration",
        "narrator",
        "overlap",
        "thought",
        "thoughts",
        "alt",
    )

    private val NON_DIALOGUE_GUARD_TOKENS = setOf(
        "sign",
        "signs",
        "title",
        "poster",
        "karaoke",
        "song",
        "op",
        "ed",
        "lyrics",
        "note",
        "notes",
        "caption",
        "credits",
    )

    private val OVERRIDE_BLOCK_REGEX = Regex("\\{([^}]*)\\}")
    private val CONFLICTING_ASS_TAG_REGEX = Regex(
        "\\\\(?:fn[^\\\\}]*|fsc[xy]?[0-9.-]*|fs[0-9.-]+|fsp[0-9.-]*|fe[0-9]+|" +
            "[1234]?c(?:&H[0-9A-Fa-f]+&?)?|[1234]?a(?:&H[0-9A-Fa-f]+&?)?|alpha(?:&H[0-9A-Fa-f]+&?)?|" +
            "[xy]?bord[0-9.-]*|[xy]?shad[0-9.-]*|be[0-9.-]*|blur[0-9.-]*|b[01]|r[^\\\\}]*)",
    )

    fun applyOverride(rawBytes: ByteArray, config: SubtitleStyleConfig): ByteArray {
        if (config.assOverrideMode == AssOverrideMode.NATIVE || rawBytes.isEmpty()) {
            return rawBytes
        }
        val text = rawBytes.toString(Charsets.UTF_8)
        if (!text.contains("[V4", ignoreCase = true) && !text.contains("Dialogue:", ignoreCase = true)) {
            return rawBytes
        }

        val isForceAll = config.assOverrideMode == AssOverrideMode.FORCE_OVERRIDE_ALL
        var inStylesSection = false
        var inEventsSection = false
        var styleColumns: Map<String, Int> = emptyMap()
        var eventColumns: Map<String, Int> = emptyMap()

        val out = buildString(text.length + 256) {
            for (rawLine in text.lineSequence()) {
                val trimmed = rawLine.trim()
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    inStylesSection = trimmed.equals("[V4+ Styles]", ignoreCase = true) ||
                        trimmed.equals("[V4 Styles]", ignoreCase = true)
                    inEventsSection = trimmed.equals("[Events]", ignoreCase = true)
                    append(rawLine).append('\n')
                    continue
                }

                if (inStylesSection) {
                    if (trimmed.startsWith("Format:", ignoreCase = true)) {
                        styleColumns = parseFormatColumns(trimmed.substringAfter(':'))
                        append(rawLine).append('\n')
                        continue
                    }
                    if (trimmed.startsWith("Style:", ignoreCase = true)) {
                        val rewritten = rewriteStyleLine(rawLine, styleColumns, config, isForceAll)
                        append(rewritten).append('\n')
                        continue
                    }
                }

                if (inEventsSection) {
                    if (trimmed.startsWith("Format:", ignoreCase = true)) {
                        eventColumns = parseFormatColumns(trimmed.substringAfter(':'))
                        append(rawLine).append('\n')
                        continue
                    }
                    if (trimmed.startsWith("Dialogue:", ignoreCase = true)) {
                        val shouldStrip = if (isForceAll) {
                            true
                        } else {
                            val styleName = extractEventStyle(rawLine, eventColumns)
                            styleName.isNotEmpty() && isDialogueStyleName(styleName)
                        }
                        val outLine = if (shouldStrip) {
                            stripConflictingInlineTags(rawLine, eventColumns)
                        } else {
                            rawLine
                        }
                        append(outLine).append('\n')
                        continue
                    }
                }

                append(rawLine).append('\n')
            }
        }
        return out.toByteArray(Charsets.UTF_8)
    }

    internal fun isDialogueStyleName(styleName: String): Boolean {
        val clean = styleName.trim().lowercase(Locale.ROOT).removePrefix("*")
        if (clean.isEmpty()) return false
        val tokens = clean.split(' ', '_', '-', '.', '/')
            .filter { it.isNotBlank() }
        if (tokens.any { it in NON_DIALOGUE_GUARD_TOKENS }) return false
        if (tokens.any { it in DIALOGUE_STYLE_TOKENS }) return true
        return clean.startsWith("def") || clean.startsWith("dial") || clean.startsWith("main")
    }

    private fun parseFormatColumns(spec: String): Map<String, Int> =
        spec.split(',')
            .mapIndexed { idx, col -> col.trim().lowercase(Locale.ROOT) to idx }
            .toMap()

    private fun rewriteStyleLine(
        line: String,
        columns: Map<String, Int>,
        config: SubtitleStyleConfig,
        forceAll: Boolean,
    ): String {
        val prefix = line.substringBefore(':')
        val body = line.substringAfter(':', missingDelimiterValue = "")
        if (body.isBlank()) return line

        val parts = body.trimStart().split(',').toMutableList()
        val nameIdx = columns["name"] ?: 0
        val styleName = parts.getOrNull(nameIdx)?.trim().orEmpty()
        if (!forceAll && !isDialogueStyleName(styleName)) {
            return line
        }

        val fontIdx = columns["fontname"] ?: 1
        val primaryIdx = columns["primarycolour"] ?: 3
        val outlineColIdx = columns["outlinecolour"] ?: 5
        val backColIdx = columns["backcolour"] ?: 6
        val boldIdx = columns["bold"] ?: 7
        val borderStyleIdx = columns["borderstyle"]
        val outlineIdx = columns["outline"]
        val shadowIdx = columns["shadow"]
        val marginVIdx = columns["marginv"]

        setCol(parts, fontIdx, config.font.assFontName)
        setCol(parts, primaryIdx, config.color.assPrimaryColour)
        setCol(parts, outlineColIdx, "&H00000000")
        setCol(parts, boldIdx, "-1")

        val bgAlpha = config.backgroundOpacity.coerceIn(0f, 0.75f)
        if (bgAlpha > 0.01f) {
            val assAlpha = ((1f - bgAlpha) * 255f).toInt().coerceIn(0, 255)
            val hexAlpha = assAlpha.toString(16).uppercase(Locale.ROOT).padStart(2, '0')
            setCol(parts, borderStyleIdx, "3")
            setCol(parts, backColIdx, "&H${hexAlpha}000000")
        } else {
            setCol(parts, borderStyleIdx, "1")
            setCol(parts, backColIdx, "&H80000000")
        }

        val outlineVal = config.outlineWidthPx.coerceIn(0f, 4f)
        setCol(parts, outlineIdx, "%.1f".format(java.util.Locale.US, outlineVal))
        val shadowVal = if (config.dropShadowEnabled && bgAlpha <= 0.01f) 1.2f else 0.0f
        setCol(parts, shadowIdx, "%.1f".format(java.util.Locale.US, shadowVal))

        if (marginVIdx != null && marginVIdx in parts.indices) {
            val currentMargin = parts[marginVIdx].trim().toIntOrNull() ?: 24
            val scaledMargin = (currentMargin + (config.bottomMarginDp - 24)).coerceIn(8, 120)
            parts[marginVIdx] = scaledMargin.toString()
        }

        return "$prefix: ${parts.joinToString(",")}"
    }

    private fun extractEventStyle(line: String, columns: Map<String, Int>): String {
        val styleIdx = columns["style"] ?: 3
        val colCount = columns.size.coerceAtLeast(10)
        val body = line.substringAfter(':', missingDelimiterValue = "").trimStart()
        val parts = body.split(',', limit = colCount)
        return parts.getOrNull(styleIdx)?.trim().orEmpty()
    }

    private fun stripConflictingInlineTags(line: String, columns: Map<String, Int>): String {
        val textIdx = columns["text"] ?: 9
        val colCount = columns.size.coerceAtLeast(textIdx + 1)
        val prefix = line.substringBefore(':')
        val body = line.substringAfter(':', missingDelimiterValue = "").trimStart()
        val parts = body.split(',', limit = colCount).toMutableList()
        val textField = parts.getOrNull(textIdx) ?: return line

        val cleanedText = OVERRIDE_BLOCK_REGEX.replace(textField) { match ->
            val inner = match.groupValues[1]
            val kept = CONFLICTING_ASS_TAG_REGEX.replace(inner, "")
            if (kept.isBlank()) "" else "{$kept}"
        }
        parts[textIdx] = cleanedText
        return "$prefix: ${parts.joinToString(",")}"
    }

    private fun setCol(parts: MutableList<String>, index: Int?, value: String) {
        if (index != null && index in parts.indices) {
            parts[index] = value
        }
    }
}
