package com.anima.app.core.datastore

import androidx.compose.runtime.Immutable
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleStyleConfig

enum class NavBarStyle(val wireValue: String, val displayLabel: String) {
    ADAPTIVE("floating", "Adaptive Pill"),
    EXPANDED("expanded", "Always Expanded"),
    COMPACT("compact", "Compact Pill"),
    DOCKED("docked", "Docked"),
    ;

    companion object {
        fun fromWire(value: String?): NavBarStyle =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: ADAPTIVE
    }
}

enum class DetailsBackgroundMode(
    val wireValue: String,
    val displayLabel: String,
    val description: String,
) {
    NORMAL(
        wireValue = "normal",
        displayLabel = "Normal",
        description = "Pure OLED black backdrop with clean poster fade.",
    ),
    CINEMATIC(
        wireValue = "cinematic",
        displayLabel = "Cinematic",
        description = "Softly blurred atmospheric artwork extending behind the entire Details view.",
    ),
    DOMINANT_COLOR(
        wireValue = "dominant_color",
        displayLabel = "Dominant Color",
        description = "Adaptive palette tint sampled from the title's key artwork.",
    ),
    ;

    companion object {
        fun fromWire(value: String?): DetailsBackgroundMode =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: CINEMATIC
    }
}

/**
 * User-configurable app, player, and addon runtime preferences.
 *
 * Official Anima OTA manifest & mirror URLs remain internal runtime defaults
 * and are intentionally omitted from [UserPreferences].
 */
@Immutable
data class UserPreferences(
    val preferredCategory: AudioCategory = AudioCategory.SUB,
    val preferredQuality: String = "1080p",
    val preferredSubtitleLang: String = "en",
    val subtitleFontSizeSp: Float = 17f,
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val autoSkipIntro: Boolean = true,
    val autoSkipOutro: Boolean = false,
    val autoPlayNext: Boolean = true,
    val preferLibassSubtitles: Boolean = true,
    val showAdultContent: Boolean = false,
    val navBarStyle: NavBarStyle = NavBarStyle.ADAPTIVE,
    val navBarGlowEnabled: Boolean = true,
    val detailsBackgroundMode: DetailsBackgroundMode = DetailsBackgroundMode.CINEMATIC,
    val hapticsEnabled: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
    val wifiOnlyDownloads: Boolean = false,
    val tmdbApiKey: String = "",
    val customRepoUrls: List<String> = emptyList(),
    val disabledAddonIds: Set<String> = emptySet(),
    val addonSettingsJson: Map<String, String> = emptyMap(),
)
