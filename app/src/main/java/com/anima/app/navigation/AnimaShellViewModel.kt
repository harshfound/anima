package com.anima.app.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.CatalogSort
import com.anima.app.core.network.CfChallengePrompt
import com.anima.app.core.network.CfChallengeSolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar

data class ExploreRailPreset(
    val sort: CatalogSort = CatalogSort.POPULARITY,
    val format: AnimeFormat? = null,
    val season: AnimeSeason? = null,
    val year: Int? = null,
)

/**
 * Navigation shell ViewModel isolating navigation chrome preferences and CF prompts
 * from direct service injection inside Composables.
 */
class AnimaShellViewModel(
    preferencesStore: UserPreferencesStore,
    cfChallengeSolver: CfChallengeSolver,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesStore.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences(),
        )

    val activeCfPrompt: StateFlow<CfChallengePrompt?> = cfChallengeSolver.activePrompt

    private val _pendingExplorePreset = MutableStateFlow<ExploreRailPreset?>(null)
    val pendingExplorePreset: StateFlow<ExploreRailPreset?> = _pendingExplorePreset.asStateFlow()

    fun setExplorePresetForRail(railKey: String) {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val currentSeason = when (month) {
            in 1..3 -> AnimeSeason.WINTER
            in 4..6 -> AnimeSeason.SPRING
            in 7..9 -> AnimeSeason.SUMMER
            else -> AnimeSeason.FALL
        }
        val (nextSeason, nextYear) = when (currentSeason) {
            AnimeSeason.WINTER -> AnimeSeason.SPRING to year
            AnimeSeason.SPRING -> AnimeSeason.SUMMER to year
            AnimeSeason.SUMMER -> AnimeSeason.FALL to year
            AnimeSeason.FALL -> AnimeSeason.WINTER to (year + 1)
        }
        _pendingExplorePreset.value = when (railKey) {
            "trending" -> ExploreRailPreset(sort = CatalogSort.TRENDING)
            "season" -> ExploreRailPreset(sort = CatalogSort.POPULARITY, season = currentSeason, year = year)
            "top_rated" -> ExploreRailPreset(sort = CatalogSort.SCORE)
            "movies" -> ExploreRailPreset(sort = CatalogSort.SCORE, format = AnimeFormat.MOVIE)
            "upcoming" -> ExploreRailPreset(sort = CatalogSort.POPULARITY, season = nextSeason, year = nextYear)
            else -> ExploreRailPreset(sort = CatalogSort.POPULARITY)
        }
    }

    fun consumeExplorePreset(): ExploreRailPreset? {
        val current = _pendingExplorePreset.value
        if (current != null) _pendingExplorePreset.value = null
        return current
    }
}
