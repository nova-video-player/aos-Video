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
import com.archos.mediacenter.video.ui.data.CollectionDetailsRepository
import com.archos.mediacenter.video.ui.model.CollectionDetailsUiState
import com.archos.mediacenter.video.ui.model.CollectionPreviewSeed
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

class CollectionDetailsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = CollectionDetailsRepository(application)
    private val _uiState = MutableStateFlow(CollectionDetailsUiState())
    val uiState: StateFlow<CollectionDetailsUiState> = _uiState.asStateFlow()

    private var currentCollectionId: Long = -1L
    private var resumeVideo: Video? = null
    private val requestGeneration = AtomicLong(0L)
    private var loadJob: Job? = null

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
        val targetWatched = !_uiState.value.isWatched
        watchJob = viewModelScope.launch {
            repository.setWatchedForCollection(_uiState.value, watched = targetWatched)
            onUpdated()
            loadInternal(id)
        }
    }

    private fun loadInternal(collectionId: Long) {
        val gen = requestGeneration.incrementAndGet()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val result = repository.loadCollectionDetails(collectionId)
            if (requestGeneration.get() != gen) return@launch
            resumeVideo = result.resumeVideo
            _uiState.value = result.uiState
        }
    }
}
