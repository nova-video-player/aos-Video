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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.archos.mediacenter.video.ui.mobile.MobileCollectionsScreen
import com.archos.mediacenter.video.ui.mobile.MobileHomeScreen
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.tv.TvHomeScreen

@Composable
internal fun NovaNavigation.HomeRoute(
    homeUiState: HomeUiState,
    openItem: (HomeVideoItem) -> Unit,
    navController: NavController
) {
    if (isTvMode) {
        TvHomeScreen(
            uiState = homeUiState,
            movies = homeViewModel.movies,
            tvShows = homeViewModel.tvShows,
            animes = homeViewModel.animes,
            focusStore = homeViewModel,
            onVideoClick = openItem,
            onNavigate = { handleNavigation(it, navController) }
        )
    } else {
        MobileHomeScreen(
            uiState = homeUiState,
            onVideoClick = openItem,
            onNavigate = { handleNavigation(it, navController) }
        )
    }
}

@Composable
internal fun NovaNavigation.MobileCollectionsRoute(
    entry: NavBackStackEntry,
    openItem: (HomeVideoItem) -> Unit,
    navController: NavController
) {
    val anime = entry.arguments?.getBoolean("anime") == true
    val pane = if (anime) homeViewModel.animes else homeViewModel.movies
    val grid by pane.uiState.collectAsStateWithLifecycle()
    DisposableEffect(anime) {
        if (anime) homeViewModel.animes.selectTab(AnimeViewTab.COLLECTIONS)
        else homeViewModel.movies.selectTab(MovieViewTab.COLLECTIONS)
        onDispose { pane.deactivate() }
    }
    MobileCollectionsScreen(
        anime = anime,
        items = grid.items,
        loading = grid.isLoadingItems,
        hasError = grid.hasError,
        onRetry = pane::retry,
        onBack = { navController.popBackStack() },
        onClick = openItem
    )
}
