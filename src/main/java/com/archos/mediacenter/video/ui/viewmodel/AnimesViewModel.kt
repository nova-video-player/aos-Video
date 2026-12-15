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
import com.archos.mediacenter.video.ui.data.TvShowsAndAnimesRepository
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.LibraryPaneUiState
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AnimesViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TvShowsAndAnimesRepository(application)
    private val _uiState = MutableStateFlow(LibraryPaneUiState(activeTab = AnimeViewTab.ALL_MOVIES))
    val uiState: StateFlow<LibraryPaneUiState<AnimeViewTab>> = _uiState.asStateFlow()

    var savedFocusedItemId: Long? = null
    var savedFocusedItemIndex: Int = 0
    var savedFocusInGrid: Boolean = false

    private var activeLoadJob: Job? = null
    private var hasInitialized = false

    fun ensureLoaded() {
        if (!hasInitialized) {
            hasInitialized = true
            selectTab(_uiState.value.activeTab, forceReload = true)
        }
    }

    fun refresh() {
        if (!hasInitialized) return
        val state = _uiState.value
        loadTab(state.activeTab, preferredBucketId = state.selectedBucketId)
    }

    fun selectTab(tab: AnimeViewTab, forceReload: Boolean = false) {
        if (!forceReload && _uiState.value.activeTab == tab && !_uiState.value.isLoadingItems) {
            return
        }
        if (!forceReload) {
            savedFocusedItemId = null
            savedFocusedItemIndex = 0
        }
        loadTab(tab, preferredBucketId = null)
    }

    fun selectBucket(bucket: MovieFilterBucket) {
        if (_uiState.value.selectedBucketId == bucket.id && !_uiState.value.isLoadingItems) {
            return
        }
        savedFocusedItemId = null
        savedFocusedItemIndex = 0
        activeLoadJob?.cancel()
        _uiState.value = _uiState.value.copy(
            selectedBucketId = bucket.id,
            isLoadingItems = true,
            hasError = false
        )
        activeLoadJob = viewModelScope.launch {
            val result = runCatching { repository.loadAnimeMoviesForBucket(bucket.movieIdsCsv) }
            _uiState.value = result.fold(
                onSuccess = { items ->
                    _uiState.value.copy(items = items, isLoadingItems = false, hasError = false)
                },
                onFailure = {
                    _uiState.value.copy(isLoadingItems = false, hasError = true)
                }
            )
        }
    }

    private fun loadTab(tab: AnimeViewTab, preferredBucketId: Long?) {
        activeLoadJob?.cancel()
        if (tab == AnimeViewTab.ALL_MOVIES || tab == AnimeViewTab.ALL_SHOWS) {
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                buckets = emptyList(),
                selectedBucketId = null,
                isLoadingBuckets = false,
                isLoadingItems = _uiState.value.items.isEmpty(),
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                val result = runCatching {
                    if (tab == AnimeViewTab.ALL_MOVIES) {
                        repository.loadAllAnimeMovies()
                    } else {
                        repository.loadAllAnimeShows()
                    }
                }
                _uiState.value = result.fold(
                    onSuccess = { items ->
                        _uiState.value.copy(items = items, isLoadingItems = false, hasError = false)
                    },
                    onFailure = {
                        _uiState.value.copy(isLoadingItems = false, hasError = true)
                    }
                )
            }
        } else {
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                isLoadingBuckets = true,
                isLoadingItems = true,
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                val bucketsResult = runCatching { repository.loadAnimeBuckets(tab) }
                bucketsResult.fold(
                    onSuccess = { buckets ->
                        val chosen = preferredBucketId?.let { id -> buckets.firstOrNull { it.id == id } }
                            ?: buckets.firstOrNull()
                        _uiState.value = _uiState.value.copy(
                            buckets = buckets,
                            selectedBucketId = chosen?.id,
                            isLoadingBuckets = false
                        )
                        if (chosen == null) {
                            _uiState.value = _uiState.value.copy(items = emptyList(), isLoadingItems = false)
                        } else {
                            val itemsResult = runCatching { repository.loadAnimeMoviesForBucket(chosen.movieIdsCsv) }
                            _uiState.value = itemsResult.fold(
                                onSuccess = { items ->
                                    _uiState.value.copy(items = items, isLoadingItems = false, hasError = false)
                                },
                                onFailure = {
                                    _uiState.value.copy(isLoadingItems = false, hasError = true)
                                }
                            )
                        }
                    },
                    onFailure = {
                        _uiState.value = _uiState.value.copy(
                            buckets = emptyList(),
                            selectedBucketId = null,
                            isLoadingBuckets = false,
                            isLoadingItems = false,
                            hasError = true
                        )
                    }
                )
            }
        }
    }
}
