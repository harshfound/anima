package com.anima.app.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.rememberNavBackStack
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.components.CfChallengeBottomSheet
import com.anima.app.core.designsystem.components.SkeletonAnimationProvider
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.navigation.bar.AnimaBottomBar
import com.anima.app.navigation.bar.rememberAnimaNavBarScrollState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.koin.androidx.compose.koinViewModel

private val topLevelRoutes: Set<AnimaRoute> = setOf(
    AnimaRoute.Home,
    AnimaRoute.Schedule,
    AnimaRoute.Search,
    AnimaRoute.Library,
    AnimaRoute.Settings,
)

@Composable
fun AnimaNavHost(
    pendingRepoUrl: String? = null,
    deepLinkError: String? = null,
    onConsumePendingRepoUrl: () -> Unit = {},
    onConsumeDeepLinkError: () -> Unit = {},
    onPlayerRouteChanged: (Boolean) -> Unit,
    shellViewModel: AnimaShellViewModel = koinViewModel(),
) {
    val backStack = rememberNavBackStack(AnimaRoute.Home)
    val currentKey = backStack.lastOrNull() as? AnimaRoute ?: AnimaRoute.Home
    val isTopLevel = currentKey in topLevelRoutes
    val hazeState = rememberHazeState()
    val navBarScrollState = rememberAnimaNavBarScrollState()
    val activeCfPrompt by shellViewModel.activeCfPrompt.collectAsStateWithLifecycle()
    val preferences by shellViewModel.preferences.collectAsStateWithLifecycle()
    val pendingExplorePreset by shellViewModel.pendingExplorePreset.collectAsStateWithLifecycle()
    val scrollToTopTicks = remember { mutableStateMapOf<AnimaRoute, Int>() }

    SideEffect {
        onPlayerRouteChanged(currentKey is AnimaRoute.Player)
    }

    SkeletonAnimationProvider {
        Scaffold(
            containerColor = AnimaColors.Background,
            contentColor = AnimaColors.TextPrimary,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { innerPadding ->
            val bottomPadding = if (isTopLevel) {
                PaddingValues(bottom = if (preferences.navBarStyle != NavBarStyle.DOCKED) 104.dp else 80.dp)
            } else {
                PaddingValues(0.dp)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(
                        if (isTopLevel && preferences.navBarStyle == NavBarStyle.ADAPTIVE) {
                            Modifier.nestedScroll(navBarScrollState.nestedScrollConnection)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // Haze source applies ONLY on top-level tabs where the bottom bar is visible.
                val contentModifier = if (isTopLevel && currentKey !is AnimaRoute.Player) {
                    Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState)
                } else {
                    Modifier.fillMaxSize()
                }

                Box(modifier = contentModifier) {
                    AnimaNavDisplay(
                        backStack = backStack,
                        topLevelRoutes = topLevelRoutes,
                        bottomPadding = bottomPadding,
                        scrollToTopTicks = scrollToTopTicks,
                        pendingExplorePreset = pendingExplorePreset,
                        onConsumeExplorePreset = shellViewModel::consumeExplorePreset,
                        onExploreRailClick = { railKey ->
                            shellViewModel.setExplorePresetForRail(railKey)
                            navBarScrollState.expand()
                            switchTopLevelTab(backStack, AnimaRoute.Search)
                        },
                    )
                }

                AnimatedVisibility(
                    visible = isTopLevel,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(130)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    AnimaBottomBar(
                        currentRoute = currentKey,
                        navBarStyle = preferences.navBarStyle,
                        hazeState = hazeState,
                        scrollState = navBarScrollState,
                        glowEnabled = preferences.navBarGlowEnabled,
                        onSelectRoute = { target ->
                            navBarScrollState.expand()
                            if (currentKey == target) {
                                scrollToTopTicks[target] = (scrollToTopTicks[target] ?: 0) + 1
                            } else {
                                switchTopLevelTab(backStack, target)
                            }
                        },
                    )
                }
            }
        }
    }

    activeCfPrompt?.let { prompt ->
        CfChallengeBottomSheet(prompt = prompt)
    }

    pendingRepoUrl?.let { repoUrl ->
        AddRepoConfirmDialog(
            repoUrl = repoUrl,
            onDismiss = onConsumePendingRepoUrl,
            onConfirm = {
                onConsumePendingRepoUrl()
                while (backStack.lastOrNull() is AnimaRoute.Extensions) {
                    backStack.removeAt(backStack.lastIndex)
                }
                backStack.add(AnimaRoute.Extensions(pendingRepoUrl = repoUrl))
            },
        )
    }

    deepLinkError?.let { errorMsg ->
        InvalidRepoLinkDialog(
            errorMessage = errorMsg,
            onDismiss = onConsumeDeepLinkError,
        )
    }
}
