package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AnimeFormat {
    @SerialName("TV")
    TV,

    @SerialName("TV_SHORT")
    TV_SHORT,

    @SerialName("MOVIE")
    MOVIE,

    @SerialName("OVA")
    OVA,

    @SerialName("ONA")
    ONA,

    @SerialName("SPECIAL")
    SPECIAL,

    @SerialName("MUSIC")
    MUSIC,

    @SerialName("UNKNOWN")
    UNKNOWN,
}

@Serializable
enum class AnimeStatus {
    @SerialName("RELEASING")
    RELEASING,

    @SerialName("FINISHED")
    FINISHED,

    @SerialName("NOT_YET_RELEASED")
    NOT_YET_RELEASED,

    @SerialName("CANCELLED")
    CANCELLED,

    @SerialName("HIATUS")
    HIATUS,

    @SerialName("UNKNOWN")
    UNKNOWN,
}

@Serializable
enum class AnimeSeason {
    @SerialName("WINTER")
    WINTER,

    @SerialName("SPRING")
    SPRING,

    @SerialName("SUMMER")
    SUMMER,

    @SerialName("FALL")
    FALL,
}

@Serializable
enum class RelationType {
    @SerialName("PREQUEL")
    PREQUEL,

    @SerialName("SEQUEL")
    SEQUEL,

    @SerialName("PARENT")
    PARENT,

    @SerialName("SIDE_STORY")
    SIDE_STORY,

    @SerialName("SPIN_OFF")
    SPIN_OFF,

    @SerialName("ALTERNATIVE")
    ALTERNATIVE,

    @SerialName("SUMMARY")
    SUMMARY,

    @SerialName("CHARACTER")
    CHARACTER,

    @SerialName("ADAPTATION")
    ADAPTATION,

    @SerialName("OTHER")
    OTHER,
}

@Immutable
@Serializable
data class AnimeTitles(
    val primary: String = "",
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null,
    val synonyms: List<String> = emptyList(),
) {
    val displayTitle: String
        get() = english?.takeIf { it.isNotBlank() }
            ?: primary.takeIf { it.isNotBlank() }
            ?: romaji?.takeIf { it.isNotBlank() }
            ?: native.orEmpty()
}

@Immutable
@Serializable
data class AiringCountdown(
    val episode: Int,
    val airingAtUnix: Long,
    val timeUntilAiringSeconds: Long,
)

@Immutable
@Serializable
data class AnimeCard(
    val id: String,
    val ids: CanonicalIds = CanonicalIds(primary = id),
    val title: String,
    val titles: AnimeTitles = AnimeTitles(primary = title),
    val poster: String? = null,
    val banner: String? = null,
    val logoUrl: String? = null,
    val accentColor: String? = null,
    val synopsis: String? = null,
    val format: AnimeFormat = AnimeFormat.UNKNOWN,
    val status: AnimeStatus = AnimeStatus.UNKNOWN,
    val season: AnimeSeason? = null,
    val year: Int? = null,
    val episodeCount: Int? = null,
    val durationMinutes: Int? = null,
    val score: Double? = null,
    val popularity: Int? = null,
    val genres: List<String> = emptyList(),
    val isAdult: Boolean = false,
    val nextAiring: AiringCountdown? = null,
    val matchScore: Double? = null,
    val hasDub: Boolean = false,
    val sourceAddon: String? = null,
) {
    val displayTitle: String
        get() = titles.displayTitle.ifBlank { title }
}

@Immutable
@Serializable
data class AnimeRelation(
    val id: String,
    val ids: CanonicalIds = CanonicalIds(primary = id),
    val relationType: RelationType = RelationType.OTHER,
    val title: String,
    val format: AnimeFormat = AnimeFormat.UNKNOWN,
    val status: AnimeStatus = AnimeStatus.UNKNOWN,
    val year: Int? = null,
    val episodeCount: Int? = null,
    val poster: String? = null,
)

@Immutable
@Serializable
data class AnimeStudio(
    @Serializable(with = FlexibleStringSerializer::class)
    val id: String? = null,
    val name: String,
    val isAnimationStudio: Boolean = false,
    val isMain: Boolean? = null,
)

