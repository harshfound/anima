package com.anima.app.navigation

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.feature.details.DetailsRoute
import com.anima.app.feature.explore.ExploreRoute
import com.anima.app.feature.extensions.ExtensionsRoute
import com.anima.app.feature.home.HomeRoute
import com.anima.app.feature.library.LibraryRoute
import com.anima.app.feature.player.PlayerRoute
import com.anima.app.feature.schedule.ScheduleRoute
import com.anima.app.feature.settings.SettingsRoute

private val SmoothDecelEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
internal fun AnimaNavDisplay(
    backStack: NavBackStack<NavKey>,
    topLevelRoutes: Set<AnimaRoute>,
    bottomPadding: PaddingValues,
    scrollToTopTicks: Map<AnimaRoute, Int>,
    pendingExplorePreset: ExploreRailPreset?,
    onConsumeExplorePreset: () -> Unit,
    onExploreRailClick: (String) -> Unit,
) {
    val tabFadeIn = tween<Float>(durationMillis = 170, easing = SmoothDecelEasing)
    val tabFadeOut = tween<Float>(durationMillis = 120, easing = SmoothDecelEasing)
    val pushSlideSpec = tween<IntOffset>(durationMillis = 270, easing = SmoothDecelEasing)
    val pushFadeInSpec = tween<Float>(durationMillis = 210, easing = SmoothDecelEasing)
    val pushFadeOutSpec = tween<Float>(durationMillis = 170, easing = SmoothDecelEasing)
    val popSlideSpec = tween<IntOffset>(durationMillis = 240, easing = SmoothDecelEasing)
    val popFadeSpec = tween<Float>(durationMillis = 190, easing = SmoothDecelEasing)

    NavDisplay(
        backStack = backStack,
        onBack = { popBackStack(backStack) },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        transitionSpec = {
            val isTabSwitch = initialState.key in topLevelRoutes && targetState.key in topLevelRoutes
            if (isTabSwitch) {
                fadeIn(tabFadeIn) togetherWith fadeOut(tabFadeOut)
            } else {
                (slideInHorizontally(pushSlideSpec) { (it * 0.14f).toInt() } +
                    fadeIn(pushFadeInSpec)) togetherWith
                    (slideOutHorizontally(pushSlideSpec) { -(it * 0.05f).toInt() } +
                        fadeOut(pushFadeOutSpec))
            }
        },
        popTransitionSpec = {
            (slideInHorizontally(popSlideSpec) { -(it * 0.05f).toInt() } +
                fadeIn(popFadeSpec)) togetherWith
                (slideOutHorizontally(popSlideSpec) { (it * 0.16f).toInt() } +
                    fadeOut(popFadeSpec))
        },
        predictivePopTransitionSpec = { _ ->
            (slideInHorizontally(popSlideSpec) { -(it * 0.05f).toInt() } +
                fadeIn(popFadeSpec)) togetherWith
                (slideOutHorizontally(popSlideSpec) { (it * 0.16f).toInt() } +
                    fadeOut(popFadeSpec))
        },
        entryProvider = entryProvider {
            entry<AnimaRoute.Home> {
                HomeRoute(
                    bottomContentPadding = bottomPadding,
                    scrollToTopTick = scrollToTopTicks[AnimaRoute.Home] ?: 0,
                    onAnimeClick = { animeId, prefix -> backStack.add(AnimaRoute.Details(animeId, prefix)) },
                    onWatchClick = { animeId, epNum, epId, category, resumeMs ->
                        backStack.add(AnimaRoute.Player(animeId, epNum, epId, category, resumeMs))
                    },
                    onExploreRailClick = onExploreRailClick,
                )
            }
            entry<AnimaRoute.Schedule> {
                ScheduleRoute(
                    bottomContentPadding = bottomPadding,
                    scrollToTopTick = scrollToTopTicks[AnimaRoute.Schedule] ?: 0,
                    onAnimeClick = { animeId -> backStack.add(AnimaRoute.Details(animeId)) },
                )
            }
            entry<AnimaRoute.Search> {
                ExploreRoute(
                    bottomContentPadding = bottomPadding,
                    scrollToTopTick = scrollToTopTicks[AnimaRoute.Search] ?: 0,
                    pendingPreset = pendingExplorePreset,
                    onConsumePreset = onConsumeExplorePreset,
                    onAnimeClick = { animeId -> backStack.add(AnimaRoute.Details(animeId, "search")) },
                )
            }
            entry<AnimaRoute.Library> {
                LibraryRoute(
                    bottomContentPadding = bottomPadding,
                    scrollToTopTick = scrollToTopTicks[AnimaRoute.Library] ?: 0,
                    onAnimeClick = { animeId -> backStack.add(AnimaRoute.Details(animeId, "library")) },
                    onResumePlay = { animeId, epNum, epId, category, resumeMs ->
                        backStack.add(AnimaRoute.Player(animeId, epNum, epId, category, resumeMs))
                    },
                )
            }
            entry<AnimaRoute.Settings> {
                SettingsRoute(
                    bottomContentPadding = bottomPadding,
                    scrollToTopTick = scrollToTopTicks[AnimaRoute.Settings] ?: 0,
                    onNavigateToExtensions = { backStack.add(AnimaRoute.Extensions()) },
                )
            }
            entry<AnimaRoute.Extensions> { route ->
                ExtensionsRoute(
                    pendingRepoUrl = route.pendingRepoUrl,
                    onBack = { popBackStack(backStack) },
                )
            }
            entry<AnimaRoute.Details> { route ->
                DetailsRoute(
                    animeId = route.animeId,
                    sharedKeyPrefix = route.sharedKeyPrefix,
                    onBack = { popBackStack(backStack) },
                    onNavigateToDetails = { targetId ->
                        backStack.add(AnimaRoute.Details(targetId, "details_${route.animeId}"))
                    },
                    onPlayEpisode = { animeId, epNum, epId, cat, resumeMs, forceOnline, openServers ->
                        backStack.add(
                            AnimaRoute.Player(animeId, epNum, epId, cat, resumeMs, forceOnline, openServers),
                        )
                    },
                )
            }
            entry<AnimaRoute.Player> { route ->
                PlayerRoute(
                    args = PlayerLaunchArgs(
                        animeId = route.animeId,
                        episodeNumber = route.episodeNumber,
                        episodeId = route.episodeId,
                        category = route.category,
                        resumePositionMs = route.resumePositionMs,
                        forceOnline = route.forceOnline,
                        openServersSheet = route.openServersSheet,
                    ),
                    onBack = { popBackStack(backStack) },
                    onNavigateToExtensions = {
                        popBackStack(backStack)
                        backStack.add(AnimaRoute.Extensions())
                    },
                )
            }
        },
    )
}

internal fun popBackStack(backStack: NavBackStack<NavKey>) {
    if (backStack.size > 1) {
        backStack.removeAt(backStack.lastIndex)
    }
}

internal fun switchTopLevelTab(
    backStack: NavBackStack<NavKey>,
    target: AnimaRoute,
) {
    val current = backStack.lastOrNull()
    if (current == target) return
    while (backStack.size > 1) {
        backStack.removeAt(backStack.lastIndex)
    }
    if (target != AnimaRoute.Home) {
        backStack.add(target)
    }
}
