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
import com.archos.mediacenter.video.ui.data.ArtworkRepository
import com.archos.mediacenter.video.ui.data.CollectionArtwork
import com.archos.mediacenter.video.ui.data.CollectionDetailsRepository
import com.archos.mediacenter.video.ui.model.CollectionDetailsUiState
import com.archos.mediacenter.video.ui.model.CollectionPreviewSeed
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CollectionDetailsViewModel(application: Application) : AndroidViewModel(application) {

    private val artworkRepository = ArtworkRepository(application)
    private val repository = CollectionDetailsRepository(application)
    private val _uiState = MutableStateFlow(CollectionDetailsUiState())
    val uiState: StateFlow<CollectionDetailsUiState> = _uiState.asStateFlow()

    private var currentCollectionId: Long = -1L
    private var resumeVideo: Video? = null
    private val requestGeneration = AtomicLong(0L)
    private var loadJob: Job? = null
    private var artwork: CollectionArtwork? = null
    private var artworkSave: Job? = null

    fun currentResumeVideo(): Video? = resumeVideo

    fun seedPreview(seed: CollectionPreviewSeed) {
        if (currentCollectionId == seed.collectionId || _uiState.value.collectionId == seed.collectionId) return
        _uiState.value = CollectionDetailsUiState(
            isLoading = false,
            isMissing = false,
            isLoadingMovies = true,
            collectionId = seed.collectionId,
            title = seed.title,
            subtitle = seed.subtitle,
            plot = seed.plot,
            posterModel = seed.posterModel,
            backdropModel = seed.backdropModel ?: seed.posterModel
        )
    }

    fun load(collectionId: Long) {
        if (collectionId != currentCollectionId) artwork = null
        currentCollectionId = collectionId
        loadInternal(collectionId)
    }

    fun refresh() {
        val id = currentCollectionId
        if (id <= 0L) return
        loadInternal(id)
    }

    private var watchJob: Job? = null

    fun toggleCollectionWatched(onUpdated: () -> Unit) {
        val id = currentCollectionId
        if (id <= 0L || _uiState.value.movies.isEmpty() || watchJob?.isActive == true) return
        val selection = _uiState.value
        watchJob = viewModelScope.launch {
            repository.setWatchedForCollection(selection, watched = !selection.isWatched)
            onUpdated()
            if (id == currentCollectionId) loadInternal(id)
        }
    }

    fun selectArtwork(artworkId: Long, isBackdrop: Boolean, onResult: (Boolean) -> Unit) {
        val choices = artwork ?: return
        val id = currentCollectionId
        val images = if (isBackdrop) choices.backdrops else choices.posters
        val image = images.firstOrNull { it.id == artworkId } ?: return
        if (artworkSave?.isActive == true) return
        artworkSave = viewModelScope.launch {
            val file = artworkRepository.applyArtwork(id, image)
            if (id != currentCollectionId) return@launch
            if (file != null) {
                val state = _uiState.value
                val options = CollectionDetailsRepository.artworkOptions(images, image)
                _uiState.value = if (isBackdrop) {
                    state.copy(backdropModel = file, backdrops = options)
                } else {
                    state.copy(posterModel = file, posters = options)
                }
                if (loadJob?.isActive == true) loadInternal(id)
            }
            onResult(file != null)
        }
    }

    private fun loadInternal(collectionId: Long) {
        val gen = requestGeneration.incrementAndGet()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val result = repository.loadCollectionDetails(collectionId)
            if (requestGeneration.get() != gen) return@launch
            resumeVideo = result.resumeVideo
            if (result.uiState.isMissing) {
                _uiState.value = result.uiState
                return@launch
            }
            // Publish local details before fetching alternatives. Reuse them on playback return.
            if (artwork == null) {
                _uiState.value = result.uiState
                val fetched = repository.loadArtwork(result) ?: return@launch
                if (requestGeneration.get() != gen) return@launch
                artwork = fetched
            }
            val choices = artwork ?: return@launch
            _uiState.value = result.uiState.copy(
                posters = CollectionDetailsRepository.artworkOptions(choices.posters, result.poster),
                backdrops = CollectionDetailsRepository.artworkOptions(choices.backdrops, result.backdrop)
            )
        }
    }
}
