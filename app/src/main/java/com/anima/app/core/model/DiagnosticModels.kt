package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CacheStatus {
    @SerialName("miss")
    MISS,

    @SerialName("hit")
    HIT,

    @SerialName("stale")
    STALE,

    @SerialName("bypass")
    BYPASS,
}

@Immutable
@Serializable
data class CacheHint(
    val key: String,
    val ttlMs: Long,
    val staleWhileRevalidateMs: Long? = null,
    val status: CacheStatus,
    val ageMs: Long? = null,
)

@Serializable
enum class DiagnosticCode {
    @SerialName("OK")
    OK,

    @SerialName("CACHE_HIT")
    CACHE_HIT,

    @SerialName("CACHE_STALE")
    CACHE_STALE,

    @SerialName("PARTIAL")
    PARTIAL,

    @SerialName("ID_UNMAPPED")
    ID_UNMAPPED,

    @SerialName("NOT_FOUND")
    NOT_FOUND,

    @SerialName("CLOUDFLARE_CHALLENGE")
    CLOUDFLARE_CHALLENGE,

    @SerialName("ANTI_BOT_REQUIRED")
    ANTI_BOT_REQUIRED,

    @SerialName("GEO_BLOCKED")
    GEO_BLOCKED,

    @SerialName("RATE_LIMITED")
    RATE_LIMITED,

    @SerialName("UPSTREAM_DOWN")
    UPSTREAM_DOWN,

    @SerialName("SEGMENT_BLOCKED")
    SEGMENT_BLOCKED,

    @SerialName("KEY_EXPIRED")
    KEY_EXPIRED,

    @SerialName("NO_MATCH")
    NO_MATCH,

    @SerialName("NO_EPISODES")
    NO_EPISODES,

    @SerialName("NO_SERVERS")
    NO_SERVERS,

    @SerialName("EXTRACTOR_BROKEN")
    EXTRACTOR_BROKEN,

    @SerialName("TIMEOUT")
    TIMEOUT,

    @SerialName("BUDGET_EXCEEDED")
    BUDGET_EXCEEDED,

    @SerialName("CIRCUIT_OPEN")
    CIRCUIT_OPEN,

    @SerialName("FORBIDDEN_HEADERS")
    FORBIDDEN_HEADERS,

    @SerialName("MALFORMED_RESPONSE")
    MALFORMED_RESPONSE,

    @SerialName("MALFORMED_PLAYLIST")
    MALFORMED_PLAYLIST,

    @SerialName("CANCELLED")
    CANCELLED,

    @SerialName("INTERNAL_ERROR")
    INTERNAL_ERROR,
    ;

    val isChallengeOrAntiBot: Boolean
        get() = this == CLOUDFLARE_CHALLENGE || this == ANTI_BOT_REQUIRED
}

@Serializable
enum class DiagnosticSeverity {
    @SerialName("info")
    INFO,

    @SerialName("warn")
    WARN,

    @SerialName("error")
    ERROR,
}

@Serializable
enum class DiagnosticStage {
    @SerialName("cache")
    CACHE,

    @SerialName("catalog")
    CATALOG,

    @SerialName("schedule")
    SCHEDULE,

    @SerialName("meta")
    META,

    @SerialName("mappings")
    MAPPINGS,

    @SerialName("episodes")
    EPISODES,

    @SerialName("skip")
    SKIP,

    @SerialName("search")
    SEARCH,

    @SerialName("resolve")
    RESOLVE,

    @SerialName("servers")
    SERVERS,

    @SerialName("extract")
    EXTRACT,

    @SerialName("playlist")
    PLAYLIST,

    @SerialName("subtitles")
    SUBTITLES,

    @SerialName("webview")
    WEBVIEW,

    @SerialName("compose")
    COMPOSE,
}

@Immutable
@Serializable
data class DiagnosticEvent(
    val code: DiagnosticCode,
    val severity: DiagnosticSeverity = DiagnosticSeverity.INFO,
    val stage: DiagnosticStage = DiagnosticStage.COMPOSE,
    val message: String = "",
    val addonId: String? = null,
    val resource: String? = null,
    val server: String? = null,
    val extractor: String? = null,
    val url: String? = null,
    val httpStatus: Int? = null,
    val elapsedMs: Long? = null,
    val retryable: Boolean = false,
    val hint: String? = null,
)

@Immutable
@Serializable
data class ResourceEnvelope<T>(
    val data: T,
    val cache: CacheHint? = null,
    val diagnostics: List<DiagnosticEvent> = emptyList(),
    val partial: Boolean = false,
    val elapsedMs: Long = 0L,
)
