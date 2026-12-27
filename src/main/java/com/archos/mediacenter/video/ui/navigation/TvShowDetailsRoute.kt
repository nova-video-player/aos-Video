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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.archos.mediacenter.video.ui.mobile.MobileTvShowDetailsScreen
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.tv.TvShowDetailsScreen
import com.archos.mediacenter.video.ui.viewmodel.TvShowDetailsViewModel
import com.archos.mediacenter.video.utils.WebUtils

@Composable
internal fun NovaNavigation.TvShowDetailsRoute(entry: NavBackStackEntry, navController: NavController) {
    val context = LocalContext.current
    val showId = entry.arguments?.getLong(ARG_SHOW_ID) ?: -1L
    val showViewModel: TvShowDetailsViewModel = viewModel(entry)
    val seed = remember(showId) {
        val pending = pendingTvShowSeed?.takeIf { it.showId == showId }
        pendingTvShowSeed = null
        if (pending != null) {
            showViewModel.seedPreview(pending)
        }
        pending
    }
    val showUiState by showViewModel.uiState.collectAsStateWithLifecycle()
    val showRevision by showViewModel.dataRevision.collectAsStateWithLifecycle()

    LaunchedEffect(showId) {
        showViewModel.load(showId, seed)
    }
    LaunchedEffect(showRevision) {
        if (showRevision > 0) homeViewModel.refresh()
    }
    BindResults(showViewModel, showViewModel::refresh)

    val handlePlayResumeEpisode: () -> Unit = {
        showViewModel.currentResumeVideo()?.let { video ->
            startPlayback(video, PlaybackMode.DEFAULT)
        }
    }
    val handleEpisodeClick: (Long) -> Unit = { videoId ->
        navController.navigate(detailsRoute(videoId))
    }
    val handleSelectPoster: (Long) -> Unit = { id ->
        showViewModel.selectPoster(id) { context.reportArtworkChange(it, backdrop = false) }
    }
    val handleSelectBackdrop: (Long) -> Unit = { id ->
        showViewModel.selectBackdrop(id) { context.reportArtworkChange(it, backdrop = true) }
    }
    val handleOpenWebLink: (String) -> Unit = { url ->
        WebUtils.openWebLink(context, url)
    }

    if (isTvMode) {
        TvShowDetailsScreen(
            uiState = showUiState,
            initiallyExpanded = remember(entry) { entry.savedStateHandle.remove<Boolean>(EXPAND_ACTIONS) == true },
            onDownload = { season -> downloads.download(showViewModel.downloadSources(season)) },
            onPlayResumeEpisode = handlePlayResumeEpisode,
            onSelectSeason = { season -> showViewModel.selectSeason(season) },
            onEpisodeClick = handleEpisodeClick,
            onToggleSeasonWatched = { showViewModel.toggleSeasonWatched() },
            onToggleShowWatched = { showViewModel.toggleShowWatched() },
            onOpenTrailer = openTrailer,
            onSelectPoster = handleSelectPoster,
            onSelectBackdrop = handleSelectBackdrop,
            onOpenWebLink = handleOpenWebLink
        )
    } else {
        MobileTvShowDetailsScreen(
            uiState = showUiState,
            onBack = { navController.popBackStack() },
            onPlayResumeEpisode = handlePlayResumeEpisode,
            onSelectSeason = { season -> showViewModel.selectSeason(season) },
            onEpisodeClick = handleEpisodeClick,
            onToggleSeasonWatched = { showViewModel.toggleSeasonWatched() },
            onToggleShowWatched = { showViewModel.toggleShowWatched() },
            onOpenTrailer = openTrailer,
            onSelectPoster = handleSelectPoster,
            onSelectBackdrop = handleSelectBackdrop,
            onOpenWebLink = handleOpenWebLink
        )
    }
}
