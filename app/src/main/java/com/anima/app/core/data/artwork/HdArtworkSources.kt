package com.anima.app.core.data

import co.touchlab.kermit.Logger
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.CanonicalIds
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Remote metadata & image reachability lookups for [HdArtworkResolver]:
 * ID bridging via AniZip/addons, TMDB image queries, and Metahub image probes.
 */
internal class HdArtworkSources(
    private val shortTimeoutClient: OkHttpClient,
    private val addonMappingLookup: suspend (String, CanonicalIds) -> CanonicalIds?,
    private val json: Json,
    private val aniZipBaseUrl: String,
    private val tmdbBaseUrl: String,
) {
    private val log = Logger.withTag("HdArtworkSources")

    suspend fun bridgeMissingIds(ids: CanonicalIds): CanonicalIds {
        if (ids.tmdb != null && ids.imdb != null && ids.kitsu != null) return ids
        val addonMapped = addonMappingLookup(ids.primary, ids)
        var merged = CanonicalIdHelper.merge(ids, addonMapped)
        val anilistId = merged.anilist
        if (anilistId != null && (merged.tmdb == null || merged.imdb == null || merged.kitsu == null)) {
            fetchDirectAniZipMappings(anilistId)?.let { direct ->
                merged = CanonicalIdHelper.merge(merged, direct)
            }
        }
        return merged
    }

    suspend fun fetchTmdbImages(
        tmdbId: Int,
        format: AnimeFormat,
        apiKey: String,
    ): TmdbImagesResponse? {
        val primaryType = if (format == AnimeFormat.MOVIE) "movie" else "tv"
        val fallbackType = if (primaryType == "movie") "tv" else "movie"
        return fetchTmdbImagesForType(tmdbId, primaryType, apiKey)
            ?: fetchTmdbImagesForType(tmdbId, fallbackType, apiKey)
    }

    suspend fun probeImageReachable(url: String): Boolean = suspendRunCatching {
        val headReq = Request.Builder().url(url).head().build()
        val headCode = shortTimeoutClient.newCall(headReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val contentType = resp.header("Content-Type")
                return@suspendRunCatching contentType == null || contentType.startsWith("image/", ignoreCase = true)
            }
            resp.code
        }
        if (headCode == 405 || headCode == 403 || headCode == 501) {
            val rangeReq = Request.Builder()
                .url(url)
                .get()
                .header("Range", "bytes=0-0")
                .build()
            shortTimeoutClient.newCall(rangeReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val contentType = resp.header("Content-Type")
                contentType == null || contentType.startsWith("image/", ignoreCase = true)
            }
        } else {
            false
        }
    }.getOrDefault(false)

    private suspend fun fetchDirectAniZipMappings(anilistId: Int): CanonicalIds? = suspendRunCatching {
        val req = Request.Builder()
            .url("$aniZipBaseUrl/mappings?anilist_id=$anilistId")
            .header("Accept", "application/json")
            .build()
        val body = shortTimeoutClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body.string()
        } ?: return@suspendRunCatching null
        val fields = json.decodeFromString<AniZipMappingsEnvelope>(body).mappings ?: return@suspendRunCatching null
        CanonicalIds(
            primary = "anilist:$anilistId",
            anilist = fields.anilistId ?: anilistId,
            mal = fields.malId,
            kitsu = fields.kitsuId,
            tmdb = fields.tmdbId,
            tvdb = fields.tvdbId,
            imdb = fields.imdbId,
        )
    }.getOrNull()

    private suspend fun fetchTmdbImagesForType(
        tmdbId: Int,
        mediaType: String,
        apiKey: String,
    ): TmdbImagesResponse? = suspendRunCatching {
        val isBearerToken = apiKey.length > 48
        val url = if (isBearerToken) {
            "$tmdbBaseUrl/$mediaType/$tmdbId/images?include_image_language=en,null,ja"
        } else {
            "$tmdbBaseUrl/$mediaType/$tmdbId/images?api_key=$apiKey&include_image_language=en,null,ja"
        }
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply { if (isBearerToken) header("Authorization", "Bearer $apiKey") }
            .build()

        val body = shortTimeoutClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                log.d { "TMDB $mediaType/$tmdbId images skipped (HTTP ${resp.code})" }
                return@use null
            }
            resp.body.string()
        } ?: return@suspendRunCatching null
        json.decodeFromString<TmdbImagesResponse>(body)
    }.getOrNull()
}
