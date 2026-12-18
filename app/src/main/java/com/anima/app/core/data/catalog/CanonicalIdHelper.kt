package com.anima.app.core.data

import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import java.util.Locale

object CanonicalIdHelper {
    private val IMDB_REGEX = Regex("^tt\\d+$", RegexOption.IGNORE_CASE)

    fun canonicalize(id: String, ids: CanonicalIds? = null): CanonicalIds {
        val trimmed = id.trim()
        val parsedAnilist = parsePrefixedInt(trimmed, "anilist:")
        val parsedMal = parsePrefixedInt(trimmed, "mal:")
        val parsedKitsu = parsePrefixedInt(trimmed, "kitsu:")
        val parsedImdb = if (trimmed.lowercase(Locale.ROOT).startsWith("imdb:")) {
            trimmed.substringAfter(":").takeIf { IMDB_REGEX.matches(it) }
        } else if (IMDB_REGEX.matches(trimmed)) {
            trimmed
        } else {
            null
        }
        val parsedAnimePlanet = if (trimmed.lowercase(Locale.ROOT).startsWith("animeplanet:")) {
            trimmed.substringAfter(":").trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val resolvedAnilist = ids?.anilist ?: parsedAnilist ?: trimmed.toIntOrNull()
        val resolvedMal = ids?.mal ?: parsedMal
        val resolvedKitsu = ids?.kitsu ?: parsedKitsu
        val resolvedImdb = ids?.imdb?.takeIf { IMDB_REGEX.matches(it) } ?: parsedImdb
        val resolvedAnimePlanet = ids?.animeplanet?.takeIf { it.isNotBlank() } ?: parsedAnimePlanet
        val resolvedPrimary = when {
            ids?.primary?.isNotBlank() == true -> ids.primary
            trimmed.contains(":") -> trimmed
            resolvedAnilist != null -> "anilist:$resolvedAnilist"
            resolvedMal != null -> "mal:$resolvedMal"
            resolvedKitsu != null -> "kitsu:$resolvedKitsu"
            resolvedImdb != null -> "imdb:$resolvedImdb"
            else -> trimmed
        }
        return CanonicalIds(
            primary = resolvedPrimary,
            anilist = resolvedAnilist,
            mal = resolvedMal,
            kitsu = resolvedKitsu,
            tmdb = ids?.tmdb,
            tvdb = ids?.tvdb,
            imdb = resolvedImdb,
            anidb = ids?.anidb,
            livechart = ids?.livechart,
            animeplanet = resolvedAnimePlanet,
            custom = ids?.custom ?: emptyMap(),
        )
    }

    fun merge(base: CanonicalIds?, overlay: CanonicalIds?): CanonicalIds {
        if (base == null && overlay == null) return CanonicalIds(primary = "")
        if (base == null) return overlay?.let { canonicalize(it.primary, it) } ?: CanonicalIds(primary = "")
        if (overlay == null) return canonicalize(base.primary, base)

        val mergedPrimary = when {
            base.primary.startsWith("anilist:", ignoreCase = true) -> base.primary
            overlay.primary.startsWith("anilist:", ignoreCase = true) -> overlay.primary
            base.anilist != null -> "anilist:${base.anilist}"
            overlay.anilist != null -> "anilist:${overlay.anilist}"
            base.primary.isNotBlank() -> base.primary
            else -> overlay.primary
        }
        val merged = CanonicalIds(
            primary = mergedPrimary,
            anilist = base.anilist ?: overlay.anilist,
            mal = base.mal ?: overlay.mal,
            kitsu = base.kitsu ?: overlay.kitsu,
            tmdb = overlay.tmdb ?: base.tmdb,
            tvdb = overlay.tvdb ?: base.tvdb,
            imdb = overlay.imdb?.takeIf { IMDB_REGEX.matches(it) }
                ?: base.imdb?.takeIf { IMDB_REGEX.matches(it) },
            anidb = overlay.anidb ?: base.anidb,
            livechart = overlay.livechart ?: base.livechart,
            animeplanet = overlay.animeplanet?.takeIf { it.isNotBlank() } ?: base.animeplanet,
            custom = base.custom + overlay.custom,
        )
        return canonicalize(mergedPrimary, merged)
    }

    /**
     * Resolves a transparent Metahub title logo URL from [ids.imdb] when [existingLogoUrl] is absent.
     */
    fun resolveMetahubLogoUrl(
        existingLogoUrl: String?,
        ids: CanonicalIds,
    ): String? {
        val existingLogo = existingLogoUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (existingLogo != null) return existingLogo
        val imdbId = ids.imdb?.trim()?.takeIf { IMDB_REGEX.matches(it) } ?: return null
        return "https://images.metahub.space/logo/medium/$imdbId/img"
    }

    /**
     * Hydrates a transparent Metahub title logo from reconciled IMDB ID when [meta.logoUrl]
     * is missing or blank.
     */
    fun enrichWithMetahubLogo(
        meta: AnimeMeta,
        reconciledIds: CanonicalIds = meta.ids,
    ): AnimeMeta {
        val mergedIds = merge(meta.ids, reconciledIds)
        val resolvedLogo = resolveMetahubLogoUrl(meta.logoUrl, mergedIds)
        return if (resolvedLogo == meta.logoUrl && mergedIds == meta.ids) {
            meta
        } else {
            meta.copy(ids = mergedIds, logoUrl = resolvedLogo)
        }
    }

    fun fromCard(card: AnimeCard): CanonicalIds =
        merge(canonicalize(card.id, card.ids), card.ids)

    fun AnimeCard.toSeedMeta(): AnimeMeta = AnimeMeta(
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
        sourceAddon = sourceAddon,
    )

    private fun parsePrefixedInt(raw: String, prefix: String): Int? =
        if (raw.startsWith(prefix, ignoreCase = true)) {
            raw.substring(prefix.length).trim().toIntOrNull()
        } else {
            null
        }
}
