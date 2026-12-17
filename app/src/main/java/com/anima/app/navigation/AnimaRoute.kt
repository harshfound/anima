package com.anima.app.navigation

import androidx.navigation3.runtime.NavKey
import com.anima.app.core.model.AudioCategory
import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation 3 keys for all Anima destinations.
 */
@Serializable
sealed interface AnimaRoute : NavKey {
    @Serializable
    data object Home : AnimaRoute

    @Serializable
    data object Schedule : AnimaRoute

    @Serializable
    data object Search : AnimaRoute

    @Serializable
    data object Library : AnimaRoute

    @Serializable
    data object Settings : AnimaRoute

    @Serializable
    data class Extensions(
        val pendingRepoUrl: String? = null,
    ) : AnimaRoute

    @Serializable
    data class Details(
        val animeId: String,
        val sharedKeyPrefix: String? = null,
    ) : AnimaRoute

    @Serializable
    data class Player(
        val animeId: String,
        val episodeNumber: Int,
        val episodeId: String? = null,
        val category: AudioCategory = AudioCategory.SUB,
        val resumePositionMs: Long? = null,
        val forceOnline: Boolean = false,
        val openServersSheet: Boolean = false,
    ) : AnimaRoute
}
