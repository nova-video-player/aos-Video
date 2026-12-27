// Copyright 2026 Nova Video Player
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
package com.archos.mediacenter.video.ui.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.archos.mediacenter.video.ui.common.LocalActiveSharedPosterKey
import com.archos.mediacenter.video.ui.common.LocalAnimatedVisibilityScope
import com.archos.mediacenter.video.ui.common.LocalSharedTransitionScope
import com.archos.mediacenter.video.ui.model.CollectionPreviewSeed
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.TvShowPreviewSeed
import com.archos.mediacenter.video.ui.model.VideoPreviewSeed
import com.archos.mediacenter.video.ui.viewmodel.NetworkRootViewModel
import com.archos.mediacenter.video.ui.tv.TvVideoIdentificationScreen
import com.archos.mediacenter.video.ui.viewmodel.VideoIdentificationViewModel
import com.archos.mediacenter.video.ui.viewmodel.SettingsViewModel

internal const val ROUTE_HOME = "home"
internal const val ROUTE_NETWORK = "network"
internal const val ROUTE_SETTINGS = "settings"
internal const val ARG_VIDEO_ID = "videoId"
internal const val ROUTE_DETAILS = "details/{$ARG_VIDEO_ID}"
internal const val ARG_SHOW_ID = "showId"
internal const val ROUTE_TVSHOW = "tvshow/{$ARG_SHOW_ID}"

internal fun identifyRoute(videoId: Long) = "identify/$videoId"
// A held OK opens the same details destination with its secondary actions exposed.
internal val LocalExtendedDetails = staticCompositionLocalOf<(Long, Boolean) -> Unit> { { _, _ -> } }
internal const val EXPAND_ACTIONS = "expand_actions"

internal fun detailsRoute(videoId: Long): String = "details/$videoId"
internal fun tvShowRoute(showId: Long): String = "tvshow/$showId"

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun NovaNavigation.NovaNavHost() {
    val navController = rememberNavController()
    // Keep the shared observer alive during transitions and while a detail route is on top.
    val homeState = homeViewModel.uiState.collectAsStateWithLifecycle()
    var activeSharedPosterKey by remember { mutableStateOf<String?>(null) }
    val openItem: (HomeVideoItem) -> Unit = { item ->
        activeSharedPosterKey = item.posterKey
        when {
            item.isCollection -> {
                pendingCollectionSeed = CollectionPreviewSeed(
                    item.id, item.title, item.subtitle, item.plot, item.posterModel, item.backdropModel
                )
                navController.navigate("collection/${item.id}")
            }
            item.isTvShow -> {
                pendingTvShowSeed = TvShowPreviewSeed(
                    showId = item.id, title = item.title, subtitle = item.subtitle,
                    plot = item.plot, posterModel = item.posterModel, backdropModel = item.backdropModel
                )
                navController.navigate(tvShowRoute(item.id))
            }
            else -> {
                pendingVideoSeed = VideoPreviewSeed(
                    videoId = item.id, title = item.title, subtitle = item.subtitle,
                    plot = item.plot, posterModel = item.posterModel, backdropModel = item.backdropModel,
                    resolutionBadge = item.resolutionBadge, technicalBadges = item.technicalBadges
                )
                navController.navigate(detailsRoute(item.id))
            }
        }
    }
    if (isTvMode) BindSearchRequests(navController)
    SharedTransitionLayout {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalExtendedDetails provides remember(navController) {
                { id: Long, show: Boolean ->
                    activeSharedPosterKey = null
                    navController.navigate(if (show) tvShowRoute(id) else detailsRoute(id))
                    navController.currentBackStackEntry?.savedStateHandle?.set(EXPAND_ACTIONS, true)
                }
            },
            LocalActiveSharedPosterKey provides activeSharedPosterKey
        ) {
            NavHost(
                navController = navController,
                startDestination = ROUTE_HOME,
                enterTransition = { fadeIn(animationSpec = tween(350)) },
                exitTransition = { fadeOut(animationSpec = tween(350)) },
                popEnterTransition = { fadeIn(animationSpec = tween(350)) },
                popExitTransition = { fadeOut(animationSpec = tween(350)) }
            ) {
                if (isTvMode) {
                    composable(ROUTE_SEARCH) { entry ->
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            TvSearchRoute(entry, viewModel(entry), homeState.value, openItem)
                        }
                    }
                    composable(ROUTE_NETWORK) { entry ->
                        TvNetworkRootRoute(viewModel<NetworkRootViewModel>(entry), navController::browse)
                    }
                    composable(ROUTE_DUPLICATES) { entry ->
                        TvDuplicatesRoute(viewModel(entry), navController)
                    }
                    composable(ROUTE_NON_SCRAPED) { entry ->
                        TvNonScrapedRoute(viewModel(entry), navController)
                    }
                    composable("identify/{$ARG_VIDEO_ID}",
                        arguments = listOf(navArgument(ARG_VIDEO_ID) { type = NavType.LongType })
                    ) { entry ->
                        val model: VideoIdentificationViewModel = viewModel(entry)
                        val state by model.state.collectAsStateWithLifecycle()
                        TvVideoIdentificationScreen(state, model::find, model::save)
                        LaunchedEffect(state.saved) {
                            if (state.saved && navController.currentBackStackEntry === entry) {
                                homeViewModel.refresh()
                                if (navController.previousBackStackEntry?.destination?.route == ROUTE_NON_SCRAPED) {
                                    // The preview opened identification directly. Replace it so Back returns to the list.
                                    val id = requireNotNull(entry.arguments).getLong(ARG_VIDEO_ID)
                                    navController.navigate(detailsRoute(id)) {
                                        popUpTo(entry.destination.id) { inclusive = true }
                                    }
                                } else {
                                    navController.popBackStack()
                                }
                            }
                        }
                    }
                    composable(ROUTE_FILES) { entry ->
                        TvFileBrowserRoute(entry, navController, openItem)
                    }
                    composable(ROUTE_SETTINGS) { entry ->
                        val model: SettingsViewModel = viewModel(entry)
                        TvSettingsRoute(model)
                    }
                }
                composable(ROUTE_HOME) {
                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                        HomeRoute(homeState.value, openItem, navController)
                    }
                }
                composable(
                    route = "collections/{anime}",
                    arguments = listOf(navArgument("anime") { type = NavType.BoolType })
                ) { entry ->
                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                        MobileCollectionsRoute(entry, openItem, navController)
                    }
                }
                composable(
                    route = "collection/{collectionId}",
                    arguments = listOf(navArgument("collectionId") { type = NavType.LongType })
                ) { entry ->
                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                        CollectionDetailsRoute(entry, navController)
                    }
                }
                composable(
                    route = ROUTE_DETAILS,
                    arguments = listOf(navArgument(ARG_VIDEO_ID) { type = NavType.LongType })
                ) { entry ->
                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                        VideoDetailsRoute(entry, navController)
                    }
                }
                composable(
                    route = ROUTE_TVSHOW,
                    arguments = listOf(navArgument(ARG_SHOW_ID) { type = NavType.LongType })
                ) { entry ->
                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                        TvShowDetailsRoute(entry, navController)
                    }
                }
            }
        }
    }
}
