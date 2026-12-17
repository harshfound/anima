package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EpisodeKind {
    @SerialName("regular")
    REGULAR,

    @SerialName("special")
    SPECIAL,

    @SerialName("ova")
    OVA,

    @SerialName("movie")
    MOVIE,

    @SerialName("recap")
    RECAP,
}

@Serializable
enum class FillerStatus {
    @SerialName("canon")
    CANON,

    @SerialName("mixed")
    MIXED,

    @SerialName("filler")
    FILLER,

    @SerialName("recap")
    RECAP,

    @SerialName("unknown")
    UNKNOWN,
}

@Serializable
enum class SkipKind {
    @SerialName("intro")
    INTRO,

    @SerialName("outro")
    OUTRO,

    @SerialName("recap")
    RECAP,

    @SerialName("mixed_intro")
    MIXED_INTRO,

    @SerialName("mixed_outro")
    MIXED_OUTRO,
}

@Immutable
@Serializable
data class SkipMarker(
    val kind: SkipKind = SkipKind.INTRO,
    val startSeconds: Double,
    val endSeconds: Double,
    val episodeLengthSeconds: Double? = null,
    val source: String? = null,
) {
    val startMs: Long
        get() = (startSeconds * 1000.0).toLong().coerceAtLeast(0L)

    val endMs: Long
        get() = (endSeconds * 1000.0).toLong().coerceAtLeast(startMs)

    val label: String
        get() = when (kind) {
            SkipKind.INTRO, SkipKind.MIXED_INTRO -> "Skip Intro"
            SkipKind.OUTRO, SkipKind.MIXED_OUTRO -> "Skip Outro"
            SkipKind.RECAP -> "Skip Recap"
        }
}

@Immutable
@Serializable
data class EpisodeRef(
    val number: Int,
    val absoluteNumber: Int? = null,
    val seasonNumber: Int? = null,
    val seasonName: String? = null,
    val seasonEpisodeNumber: Int? = null,
    val kind: EpisodeKind = EpisodeKind.REGULAR,
    val durationSeconds: Int? = null,
)

@Immutable
@Serializable
data class EpisodeExternalIds(
    val tvdb: Int? = null,
    val anidb: Int? = null,
    val kitsu: Int? = null,
)

@Immutable
@Serializable
data class EpisodeMeta(
    val id: String,
    @Serializable(with = FlexibleIntSerializer::class)
    val number: Int,
    val absoluteNumber: Int? = null,
    val seasonNumber: Int? = null,
    val seasonName: String? = null,
    val seasonEpisodeNumber: Int? = null,
    val kind: EpisodeKind = EpisodeKind.REGULAR,
    val title: String? = null,
    val localizedTitles: Map<String, String> = emptyMap(),
    val synopsis: String? = null,
    val thumbnail: String? = null,
    val airDate: String? = null,
    val airDateUtc: String? = null,
    val durationSeconds: Int? = null,
    val rating: Double? = null,
    val isFiller: Boolean = false,
    val isRecap: Boolean = false,
    val fillerStatus: FillerStatus? = null,
    val skipMarkers: List<SkipMarker> = emptyList(),
    val externalIds: EpisodeExternalIds? = null,
) {
    fun toEpisodeRef(): EpisodeRef = EpisodeRef(
        number = number,
        absoluteNumber = absoluteNumber,
        seasonNumber = seasonNumber,
        seasonEpisodeNumber = seasonEpisodeNumber,
        kind = kind,
        durationSeconds = durationSeconds,
    )
}

@Immutable
@Serializable
data class EpisodeGuide(
    val animeId: String,
    val ids: CanonicalIds = CanonicalIds(primary = animeId),
    val totalRegular: Int = 0,
    val totalSpecials: Int = 0,
    val episodes: List<EpisodeMeta> = emptyList(),
    val specials: List<EpisodeMeta> = emptyList(),
)

@Serializable
enum class DayOfWeek {
    @SerialName("SUN")
    SUN,

    @SerialName("MON")
    MON,

    @SerialName("TUE")
    TUE,

    @SerialName("WED")
    WED,

    @SerialName("THU")
    THU,

    @SerialName("FRI")
    FRI,

    @SerialName("SAT")
    SAT,
}

@Immutable
@Serializable
data class ScheduleEntry(
    val scheduleId: String,
    val airingAtUnix: Long,
    val airingAtIso: String,
    val dayOfWeek: DayOfWeek,
    val episode: Int,
    val timeUntilAiringSeconds: Long,
    val anime: AnimeCard,
)

@Immutable
@Serializable
data class SchedulePage(
    val startUnix: Long = 0L,
    val endUnix: Long = 0L,
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val entries: List<ScheduleEntry> = emptyList(),
    val byDay: Map<DayOfWeek, List<ScheduleEntry>> = emptyMap(),
)
