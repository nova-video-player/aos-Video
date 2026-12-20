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
package com.archos.mediacenter.video.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.player.PlaybackExitInfoCache
import com.archos.mediacenter.video.ui.data.VideoDetailsRepository
import com.archos.mediacenter.video.ui.data.mapper.VideoDetailsFormatter
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.model.VideoPreviewSeed
import com.archos.mediascraper.ScraperImage
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VideoDetailsViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val repository = VideoDetailsRepository(application)
    private val _uiState = MutableStateFlow(VideoDetailsUiState())
    val uiState: StateFlow<VideoDetailsUiState> = _uiState.asStateFlow()

    private val _dataRevision = MutableStateFlow(0)
    val dataRevision: StateFlow<Int> = _dataRevision.asStateFlow()

    private var currentVideoId: Long = savedStateHandle.get<Long>(KEY_ACTIVE_VIDEO_ID) ?: -1L
    private var initialRouteVideoId: Long = savedStateHandle.get<Long>(KEY_INITIAL_ROUTE_ID) ?: -1L
    private var playbackVideo: Video? = null
    private var frozenVersionOrderIds: List<Long> = emptyList()
    private var awaitingPlaybackReturn: Boolean = false
    private var rawPostersById: Map<Long, ScraperImage> = emptyMap()
    private var rawBackdropsById: Map<Long, ScraperImage> = emptyMap()

    private val requestGeneration = AtomicLong(0L)
    private var baseJob: Job? = null
    private var tagsJob: Job? = null
    private var probeJob: Job? = null

    fun currentPlaybackVideo(): Video? = playbackVideo

    fun seedPreview(seed: VideoPreviewSeed) {
        if (currentVideoId == seed.videoId || _uiState.value.videoId == seed.videoId) return
        _uiState.value = VideoDetailsUiState(
            isLoading = false,
            isMissing = false,
            videoId = seed.videoId,
            title = seed.title,
            subtitle = seed.subtitle,
            plot = seed.plot,
            posterModel = seed.posterModel,
            backdropModel = seed.backdropModel ?: seed.posterModel,
            badges = seed.technicalBadges
        )
    }

    /**
     * Entry point from the NavHost route. Preserves an in-place switched version or
     * next episode if the composable re-enters with the same initial route argument.
     */
    fun loadFromRoute(routeVideoId: Long, seed: VideoPreviewSeed? = null) {
        if (routeVideoId < 0L) return
        val targetId = if (initialRouteVideoId == routeVideoId && currentVideoId >= 0L) {
            currentVideoId
        } else {
            initialRouteVideoId = routeVideoId
            savedStateHandle[KEY_INITIAL_ROUTE_ID] = routeVideoId
            frozenVersionOrderIds = emptyList()
            routeVideoId
        }
        loadInternal(videoId = targetId, keepVersionOrder = false, forceReprobe = false, seed = seed)
    }

    fun selectVersion(versionVideoId: Long) {
        if (versionVideoId < 0L || versionVideoId == currentVideoId) return
        loadInternal(videoId = versionVideoId, keepVersionOrder = true, forceReprobe = false)
    }

    fun loadNextEpisode() {
        val nextId = _uiState.value.nextEpisode?.videoId ?: return
        frozenVersionOrderIds = emptyList()
        loadInternal(videoId = nextId, keepVersionOrder = false, forceReprobe = false)
    }

    fun retryProbe() {
        val video = playbackVideo ?: return
        val gen = requestGeneration.get()
        startProbeStage(video = video, generation = gen, forceReprobe = true)
    }

    fun refreshSubtitles() {
        val video = playbackVideo ?: return
        val gen = requestGeneration.get()
        viewModelScope.launch {
            val subs = repository.refreshSubtitlesOnly(video)
            if (requestGeneration.get() == gen) {
                _uiState.value = _uiState.value.copy(subtitles = subs)
            }
        }
    }

    fun refresh() {
        val videoId = currentVideoId
        if (videoId < 0L) return
        loadInternal(videoId = videoId, keepVersionOrder = true, forceReprobe = false)
    }

    fun toggleWatched() {
        val video = playbackVideo ?: return
        viewModelScope.launch {
            repository.toggleWatched(video)
            _dataRevision.value += 1
            loadInternal(videoId = video.id, keepVersionOrder = true, forceReprobe = false)
        }
    }

    fun unscrap() {
        val video = playbackVideo ?: return
        viewModelScope.launch {
            repository.unscrap(video)
            _dataRevision.value += 1
            loadInternal(videoId = video.id, keepVersionOrder = false, forceReprobe = false)
        }
    }

    fun indexVideo() {
        val video = playbackVideo ?: return
        viewModelScope.launch {
            repository.indexVideo(video)
            _dataRevision.value += 1
            loadInternal(videoId = video.id, keepVersionOrder = true, forceReprobe = false)
        }
    }

    fun unindexVideo(onComplete: () -> Unit) {
        val video = playbackVideo ?: return
        viewModelScope.launch {
            repository.unindexVideo(video)
            _dataRevision.value += 1
            onComplete()
        }
    }

    fun markExternalMutation() {
        _dataRevision.value += 1
    }

    fun selectPoster(artworkId: Long, onResult: (Boolean) -> Unit) {
        val video = playbackVideo ?: return
        val image = rawPostersById[artworkId] ?: return
        val gen = requestGeneration.get()
        viewModelScope.launch {
            val updatedModel = repository.applyPoster(video, image)
            if (requestGeneration.get() != gen) return@launch
            if (updatedModel != null) {
                _dataRevision.value += 1
                val current = _uiState.value
                _uiState.value = current.copy(
                    posterModel = updatedModel,
                    posters = current.posters.map { it.copy(isSelected = it.id == artworkId) }
                )
                onResult(true)
            } else {
                onResult(false)
            }
        }
    }

    fun selectBackdrop(artworkId: Long, onResult: (Boolean) -> Unit) {
        val image = rawBackdropsById[artworkId] ?: return
        val gen = requestGeneration.get()
        viewModelScope.launch {
            val updatedModel = repository.applyBackdrop(image)
            if (requestGeneration.get() != gen) return@launch
            if (updatedModel != null) {
                _dataRevision.value += 1
                val current = _uiState.value
                _uiState.value = current.copy(
                    backdropModel = updatedModel,
                    backdrops = current.backdrops.map { it.copy(isSelected = it.id == artworkId) }
                )
                onResult(true)
            } else {
                onResult(false)
            }
        }
    }

    fun markPlaybackLaunched() {
        awaitingPlaybackReturn = true
    }

    /**
     * Reconciles return from PlayerActivity, including binge-watching / autoplay
     * into a different episode, and refreshes resume/watched state.
     */
    fun reconcilePlaybackReturn() {
        val currentId = currentVideoId
        if (currentId < 0L) return
        if (!awaitingPlaybackReturn) {
            loadInternal(videoId = currentId, keepVersionOrder = true, forceReprobe = false)
            return
        }
        awaitingPlaybackReturn = false
        val playerVideoId = CustomApplication.getLastVideoPlayedId()
        val playerVideoUri: Uri? = CustomApplication.getLastVideoPlayedUri()
        val exitInfo = PlaybackExitInfoCache.take(
            playerVideoId,
            playerVideoUri,
            currentId,
            playbackVideo?.fileUri
        )
        if (playerVideoId >= 0L && playerVideoId != currentId) {
            frozenVersionOrderIds = emptyList()
            _dataRevision.value += 1
            loadInternal(videoId = playerVideoId, keepVersionOrder = false, forceReprobe = false)
            return
        }
        if (playerVideoUri != null && playbackVideo?.fileUri != null && playerVideoUri != playbackVideo?.fileUri) {
            viewModelScope.launch {
                val resolvedId = repository.findVideoIdByUri(playerVideoUri)
                if (resolvedId != null && resolvedId >= 0L && resolvedId != currentId) {
                    frozenVersionOrderIds = emptyList()
                    _dataRevision.value += 1
                    loadInternal(videoId = resolvedId, keepVersionOrder = false, forceReprobe = false)
                } else {
                    loadInternal(videoId = currentId, keepVersionOrder = true, forceReprobe = false)
                }
            }
            return
        }
        if (exitInfo != null) {
            _dataRevision.value += 1
        }
        loadInternal(videoId = currentId, keepVersionOrder = true, forceReprobe = false)
    }

    private fun loadInternal(
        videoId: Long,
        keepVersionOrder: Boolean,
        forceReprobe: Boolean,
        seed: VideoPreviewSeed? = null
    ) {
        val isNewVideo = currentVideoId != videoId
        currentVideoId = videoId
        savedStateHandle[KEY_ACTIVE_VIDEO_ID] = videoId

        if (isNewVideo && !keepVersionOrder) {
            playbackVideo = null
            if (seed != null && seed.videoId == videoId) {
                _uiState.value = VideoDetailsUiState(
                    isLoading = false,
                    isMissing = false,
                    videoId = seed.videoId,
                    title = seed.title,
                    subtitle = seed.subtitle,
                    plot = seed.plot,
                    posterModel = seed.posterModel,
                    backdropModel = seed.backdropModel ?: seed.posterModel,
                    badges = seed.technicalBadges
                )
            } else if (_uiState.value.videoId != videoId) {
                _uiState.value = VideoDetailsUiState(isLoading = true, videoId = videoId)
            }
        }

        val generation = requestGeneration.incrementAndGet()
        baseJob?.cancel()
        tagsJob?.cancel()
        probeJob?.cancel()

        baseJob = viewModelScope.launch {
            val baseResult = repository.loadBaseDetails(
                videoId = videoId,
                frozenVersionOrderIds = if (keepVersionOrder) frozenVersionOrderIds else emptyList()
            )
            if (requestGeneration.get() != generation) return@launch

            playbackVideo = baseResult.playbackVideo
            if (!keepVersionOrder || frozenVersionOrderIds.isEmpty()) {
                frozenVersionOrderIds = baseResult.versionOrderIds
            }
            _uiState.value = baseResult.uiState

            val video = baseResult.playbackVideo ?: return@launch

            // Stage 2: Fast local scraper tags (plot, genres, director, cast, trailers, artwork, web links)
            tagsJob = viewModelScope.launch {
                val tagsResult = repository.loadScraperTags(video, baseResult.uiState.showId)
                if (requestGeneration.get() != generation || tagsResult == null) return@launch
                rawPostersById = tagsResult.rawPosters.associateBy { it.id }
                rawBackdropsById = tagsResult.rawBackdrops.associateBy { it.id }
                val current = _uiState.value
                _uiState.value = current.copy(
                    plot = current.plot.ifBlank { tagsResult.plot },
                    director = tagsResult.director,
                    actors = tagsResult.actors,
                    genres = tagsResult.genres,
                    backdropModel = current.backdropModel ?: tagsResult.backdropModel,
                    showId = if (tagsResult.showId > 0L) tagsResult.showId else current.showId,
                    nextEpisode = current.nextEpisode ?: tagsResult.nextEpisode,
                    trailers = tagsResult.trailers,
                    posters = tagsResult.posters,
                    backdrops = tagsResult.backdrops,
                    webLinks = tagsResult.webLinks
                )
            }

            // Stage 3: Async metadata probe + external sidecars + remote resume
            startProbeStage(video = video, generation = generation, forceReprobe = forceReprobe)
        }
    }

    private fun startProbeStage(
        video: Video,
        generation: Long,
        forceReprobe: Boolean
    ) {
        probeJob?.cancel()
        if (forceReprobe) {
            _uiState.value = _uiState.value.copy(
                technicalSpecs = _uiState.value.technicalSpecs.copy(
                    isLoading = true,
                    isUnreachable = false
                )
            )
        }
        probeJob = viewModelScope.launch {
            val probeResult = repository.probeMetadataAndSubtitles(
                video = video,
                forceReprobe = forceReprobe
            )
            if (requestGeneration.get() != generation) return@launch

            val current = _uiState.value
            val resume = VideoDetailsFormatter.resolveResumeState(
                localResumeMs = video.resumeMs,
                remoteResumeMs = probeResult.remoteResumeMs,
                durationMs = video.durationMs
            )
            _uiState.value = current.copy(
                technicalSpecs = probeResult.technicalSpecs,
                subtitles = probeResult.subtitles,
                badges = probeResult.updatedBadges ?: current.badges,
                localResumeLabel = resume.localResumeLabel,
                remoteResumeLabel = resume.remoteResumeLabel,
                hasDistinctResumePositions = resume.hasDistinctResumePositions,
                progressFraction = resume.progressFraction,
                canResumeLocal = resume.canResumeLocal,
                canResumeRemote = resume.canResumeRemote
            )
            if (probeResult.savedToDb) {
                _dataRevision.value += 1
            }
        }
    }

    companion object {
        private const val KEY_ACTIVE_VIDEO_ID = "active_video_id"
        private const val KEY_INITIAL_ROUTE_ID = "initial_route_id"
    }
}
