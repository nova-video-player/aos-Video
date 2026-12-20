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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.archos.mediacenter.video.ui.mobile.MobileCollectionDetailsScreen
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.VideoPreviewSeed
import com.archos.mediacenter.video.ui.tv.TvCollectionDetailsScreen
import com.archos.mediacenter.video.ui.viewmodel.CollectionDetailsViewModel

@Composable
internal fun NovaNavigation.CollectionDetailsRoute(entry: NavBackStackEntry, navController: NavController) {
    val context = LocalContext.current
    val id = entry.arguments?.getLong("collectionId") ?: -1L
    val model: CollectionDetailsViewModel = viewModel(entry)
    pendingCollectionSeed?.takeIf { it.collectionId == id }?.let { seed ->
        model.seedPreview(seed)
        pendingCollectionSeed = null
    }
    val state by model.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(id) { model.load(id) }
    BindResults(model, model::refresh)
    val play: () -> Unit = {
        model.currentResumeVideo()?.let {
            startPlayback(it, if (state.isWatched) PlaybackMode.FROM_START else PlaybackMode.DEFAULT)
        }
    }
    val openMovie: (Long) -> Unit = { videoId ->
        pendingVideoSeed = state.movies.firstOrNull { it.videoId == videoId }?.let { movie ->
            VideoPreviewSeed(
                videoId = videoId, title = movie.title,
                subtitle = movie.year.takeIf { it > 0 }?.toString().orEmpty(),
                plot = movie.plot, posterModel = movie.posterModel,
                backdropModel = state.backdropModel, resolutionBadge = movie.resolutionBadge,
                technicalBadges = movie.technicalBadges
            )
        }
        navController.navigate(detailsRoute(videoId))
    }
    val toggle = { model.toggleCollectionWatched { homeViewModel.refresh() } }
    val selectArtwork: (Long, Boolean) -> Unit = { artworkId, isBackdrop ->
        model.selectArtwork(artworkId, isBackdrop) { ok ->
            context.reportArtworkChange(ok, isBackdrop)
            if (ok) homeViewModel.refresh()
        }
    }
    if (isTvMode) {
        TvCollectionDetailsScreen(state, play, openMovie, toggle, selectArtwork)
    } else {
        MobileCollectionDetailsScreen(
            state, { navController.popBackStack() }, play, openMovie, toggle, selectArtwork
        )
    }
}
