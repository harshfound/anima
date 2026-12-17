package com.anima.app.core.model

import androidx.compose.runtime.Immutable

enum class SubtitleFontOption(
    val wireValue: String,
    val displayName: String,
    val tagline: String,
    val assFontName: String,
) {
    OPEN_SANS(
        wireValue = "open_sans",
        displayName = "Open Sans",
        tagline = "Clean default",
        assFontName = "Open Sans SemiBold",
    ),
    GANDHI_SANS(
        wireValue = "gandhi_sans",
        displayName = "Gandhi Sans",
        tagline = "Fansub gold",
        assFontName = "Gandhi Sans",
    ),
    FIRA_SANS(
        wireValue = "fira_sans",
        displayName = "Fira Sans",
        tagline = "Classic stream",
        assFontName = "Fira Sans SemiBold",
    ),
    CABIN(
        wireValue = "cabin",
        displayName = "Cabin",
        tagline = "Soft humanist",
        assFontName = "Cabin",
    ),
    ATKINSON(
        wireValue = "atkinson",
        displayName = "Atkinson",
        tagline = "High legibility",
        assFontName = "Atkinson Hyperlegible",
    ),
    ROBOTO(
        wireValue = "roboto",
        displayName = "Roboto",
        tagline = "System clean",
        assFontName = "Roboto",
    );

    companion object {
        fun fromWire(value: String?): SubtitleFontOption =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: OPEN_SANS
    }
}

enum class SubtitleColorOption(
    val wireValue: String,
    val displayName: String,
    val argb: Long,
    /** ASS `&HAABBGGRR` primary text color format. */
    val assPrimaryColour: String,
) {
    PURE_WHITE(
        wireValue = "pure_white",
        displayName = "Pure White",
        argb = 0xFFFFFFFFL,
        assPrimaryColour = "&H00FFFFFF",
    ),
    SOFT_WHITE(
        wireValue = "soft_white",
        displayName = "Soft White",
        argb = 0xFFEAEAEAL,
        assPrimaryColour = "&H00EAEAEA",
    ),
    RETRO_YELLOW(
        wireValue = "retro_yellow",
        displayName = "Retro Yellow",
        argb = 0xFFFFE866L,
        assPrimaryColour = "&H0066E8FF",
    );

    companion object {
        fun fromWire(value: String?): SubtitleColorOption =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: PURE_WHITE
    }
}

enum class AssOverrideMode(
    val wireValue: String,
    val displayName: String,
    val description: String,
) {
    NATIVE(
        wireValue = "native",
        displayName = "Native",
        description = "Preserve original fansub fonts, colors, and typesetting",
    ),
    DIALOGUE_ONLY(
        wireValue = "dialogue_only",
        displayName = "Dialogue Only",
        description = "Apply your style to dialogue while keeping signs & songs intact",
    ),
    FORCE_OVERRIDE_ALL(
        wireValue = "force_all",
        displayName = "Force All",
        description = "Enforce your font, color, and outline uniformly across all lines",
    );

    companion object {
        fun fromWire(value: String?): AssOverrideMode =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: NATIVE
    }
}

@Immutable
data class SubtitleStyleConfig(
    val font: SubtitleFontOption = SubtitleFontOption.OPEN_SANS,
    val color: SubtitleColorOption = SubtitleColorOption.PURE_WHITE,
    val outlineWidthPx: Float = 1.8f,
    val dropShadowEnabled: Boolean = true,
    val backgroundOpacity: Float = 0.0f,
    val fontScale: Float = 1.0f,
    val bottomMarginDp: Int = 24,
    val assOverrideMode: AssOverrideMode = AssOverrideMode.NATIVE,
    val subtitlesOnDub: Boolean = false,
)