@Serializable
enum class CharacterRole {
    @SerialName("MAIN")
    MAIN,

    @SerialName("SUPPORTING")
    SUPPORTING,

    @SerialName("BACKGROUND")
    BACKGROUND,
}

@Immutable
@Serializable
data class VoiceActor(
    val name: String,
    val language: String,
    val image: String? = null,
)

@Immutable
@Serializable
data class AnimeCharacter(
    @Serializable(with = FlexibleStringSerializer::class)
    val id: String? = null,
    val name: String,
    val nativeName: String? = null,
    val role: CharacterRole = CharacterRole.SUPPORTING,
    val image: String? = null,
    val voiceActor: VoiceActor? = null,
)

@Immutable
@Serializable
data class AnimeTag(
    val name: String,
    val rank: Int? = null,
    val isSpoiler: Boolean = false,
)

@Immutable
@Serializable
data class AnimeTrailer(
    val id: String,
    val site: String,
    val url: String,
    val thumbnail: String? = null,
)

@Immutable
@Serializable
data class AnimeMeta(
    val id: String,
    val ids: CanonicalIds = CanonicalIds(primary = id),
    val title: String,
    val titles: AnimeTitles = AnimeTitles(primary = title),
    val poster: String? = null,
    val banner: String? = null,
    val logoUrl: String? = null,
    val accentColor: String? = null,
    val synopsis: String? = null,
    val format: AnimeFormat = AnimeFormat.UNKNOWN,
    val status: AnimeStatus = AnimeStatus.UNKNOWN,
    val season: AnimeSeason? = null,
    val year: Int? = null,
    val episodeCount: Int? = null,
    val durationMinutes: Int? = null,
    val score: Double? = null,
    val popularity: Int? = null,
    val genres: List<String> = emptyList(),
    val isAdult: Boolean = false,
    val nextAiring: AiringCountdown? = null,
    val matchScore: Double? = null,
    val hasDub: Boolean = false,
    val sourceAddon: String? = null,
    val descriptionHtml: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val countryOfOrigin: String? = null,
    val sourceMaterial: String? = null,
    val seasonNumber: Int? = null,
    val courNumber: Int? = null,
    val tags: List<AnimeTag> = emptyList(),
    val studios: List<AnimeStudio> = emptyList(),
    val characters: List<AnimeCharacter> = emptyList(),
    val relations: List<AnimeRelation> = emptyList(),
    val recommendations: List<AnimeCard> = emptyList(),
    val trailer: AnimeTrailer? = null,
    val siteUrl: String? = null,
) {
    val displayTitle: String
        get() = titles.displayTitle.ifBlank { title }

    fun toCard(): AnimeCard = AnimeCard(
        id = id,
        ids = ids,
        title = title,
        titles = titles,
        poster = poster,
        banner = banner,
        logoUrl = logoUrl,
        accentColor = accentColor,
        synopsis = synopsis,
        format = format,
        status = status,
        season = season,
        year = year,
        episodeCount = episodeCount,
        durationMinutes = durationMinutes,
        score = score,
        popularity = popularity,
        genres = genres,
        isAdult = isAdult,
        nextAiring = nextAiring,
        matchScore = matchScore,
        hasDub = hasDub,
        sourceAddon = sourceAddon,
    )

    fun toIdentity(): AnimeIdentity = AnimeIdentity(
        id = id,
        ids = ids,
        title = title,
        titles = titles,
        format = format,
        year = year,
        season = season,
        episodeCount = episodeCount,
        seasonNumber = seasonNumber,
        courNumber = courNumber,
    )
}

@Immutable
@Serializable
data class AnimeIdentity(
    val id: String,
    val ids: CanonicalIds? = null,
    val title: String,
    val titles: AnimeTitles? = null,
    val format: AnimeFormat? = null,
    val year: Int? = null,
    val season: AnimeSeason? = null,
    val episodeCount: Int? = null,
    val seasonNumber: Int? = null,
    val courNumber: Int? = null,
)
