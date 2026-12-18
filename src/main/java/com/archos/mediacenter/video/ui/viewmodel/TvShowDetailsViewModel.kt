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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.ui.data.TvShowDetailsRepository
import com.archos.mediacenter.video.ui.model.EpisodeRowItem
import com.archos.mediacenter.video.ui.model.TvShowDetailsUiState
import com.archos.mediacenter.video.ui.model.TvShowPreviewSeed
import com.archos.mediascraper.ScraperImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class TvShowDetailsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TvShowDetailsRepository(application)
    private val _uiState = MutableStateFlow(TvShowDetailsUiState())
    val uiState: StateFlow<TvShowDetailsUiState> = _uiState.asStateFlow()

    private val _dataRevision = MutableStateFlow(0)
    val dataRevision: StateFlow<Int> = _dataRevision.asStateFlow()

    private var currentShowId: Long = -1L
    private var resumeVideo: Video? = null
    private var cachedEpisodesBySeason: Map<Int, List<EpisodeRowItem>> = emptyMap()
    private var rawPostersById: Map<Long, ScraperImage> = emptyMap()
    private var rawBackdropsById: Map<Long, ScraperImage> = emptyMap()

    private val requestGeneration = AtomicLong(0L)
    private var baseJob: Job? = null
    private var tagsJob: Job? = null

    fun currentResumeVideo(): Video? = resumeVideo

    fun seedPreview(seed: TvShowPreviewSeed) {
        if (currentShowId == seed.showId || _uiState.value.showId == seed.showId) return
        _uiState.value = TvShowDetailsUiState(
            isLoading = false,
            isMissing = false,
            showId = seed.showId,
            title = seed.title,
            subtitle = seed.subtitle,
            plot = seed.plot,
            posterModel = seed.posterModel,
            backdropModel = seed.backdropModel ?: seed.posterModel,
            isLoadingEpisodes = true
        )
    }

    fun load(showId: Long, seed: TvShowPreviewSeed? = null) {
        if (showId <= 0L) return
        val preserveSeason = if (currentShowId == showId) _uiState.value.selectedSeasonNumber else null
        loadInternal(showId = showId, preferredSeason = preserveSeason, seed = seed)
    }

    fun refresh() {
        val showId = currentShowId
        if (showId <= 0L) return
        loadInternal(showId = showId, preferredSeason = _uiState.value.selectedSeasonNumber)
    }

    fun selectSeason(seasonNumber: Int) {
        if (_uiState.value.selectedSeasonNumber == seasonNumber) return
        _uiState.value = _uiState.value.copy(
            selectedSeasonNumber = seasonNumber,
            episodes = cachedEpisodesBySeason[seasonNumber].orEmpty(),
            isLoadingEpisodes = false
        )
    }

    fun toggleSeasonWatched() {
        val showId = currentShowId
        val season = _uiState.value.selectedSeason ?: return
        if (showId <= 0L) return
        viewModelScope.launch {
            repository.setWatchedForSeason(showId, season.seasonNumber, watched = !season.isWatched)
            _dataRevision.value += 1
            loadInternal(showId = showId, preferredSeason = season.seasonNumber)
        }
    }

    fun toggleShowWatched() {
        val showId = currentShowId
        if (showId <= 0L) return
        val targetWatched = !_uiState.value.isWatched
        viewModelScope.launch {
            repository.setWatchedForShow(showId, watched = targetWatched)
            _dataRevision.value += 1
            loadInternal(showId = showId, preferredSeason = _uiState.value.selectedSeasonNumber)
        }
    }

    fun selectPoster(artworkId: Long, onResult: (Boolean) -> Unit) {
        val image = rawPostersById[artworkId] ?: return
        val gen = requestGeneration.get()
        viewModelScope.launch {
            val updated = repository.applyShowPoster(image)
            if (requestGeneration.get() != gen) return@launch
            if (updated != null) {
                _dataRevision.value += 1
                val current = _uiState.value
                _uiState.value = current.copy(
                    posterModel = updated,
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
            val updated = repository.applyShowBackdrop(image)
            if (requestGeneration.get() != gen) return@launch
            if (updated != null) {
                _dataRevision.value += 1
                val current = _uiState.value
                _uiState.value = current.copy(
                    backdropModel = updated,
                    backdrops = current.backdrops.map { it.copy(isSelected = it.id == artworkId) }
                )
                onResult(true)
            } else {
                onResult(false)
            }
        }
    }

    private fun loadInternal(
        showId: Long,
        preferredSeason: Int?,
        seed: TvShowPreviewSeed? = null
    ) {
        val isNewShow = currentShowId != showId
        currentShowId = showId
        if (isNewShow) {
            resumeVideo = null
            cachedEpisodesBySeason = emptyMap()
            rawPostersById = emptyMap()
            rawBackdropsById = emptyMap()
            _uiState.value = if (seed != null && seed.showId == showId) {
                TvShowDetailsUiState(
                    isLoading = false,
                    isMissing = false,
                    showId = showId,
                    title = seed.title,
                    subtitle = seed.subtitle,
                    plot = seed.plot,
                    posterModel = seed.posterModel,
                    backdropModel = seed.backdropModel ?: seed.posterModel,
                    isLoadingEpisodes = true
                )
            } else {
                TvShowDetailsUiState(isLoading = true, showId = showId)
            }
        }

        val generation = requestGeneration.incrementAndGet()
        baseJob?.cancel()
        tagsJob?.cancel()

        baseJob = viewModelScope.launch {
            val result = repository.loadShowBase(showId = showId, preferredSeasonNumber = preferredSeason)
            if (requestGeneration.get() != generation) return@launch
            resumeVideo = result.resumeVideo
            cachedEpisodesBySeason = result.episodesBySeason
            _uiState.value = result.uiState

            if (result.uiState.isMissing) return@launch

            val currentPosterPath = (result.uiState.posterModel as? File)?.path
            tagsJob = viewModelScope.launch {
                val tags = repository.loadShowTags(showId = showId, currentPosterPath = currentPosterPath)
                if (requestGeneration.get() != generation || tags == null) return@launch
                rawPostersById = tags.rawPosters.associateBy { it.id }
                rawBackdropsById = tags.rawBackdrops.associateBy { it.id }
                val current = _uiState.value
                _uiState.value = current.copy(
                    plot = current.plot.ifBlank { tags.plot },
                    genres = tags.genres,
                    actors = tags.actors,
                    studios = current.studios.ifBlank { tags.studios },
                    backdropModel = current.backdropModel ?: tags.backdropModel,
                    trailers = tags.trailers,
                    posters = tags.posters,
                    backdrops = tags.backdrops,
                    webLinks = tags.webLinks
                )
            }
        }
    }
}
