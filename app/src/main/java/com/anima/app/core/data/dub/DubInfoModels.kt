package com.anima.app.core.data

import kotlinx.serialization.Serializable

@Serializable
internal data class MalDubsCachedPayload(
    val dubbedIds: List<Int> = emptyList(),
)

@Serializable
internal data class AniScheduleCachedPayload(
    val anilistLatest: Map<Int, Int> = emptyMap(),
    val malLatest: Map<Int, Int> = emptyMap(),
)

data class AniScheduleParsedIndex(
    val latestByAnilistId: Map<Int, Int> = emptyMap(),
    val latestByMalId: Map<Int, Int> = emptyMap(),
)

data class DubCatalogSnapshot(
    val enabled: Boolean = true,
    val dubbedMalIds: Set<Int> = emptySet(),
    val scheduleLatestDubByAnilistId: Map<Int, Int> = emptyMap(),
    val scheduleLatestDubByMalId: Map<Int, Int> = emptyMap(),
    val malDubsUpdatedAtMs: Long = 0L,
    val scheduleUpdatedAtMs: Long = 0L,
)
