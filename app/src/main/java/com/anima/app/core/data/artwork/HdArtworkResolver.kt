package com.anima.app.core.data

import co.touchlab.kermit.Logger
import com.anima.app.BuildConfig
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.network.AnimaHttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Multi-source HD Artwork & ID-Bridge pipeline with 7-day Room SWR cache,
 * in-flight deduplication, bounded concurrency, and silent zero-key fallback.
 */
class HdArtworkResolver internal constructor(
    private val artworkCacheDao: ArtworkCacheDao,
    baseOkHttpClient: OkHttpClient,
    private val addonMappingLookup: suspend (String, CanonicalIds) -> CanonicalIds? = { _, _ -> null },
    private val userTmdbKeyProvider: suspend () -> String = { "" },
    private val json: Json = UserPreferencesStore.DefaultJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val builtInTmdbKey: String = BuildConfig.TMDB_API_KEY,
    private val aniZipBaseUrl: String = "https://api.ani.zip",
    private val tmdbBaseUrl: String = "https://api.themoviedb.org/3",
    private val metahubBaseUrl: String = "https://images.metahub.space",
) {
    constructor(
        addonRepository: AddonRepository,
        artworkCacheDao: ArtworkCacheDao,
        httpClient: AnimaHttpClient,
        preferencesStore: UserPreferencesStore,
        json: Json = UserPreferencesStore.DefaultJson,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        clockMs: () -> Long = System::currentTimeMillis,
        builtInTmdbKey: String = BuildConfig.TMDB_API_KEY,
        aniZipBaseUrl: String = "https://api.ani.zip",
        tmdbBaseUrl: String = "https://api.themoviedb.org/3",
        metahubBaseUrl: String = "https://images.metahub.space",
    ) : this(
        artworkCacheDao = artworkCacheDao,
        baseOkHttpClient = httpClient.okHttpClient,
        addonMappingLookup = { primary, ids ->
            suspendRunCatching { addonRepository.resolveMappings(id = primary, ids = ids).data }.getOrNull()
        },
        userTmdbKeyProvider = {
            suspendRunCatching { preferencesStore.current().tmdbApiKey }.getOrDefault("")
        },
        json = json,
        ioDispatcher = ioDispatcher,
        clockMs = clockMs,
        builtInTmdbKey = builtInTmdbKey,
        aniZipBaseUrl = aniZipBaseUrl,
        tmdbBaseUrl = tmdbBaseUrl,
        metahubBaseUrl = metahubBaseUrl,
    )

    private val log = Logger.withTag("HdArtworkResolver")
    private val semaphore = Semaphore(MAX_CONCURRENT_LOOKUPS)
    private val inFlight = ConcurrentHashMap<String, Deferred<ResolvedArtwork?>>()

    private val shortTimeoutClient by lazy {
        baseOkHttpClient.newBuilder()
            .callTimeout(3_500L, TimeUnit.MILLISECONDS)
            .build()
    }

    suspend fun getCachedOnly(ids: CanonicalIds): ResolvedArtwork? = withContext(ioDispatcher) {
        val canonical = CanonicalIdHelper.canonicalize(ids.primary, ids)
        val cacheKey = canonical.primary
        if (cacheKey.isBlank()) return@withContext null
        val cached = suspendRunCatching { artworkCacheDao.getByPrimaryId(cacheKey) }.getOrNull()
            ?: return@withContext null
        ResolvedArtwork(
            ids = CanonicalIdHelper.merge(
                canonical,
                CanonicalIds(
                    primary = cacheKey,
                    anilist = cached.anilistId,
                    mal = cached.malId,
                    kitsu = cached.kitsuId,
                    tmdb = cached.tmdbId,
                    tvdb = cached.tvdbId,
                    imdb = cached.imdbId,
                ),
            ),
            posterUrl = cached.posterUrl,
            backdropUrl = cached.backdropUrl,
            logoUrl = cached.logoUrl,
            fromCache = true,
        )
    }

    suspend fun resolve(
        ids: CanonicalIds,
        format: AnimeFormat = AnimeFormat.TV,
        existingPoster: String? = null,
        existingBanner: String? = null,
        existingLogo: String? = null,
        forceRefresh: Boolean = false,
    ): ResolvedArtwork? = withContext(ioDispatcher) {
        val canonical = CanonicalIdHelper.canonicalize(ids.primary, ids)
        val cacheKey = canonical.primary
        if (cacheKey.isBlank()) return@withContext null

        val cached = suspendRunCatching { artworkCacheDao.getByPrimaryId(cacheKey) }.getOrNull()
        val now = clockMs()
        val ageMs = if (cached != null) now - cached.fetchedAtEpochMs else Long.MAX_VALUE
        val cacheValid = !forceRefresh && cached != null && (
            (!cached.logoUrl.isNullOrBlank() && ageMs < ARTWORK_TTL_MS) ||
                (cached.logoUrl.isNullOrBlank() && ageMs < MISSING_ARTWORK_RETRY_MS)
            )
        if (cached != null && cacheValid) {
            val cachedIds = CanonicalIdHelper.merge(
                canonical,
                CanonicalIds(
                    primary = cacheKey,
                    anilist = cached.anilistId,
                    mal = cached.malId,
                    kitsu = cached.kitsuId,
                    tmdb = cached.tmdbId,
                    tvdb = cached.tvdbId,
                    imdb = cached.imdbId,
                ),
            )
            return@withContext ResolvedArtwork(
                ids = cachedIds,
                posterUrl = cached.posterUrl ?: existingPoster,
                backdropUrl = cached.backdropUrl ?: existingBanner,
                logoUrl = cached.logoUrl ?: existingLogo,
                fromCache = true,
            )
        }

        val existingDeferred = inFlight[cacheKey]
        if (existingDeferred != null && existingDeferred.isActive) {
            return@withContext existingDeferred.await()
        }

        coroutineScope {
            val created = async {
                try {
                    semaphore.withPermit {
                        fetchAndPersist(
                            canonical = canonical,
                            format = format,
                            existingPoster = existingPoster,
                            existingBanner = existingBanner,
                            existingLogo = existingLogo,
                        )
                    }
                } finally {
                    inFlight.remove(cacheKey)
                }
            }
            val prev = inFlight.putIfAbsent(cacheKey, created)
            if (prev != null && prev.isActive) {
                created.cancel()
                prev.await()
            } else {
                created.await()
            }
        }
    }

    suspend fun enrichMeta(meta: AnimeMeta, forceRefresh: Boolean = false): AnimeMeta {
        val resolved = resolve(
            ids = meta.ids,
            format = meta.format,
            existingPoster = meta.poster,
            existingBanner = meta.banner,
            existingLogo = meta.logoUrl,
            forceRefresh = forceRefresh,
        ) ?: return CanonicalIdHelper.enrichWithMetahubLogo(meta, meta.ids)

        val mergedIds = CanonicalIdHelper.merge(meta.ids, resolved.ids)
        return meta.copy(
            ids = mergedIds,
            poster = meta.poster?.takeIf { it.isNotBlank() } ?: resolved.posterUrl,
            banner = resolved.backdropUrl ?: meta.banner,
            logoUrl = resolved.logoUrl ?: CanonicalIdHelper.resolveMetahubLogoUrl(meta.logoUrl, mergedIds),
        )
    }

    suspend fun enrichCard(card: AnimeCard, forceRefresh: Boolean = false): AnimeCard {
        val resolved = resolve(
            ids = card.ids,
            format = card.format,
            existingPoster = card.poster,
            existingBanner = card.banner,
            existingLogo = card.logoUrl,
            forceRefresh = forceRefresh,
        ) ?: return card

        val mergedIds = CanonicalIdHelper.merge(card.ids, resolved.ids)
        return card.copy(
            ids = mergedIds,
            poster = card.poster?.takeIf { it.isNotBlank() } ?: resolved.posterUrl,
            banner = resolved.backdropUrl ?: card.banner,
            logoUrl = resolved.logoUrl ?: card.logoUrl,
        )
    }

    private suspend fun fetchAndPersist(
        canonical: CanonicalIds,
        format: AnimeFormat,
        existingPoster: String?,
        existingBanner: String?,
        existingLogo: String?,
    ): ResolvedArtwork {
        val bridgedIds = bridgeMissingIds(canonical)
        val tmdbKey = userTmdbKeyProvider().trim().ifBlank { builtInTmdbKey.trim() }

        val tmdbImages = if (tmdbKey.isNotBlank() && bridgedIds.tmdb != null) {
            fetchTmdbImages(tmdbId = bridgedIds.tmdb, format = format, apiKey = tmdbKey)
        } else {
            null
        }

        val imdbId = bridgedIds.imdb?.takeIf { IMDB_PATTERN.matches(it) }
        val rawMetahubBackdrop = imdbId?.let { "$metahubBaseUrl/background/medium/$it/img" }
        val rawMetahubLogo = imdbId?.let { "$metahubBaseUrl/logo/medium/$it/img" }
        val rawMetahubPoster = imdbId?.let { "$metahubBaseUrl/poster/medium/$it/img" }

        val needsMetahubBackdrop = tmdbImages?.backdrops.isNullOrEmpty() && rawMetahubBackdrop != null
        val needsMetahubLogo = tmdbImages?.logos.isNullOrEmpty() && rawMetahubLogo != null
        val needsMetahubPoster = tmdbImages?.posters.isNullOrEmpty() && rawMetahubPoster != null

        val (verifiedMetahubBackdrop, verifiedMetahubLogo, verifiedMetahubPoster) = coroutineScope {
            val bgDeferred = async {
                rawMetahubBackdrop?.takeIf { needsMetahubBackdrop }?.takeIf { probeImageReachable(it) }
            }
            val logoDeferred = async {
                rawMetahubLogo?.takeIf { needsMetahubLogo }?.takeIf { probeImageReachable(it) }
            }
            val posterDeferred = async {
                rawMetahubPoster?.takeIf { needsMetahubPoster }?.takeIf { probeImageReachable(it) }
            }
            Triple(bgDeferred.await(), logoDeferred.await(), posterDeferred.await())
        }

        val resolvedBackdrop = ArtworkScoring.selectBestBackdrop(
            tmdbBackdrops = tmdbImages?.backdrops.orEmpty(),
            metahubBackdropUrl = verifiedMetahubBackdrop,
            anilistBanner = existingBanner,
        )
        val resolvedLogo = ArtworkScoring.selectBestLogo(
            tmdbLogos = tmdbImages?.logos.orEmpty(),
            metahubLogoUrl = verifiedMetahubLogo,
            existingLogoUrl = existingLogo,
        )
        val resolvedPoster = ArtworkScoring.selectBestPoster(
            tmdbPosters = tmdbImages?.posters.orEmpty(),
            metahubPosterUrl = verifiedMetahubPoster,
            anilistPoster = existingPoster,
        )

        suspendRunCatching {
            artworkCacheDao.upsert(
                ArtworkCacheEntity(
                    primaryId = bridgedIds.primary,
                    anilistId = bridgedIds.anilist,
                    malId = bridgedIds.mal,
                    kitsuId = bridgedIds.kitsu,
                    tmdbId = bridgedIds.tmdb,
                    tvdbId = bridgedIds.tvdb,
                    imdbId = bridgedIds.imdb,
                    posterUrl = resolvedPoster,
                    backdropUrl = resolvedBackdrop,
                    logoUrl = resolvedLogo,
                    metahubChecked = needsMetahubBackdrop || needsMetahubLogo || needsMetahubPoster,
                    fetchedAtEpochMs = clockMs(),
                ),
            )
        }

        return ResolvedArtwork(
            ids = bridgedIds,
            posterUrl = resolvedPoster,
            backdropUrl = resolvedBackdrop,
            logoUrl = resolvedLogo,
            fromCache = false,
        )
    }

    private suspend fun bridgeMissingIds(ids: CanonicalIds): CanonicalIds {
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

    private suspend fun fetchTmdbImages(
        tmdbId: Int,
        format: AnimeFormat,
        apiKey: String,
    ): TmdbImagesResponse? {
        val primaryType = if (format == AnimeFormat.MOVIE) "movie" else "tv"
        val fallbackType = if (primaryType == "movie") "tv" else "movie"
        return fetchTmdbImagesForType(tmdbId, primaryType, apiKey)
            ?: fetchTmdbImagesForType(tmdbId, fallbackType, apiKey)
    }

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

    private suspend fun probeImageReachable(url: String): Boolean = suspendRunCatching {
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

    companion object {
        const val ARTWORK_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val MISSING_ARTWORK_RETRY_MS = 2L * 60L * 60L * 1000L
        private const val MAX_CONCURRENT_LOOKUPS = 6
        private val IMDB_PATTERN = Regex("^tt\\d+$", RegexOption.IGNORE_CASE)
    }
}
