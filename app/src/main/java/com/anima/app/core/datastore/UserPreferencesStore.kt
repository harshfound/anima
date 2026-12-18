package com.anima.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.anima.app.core.engine.EnginePreferencesProvider
import com.anima.app.core.engine.EngineRuntimePreferences
import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import com.anima.app.core.model.SubtitleStyleConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.Locale

private val Context.animaUserPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "anima_preferences",
)

class UserPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = DefaultJson,
) : EnginePreferencesProvider {

    constructor(context: Context, json: Json = DefaultJson) : this(
        dataStore = context.applicationContext.animaUserPreferencesDataStore,
        json = json,
    )

    val preferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }
        .map(::mapPreferences)

    suspend fun current(): UserPreferences = preferencesFlow.first()

    override suspend fun currentRuntimePreferences(): EngineRuntimePreferences {
        val prefs = current()
        return EngineRuntimePreferences(
            preferredCategory = prefs.preferredCategory,
            showAdultContent = prefs.showAdultContent,
            otaManifestUrl = EngineRuntimePreferences.DEFAULT_OTA_MANIFEST_URL,
            otaMirrorManifestUrl = EngineRuntimePreferences.DEFAULT_OTA_MIRROR_MANIFEST_URL,
            mirrorsUrl = EngineRuntimePreferences.DEFAULT_MIRRORS_URL,
            mirrorsCdnUrl = EngineRuntimePreferences.DEFAULT_MIRRORS_CDN_URL,
            customRepoUrls = prefs.customRepoUrls,
            disabledAddonIds = prefs.disabledAddonIds,
            addonSettingsJson = prefs.addonSettingsJson,
        )
    }

    suspend fun setPreferredCategory(category: AudioCategory) {
        dataStore.edit { it[Keys.PREFERRED_CATEGORY] = category.wireValue }
    }

    suspend fun setPreferredQuality(quality: String) {
        dataStore.edit { it[Keys.PREFERRED_QUALITY] = quality.trim().ifBlank { "1080p" } }
    }

    suspend fun setPreferredSubtitleLang(lang: String) {
        dataStore.edit { it[Keys.PREFERRED_SUBTITLE_LANG] = lang.trim().lowercase(Locale.ROOT).ifBlank { "en" } }
    }

    suspend fun setSubtitleFontSizeSp(sizeSp: Float) {
        dataStore.edit { it[Keys.SUBTITLE_FONT_SIZE_SP] = sizeSp.coerceIn(10f, 36f) }
    }

    suspend fun setSubtitleStyle(style: SubtitleStyleConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.SUBTITLE_FONT] = style.font.wireValue
            prefs[Keys.SUBTITLE_COLOR] = style.color.wireValue
            prefs[Keys.SUBTITLE_OUTLINE_PX] = style.outlineWidthPx.coerceIn(0f, 4f)
            prefs[Keys.SUBTITLE_DROP_SHADOW] = style.dropShadowEnabled
            prefs[Keys.SUBTITLE_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 0.75f)
            prefs[Keys.SUBTITLE_FONT_SCALE] = style.fontScale.coerceIn(0.75f, 1.5f)
            prefs[Keys.SUBTITLE_BOTTOM_MARGIN_DP] = style.bottomMarginDp.coerceIn(8, 64)
            prefs[Keys.ASS_OVERRIDE_MODE] = style.assOverrideMode.wireValue
            prefs[Keys.SUBTITLES_ON_DUB] = style.subtitlesOnDub
        }
    }

    suspend fun setSubtitleFontScale(scale: Float) {
        dataStore.edit { it[Keys.SUBTITLE_FONT_SCALE] = scale.coerceIn(0.75f, 1.5f) }
    }

    suspend fun setAutoSkipIntro(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SKIP_INTRO] = enabled }
    }

    suspend fun setAutoSkipOutro(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SKIP_OUTRO] = enabled }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setPreferLibassSubtitles(enabled: Boolean) {
        dataStore.edit { it[Keys.PREFER_LIBASS_SUBTITLES] = enabled }
    }

    suspend fun setShowAdultContent(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_ADULT_CONTENT] = show }
    }

    suspend fun setNavBarStyle(style: NavBarStyle) {
        dataStore.edit { it[Keys.NAV_BAR_STYLE] = style.wireValue }
    }

    suspend fun setNavBarGlowEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NAV_BAR_GLOW_ENABLED] = enabled }
    }

    suspend fun setDetailsBackgroundMode(mode: DetailsBackgroundMode) {
        dataStore.edit { it[Keys.DETAILS_BACKGROUND_MODE] = mode.wireValue }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        dataStore.edit { it[Keys.DOUBLE_TAP_SEEK_SECONDS] = seconds.coerceIn(5, 30) }
    }

    suspend fun setWifiOnlyDownloads(wifiOnly: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = wifiOnly }
    }

    suspend fun setTmdbApiKey(apiKey: String) {
        dataStore.edit { it[Keys.TMDB_API_KEY] = apiKey.trim() }
    }

    suspend fun setAddonEnabled(addonId: String, enabled: Boolean) {
        val normalized = addonId.trim()
        if (normalized.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.DISABLED_ADDON_IDS].orEmpty().toMutableSet()
            if (enabled) current.remove(normalized) else current.add(normalized)
            prefs[Keys.DISABLED_ADDON_IDS] = current
        }
    }

    suspend fun setAddonSettingsJson(addonId: String, settingsJson: String) {
        val normalized = addonId.trim()
        if (normalized.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeStringMap(prefs[Keys.ADDON_SETTINGS_JSON]).toMutableMap()
            if (settingsJson.isBlank() || settingsJson.trim() == "{}") {
                current.remove(normalized)
            } else {
                current[normalized] = settingsJson
            }
            prefs[Keys.ADDON_SETTINGS_JSON] = json.encodeToString(current)
        }
    }

    override suspend fun seedDefaultDisabledAddons(addonIds: Set<String>) {
        if (addonIds.isEmpty()) return
        dataStore.edit { prefs ->
            val alreadySeeded = prefs[Keys.SEEDED_DEFAULT_DISABLED_IDS] ?: emptySet()
            val newlyDisabled = addonIds - alreadySeeded
            if (newlyDisabled.isNotEmpty()) {
                prefs[Keys.DISABLED_ADDON_IDS] = (prefs[Keys.DISABLED_ADDON_IDS] ?: emptySet()) + newlyDisabled
                prefs[Keys.SEEDED_DEFAULT_DISABLED_IDS] = alreadySeeded + newlyDisabled
            }
        }
    }

    suspend fun addCustomRepoUrl(url: String) {
        val cleaned = url.trim()
        if (cleaned.isEmpty()) return
        dataStore.edit { prefs ->
            val updated = (resolveCustomRepoUrls(prefs[Keys.CUSTOM_REPO_URLS_JSON]) + cleaned).distinct()
            prefs[Keys.CUSTOM_REPO_URLS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removeCustomRepoUrl(url: String) {
        val cleaned = url.trim()
        dataStore.edit { prefs ->
            val updated = resolveCustomRepoUrls(prefs[Keys.CUSTOM_REPO_URLS_JSON]).filterNot { it == cleaned }
            prefs[Keys.CUSTOM_REPO_URLS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun restoreFromBackup(restored: UserPreferences) {
        dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_CATEGORY] = restored.preferredCategory.wireValue
            prefs[Keys.PREFERRED_QUALITY] = restored.preferredQuality
            prefs[Keys.PREFERRED_SUBTITLE_LANG] = restored.preferredSubtitleLang
            prefs[Keys.SUBTITLE_FONT_SIZE_SP] = restored.subtitleFontSizeSp.coerceIn(10f, 36f)
            prefs[Keys.SUBTITLE_FONT] = restored.subtitleStyle.font.wireValue
            prefs[Keys.SUBTITLE_COLOR] = restored.subtitleStyle.color.wireValue
            prefs[Keys.SUBTITLE_OUTLINE_PX] = restored.subtitleStyle.outlineWidthPx.coerceIn(0f, 4f)
            prefs[Keys.SUBTITLE_DROP_SHADOW] = restored.subtitleStyle.dropShadowEnabled
            prefs[Keys.SUBTITLE_BG_OPACITY] = restored.subtitleStyle.backgroundOpacity.coerceIn(0f, 0.75f)
            prefs[Keys.SUBTITLE_FONT_SCALE] = restored.subtitleStyle.fontScale.coerceIn(0.75f, 1.5f)
            prefs[Keys.SUBTITLE_BOTTOM_MARGIN_DP] = restored.subtitleStyle.bottomMarginDp.coerceIn(8, 64)
            prefs[Keys.ASS_OVERRIDE_MODE] = restored.subtitleStyle.assOverrideMode.wireValue
            prefs[Keys.SUBTITLES_ON_DUB] = restored.subtitleStyle.subtitlesOnDub
            prefs[Keys.AUTO_SKIP_INTRO] = restored.autoSkipIntro
            prefs[Keys.AUTO_SKIP_OUTRO] = restored.autoSkipOutro
            prefs[Keys.AUTO_PLAY_NEXT] = restored.autoPlayNext
            prefs[Keys.PREFER_LIBASS_SUBTITLES] = restored.preferLibassSubtitles
            prefs[Keys.SHOW_ADULT_CONTENT] = restored.showAdultContent
            prefs[Keys.NAV_BAR_STYLE] = restored.navBarStyle.wireValue
            prefs[Keys.DETAILS_BACKGROUND_MODE] = restored.detailsBackgroundMode.wireValue
            prefs[Keys.WIFI_ONLY_DOWNLOADS] = restored.wifiOnlyDownloads
            prefs[Keys.TMDB_API_KEY] = restored.tmdbApiKey
            prefs[Keys.CUSTOM_REPO_URLS_JSON] = json.encodeToString(restored.customRepoUrls)
            prefs[Keys.DISABLED_ADDON_IDS] = restored.disabledAddonIds
            prefs[Keys.ADDON_SETTINGS_JSON] = json.encodeToString(restored.addonSettingsJson)
        }
    }

    suspend fun resetDefaults() {
        dataStore.edit { it.clear() }
    }

    private fun mapPreferences(prefs: Preferences): UserPreferences = UserPreferences(
        preferredCategory = AudioCategory.fromWire(prefs[Keys.PREFERRED_CATEGORY]),
        preferredQuality = prefs[Keys.PREFERRED_QUALITY] ?: "1080p",
        preferredSubtitleLang = prefs[Keys.PREFERRED_SUBTITLE_LANG] ?: "en",
        subtitleFontSizeSp = (prefs[Keys.SUBTITLE_FONT_SIZE_SP] ?: 17f).coerceIn(10f, 36f),
        subtitleStyle = SubtitleStyleConfig(
            font = SubtitleFontOption.fromWire(prefs[Keys.SUBTITLE_FONT]),
            color = SubtitleColorOption.fromWire(prefs[Keys.SUBTITLE_COLOR]),
            outlineWidthPx = (prefs[Keys.SUBTITLE_OUTLINE_PX] ?: 1.8f).coerceIn(0f, 4f),
            dropShadowEnabled = prefs[Keys.SUBTITLE_DROP_SHADOW] ?: true,
            backgroundOpacity = (prefs[Keys.SUBTITLE_BG_OPACITY] ?: 0f).coerceIn(0f, 0.75f),
            fontScale = (prefs[Keys.SUBTITLE_FONT_SCALE] ?: 1.0f).coerceIn(0.75f, 1.5f),
            bottomMarginDp = (prefs[Keys.SUBTITLE_BOTTOM_MARGIN_DP] ?: 24).coerceIn(8, 64),
            assOverrideMode = AssOverrideMode.fromWire(prefs[Keys.ASS_OVERRIDE_MODE]),
            subtitlesOnDub = prefs[Keys.SUBTITLES_ON_DUB] ?: false,
        ),
        autoSkipIntro = prefs[Keys.AUTO_SKIP_INTRO] ?: true,
        autoSkipOutro = prefs[Keys.AUTO_SKIP_OUTRO] ?: false,
        autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
        preferLibassSubtitles = prefs[Keys.PREFER_LIBASS_SUBTITLES] ?: true,
        showAdultContent = prefs[Keys.SHOW_ADULT_CONTENT] ?: false,
        navBarStyle = NavBarStyle.fromWire(prefs[Keys.NAV_BAR_STYLE]),
        navBarGlowEnabled = prefs[Keys.NAV_BAR_GLOW_ENABLED] ?: true,
        detailsBackgroundMode = DetailsBackgroundMode.fromWire(prefs[Keys.DETAILS_BACKGROUND_MODE]),
        hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
        doubleTapSeekSeconds = (prefs[Keys.DOUBLE_TAP_SEEK_SECONDS] ?: 10).coerceIn(5, 30),
        wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
        tmdbApiKey = prefs[Keys.TMDB_API_KEY] ?: "",
        customRepoUrls = resolveCustomRepoUrls(prefs[Keys.CUSTOM_REPO_URLS_JSON]),
        disabledAddonIds = prefs[Keys.DISABLED_ADDON_IDS] ?: emptySet(),
        addonSettingsJson = decodeStringMap(prefs[Keys.ADDON_SETTINGS_JSON]),
    )

    private fun resolveCustomRepoUrls(raw: String?): List<String> =
        if (raw == null) DEFAULT_REPO_URLS else decodeStringList(raw)

    private fun decodeStringList(raw: String?): List<String> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        }

    private fun decodeStringMap(raw: String?): Map<String, String> =
        if (raw.isNullOrBlank()) {
            emptyMap()
        } else {
            runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
        }

    private object Keys {
        val PREFERRED_CATEGORY = stringPreferencesKey("preferred_category")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val PREFERRED_SUBTITLE_LANG = stringPreferencesKey("preferred_subtitle_lang")
        val SUBTITLE_FONT_SIZE_SP = floatPreferencesKey("subtitle_font_size_sp")
        val SUBTITLE_FONT = stringPreferencesKey("subtitle_font")
        val SUBTITLE_COLOR = stringPreferencesKey("subtitle_color")
        val SUBTITLE_OUTLINE_PX = floatPreferencesKey("subtitle_outline_px")
        val SUBTITLE_DROP_SHADOW = booleanPreferencesKey("subtitle_drop_shadow")
        val SUBTITLE_BG_OPACITY = floatPreferencesKey("subtitle_bg_opacity")
        val SUBTITLE_FONT_SCALE = floatPreferencesKey("subtitle_font_scale")
        val SUBTITLE_BOTTOM_MARGIN_DP = intPreferencesKey("subtitle_bottom_margin_dp")
        val ASS_OVERRIDE_MODE = stringPreferencesKey("ass_override_mode")
        val SUBTITLES_ON_DUB = booleanPreferencesKey("subtitles_on_dub")
        val AUTO_SKIP_INTRO = booleanPreferencesKey("auto_skip_intro")
        val AUTO_SKIP_OUTRO = booleanPreferencesKey("auto_skip_outro")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val PREFER_LIBASS_SUBTITLES = booleanPreferencesKey("prefer_libass_subtitles")
        val SHOW_ADULT_CONTENT = booleanPreferencesKey("show_adult_content")
        val NAV_BAR_STYLE = stringPreferencesKey("nav_bar_style")
        val NAV_BAR_GLOW_ENABLED = booleanPreferencesKey("nav_bar_glow_enabled")
        val DETAILS_BACKGROUND_MODE = stringPreferencesKey("details_background_mode")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val DOUBLE_TAP_SEEK_SECONDS = intPreferencesKey("double_tap_seek_seconds")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val CUSTOM_REPO_URLS_JSON = stringPreferencesKey("custom_repo_urls_json")
        val DISABLED_ADDON_IDS = stringSetPreferencesKey("disabled_addon_ids")
        val SEEDED_DEFAULT_DISABLED_IDS = stringSetPreferencesKey("seeded_default_disabled_ids")
        val ADDON_SETTINGS_JSON = stringPreferencesKey("addon_settings_json")
    }

    companion object {
        const val DEFAULT_WORKER_REPO_URL = "https://addon.rawsilex.workers.dev/manifest.json"
        val DEFAULT_REPO_URLS = listOf(DEFAULT_WORKER_REPO_URL)

        val DefaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }
}
