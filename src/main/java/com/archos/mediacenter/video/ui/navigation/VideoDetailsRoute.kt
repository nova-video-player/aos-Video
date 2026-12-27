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

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.archos.mediacenter.video.browser.adapters.`object`.NonIndexedVideo
import com.archos.mediacenter.video.ui.data.BrowserFile
import com.archos.mediacenter.video.ui.mobile.MobileVideoDetailsScreen
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.VideoManagementAction
import com.archos.mediacenter.video.ui.tv.TvVideoDetailsScreen
import com.archos.mediacenter.video.ui.viewmodel.VideoDetailsViewModel
import com.archos.mediacenter.video.utils.WebUtils

internal const val EXPLORER_SOURCE = "explorer_source"

internal fun BrowserFile.detailsSource() = bundleOf(
    "uri" to uri.toString(), "stream" to (video?.streamingUri ?: uri).toString(), "name" to name,
    "thumbnail" to (file as? com.archos.mediacenter.filecoreextension.upnp2.UpnpFile2)?.thumbnailUri?.toString(),
    "resume" to video?.resumeMs, "duration" to video?.durationMs, "writable" to writable
)

internal fun Bundle.fileVideo(): NonIndexedVideo = NonIndexedVideo(
    requireNotNull(getString("stream")).toUri(), requireNotNull(getString("uri")).toUri(),
    getString("name"), getString("thumbnail")?.toUri()
).apply {
    setResumeMs(getInt("resume", -1))
    setDuration(getInt("duration", -1))
}

@Composable
internal fun NovaNavigation.VideoDetailsRoute(entry: NavBackStackEntry, navController: NavController) {
    val context = LocalContext.current
    val videoId = entry.arguments?.getLong(ARG_VIDEO_ID) ?: -1L
    val detailsViewModel: VideoDetailsViewModel = viewModel(entry)
    val videoSeed = remember(videoId) {
        val pending = pendingVideoSeed?.takeIf { it.videoId == videoId }
        pendingVideoSeed = null
        if (pending != null) {
            detailsViewModel.seedPreview(pending)
        }
        pending
    }
    val detailsUiState by detailsViewModel.uiState.collectAsStateWithLifecycle()
    val detailsRevision by detailsViewModel.dataRevision.collectAsStateWithLifecycle()

    LaunchedEffect(videoId) {
        val source = entry.savedStateHandle.get<Bundle>(EXPLORER_SOURCE)
        detailsViewModel.loadFromRoute(videoId, videoSeed, source?.fileVideo(), source?.getBoolean("writable") != false)
    }
    LaunchedEffect(detailsRevision) {
        if (detailsRevision > 0) homeViewModel.refresh()
    }
    BindResults(detailsViewModel, detailsViewModel::reconcilePlaybackReturn, detailsViewModel::refreshSubtitles)

    val manage: (VideoManagementAction) -> Unit = { action ->
        detailsViewModel.currentPlaybackVideo()?.let { video ->
            val finishRemoval: () -> Unit = {
                homeViewModel.refresh()
                if (navController.currentBackStackEntry === entry &&
                    detailsViewModel.currentPlaybackVideo()?.id == video.id
                ) navController.popBackStack()
            }
            when (action) {
                VideoManagementAction.ADD_TO_LIST -> openAddToList(video)
                VideoManagementAction.SCRAP -> if (isTvMode) navController.navigate(identifyRoute(video.id))
                    else openManualScrape(video)
                VideoManagementAction.UNSCRAP -> detailsViewModel.unscrap()
                VideoManagementAction.INDEX -> detailsViewModel.indexVideo()
                VideoManagementAction.UNINDEX -> detailsViewModel.unindexVideo(finishRemoval)
                VideoManagementAction.DELETE -> startDeleteVideo(video, finishRemoval)
            }
        }
    }

    val handleSelectPoster: (Long) -> Unit = { id ->
        detailsViewModel.selectPoster(id) { context.reportArtworkChange(it, backdrop = false) }
    }
    val handleSelectBackdrop: (Long) -> Unit = { id ->
        detailsViewModel.selectBackdrop(id) { context.reportArtworkChange(it, backdrop = true) }
    }
    val handleOpenWebLink: (String) -> Unit = { url ->
        WebUtils.openWebLink(context, url)
    }
    val play: (PlaybackMode) -> Unit = { mode ->
        detailsViewModel.currentPlaybackVideo()?.let {
            detailsViewModel.markPlaybackLaunched()
            startPlayback(it, mode)
        }
    }
    val download: () -> Unit = { detailsViewModel.currentPlaybackVideo()?.let(downloadSubtitles) }
    val choose: () -> Unit = { detailsViewModel.currentPlaybackVideo()?.let(chooseSubtitles) }

    if (isTvMode) {
        TvVideoDetailsScreen(
            uiState = detailsUiState,
            initiallyExpanded = remember(entry) { entry.savedStateHandle.remove<Boolean>(EXPAND_ACTIONS) == true },
            onDownload = {
                detailsViewModel.currentPlaybackVideo()?.fileUri?.let { downloads.download(listOf(it)) }
            },
            onPlay = play,
            onSelectVersion = detailsViewModel::selectVersion,
            onNextEpisode = detailsViewModel::loadNextEpisode,
            onAllEpisodes = { showId -> navController.navigate(tvShowRoute(showId)) },
            onRetryProbe = detailsViewModel::retryProbe,
            onToggleWatched = detailsViewModel::toggleWatched,
            onDownloadSubtitles = download,
            onChooseSubtitles = choose,
            onManage = manage,
            onOpenTrailer = openTrailer,
            onSelectPoster = handleSelectPoster,
            onSelectBackdrop = handleSelectBackdrop,
            onOpenWebLink = handleOpenWebLink
        )
    } else {
        MobileVideoDetailsScreen(
            uiState = detailsUiState,
            onBack = { navController.popBackStack() },
            onPlay = play,
            onSelectVersion = detailsViewModel::selectVersion,
            onNextEpisode = detailsViewModel::loadNextEpisode,
            onAllEpisodes = { showId -> navController.navigate(tvShowRoute(showId)) },
            onRetryProbe = detailsViewModel::retryProbe,
            onToggleWatched = detailsViewModel::toggleWatched,
            onDownloadSubtitles = download,
            onChooseSubtitles = choose,
            onManage = manage,
            onOpenTrailer = openTrailer,
            onSelectPoster = handleSelectPoster,
            onSelectBackdrop = handleSelectBackdrop,
            onOpenWebLink = handleOpenWebLink
        )
    }
}
