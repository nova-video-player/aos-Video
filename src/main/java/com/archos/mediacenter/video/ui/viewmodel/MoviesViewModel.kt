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
import com.archos.mediacenter.video.ui.data.MoviesRepository
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.MoviesUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MoviesViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MoviesRepository(application)
    private val _uiState = MutableStateFlow(MoviesUiState())
    val uiState: StateFlow<MoviesUiState> = _uiState.asStateFlow()

    // Focus bookmarks preserved across Details -> Back and config changes
    var savedFocusedMovieId: Long? = null
    var savedFocusedMovieIndex: Int = 0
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
        val currentBucketId = state.selectedBucketId
        loadTab(state.activeTab, preferredBucketId = currentBucketId)
    }

    fun selectTab(tab: MovieViewTab, forceReload: Boolean = false) {
        if (!forceReload && _uiState.value.activeTab == tab && !_uiState.value.isLoadingMovies) {
            return
        }
        if (!forceReload) {
            savedFocusedMovieId = null
            savedFocusedMovieIndex = 0
        }
        loadTab(tab, preferredBucketId = null)
    }

    fun selectBucket(bucket: MovieFilterBucket) {
        if (_uiState.value.selectedBucketId == bucket.id && !_uiState.value.isLoadingMovies) {
            return
        }
        savedFocusedMovieId = null
        savedFocusedMovieIndex = 0
        activeLoadJob?.cancel()
        _uiState.value = _uiState.value.copy(
            selectedBucketId = bucket.id,
            isLoadingMovies = true,
            hasError = false
        )
        activeLoadJob = viewModelScope.launch {
            val moviesResult = runCatching { repository.loadMoviesForBucket(bucket.movieIdsCsv) }
            _uiState.value = moviesResult.fold(
                onSuccess = { movies ->
                    _uiState.value.copy(
                        movies = movies,
                        isLoadingMovies = false,
                        hasError = false
                    )
                },
                onFailure = {
                    _uiState.value.copy(
                        isLoadingMovies = false,
                        hasError = true
                    )
                }
            )
        }
    }

    private fun loadTab(tab: MovieViewTab, preferredBucketId: Long?) {
        activeLoadJob?.cancel()
        if (tab == MovieViewTab.ALL) {
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                buckets = emptyList(),
                selectedBucketId = null,
                isLoadingBuckets = false,
                isLoadingMovies = _uiState.value.movies.isEmpty(),
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                val result = runCatching { repository.loadAllMovies() }
                _uiState.value = result.fold(
                    onSuccess = { movies ->
                        _uiState.value.copy(
                            movies = movies,
                            isLoadingMovies = false,
                            hasError = false
                        )
                    },
                    onFailure = {
                        _uiState.value.copy(
                            isLoadingMovies = false,
                            hasError = true
                        )
                    }
                )
            }
        } else {
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                isLoadingBuckets = true,
                isLoadingMovies = true,
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                val bucketsResult = runCatching { repository.loadBuckets(tab) }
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
                            _uiState.value = _uiState.value.copy(
                                movies = emptyList(),
                                isLoadingMovies = false
                            )
                        } else {
                            val moviesResult = runCatching { repository.loadMoviesForBucket(chosen.movieIdsCsv) }
                            _uiState.value = moviesResult.fold(
                                onSuccess = { movies ->
                                    _uiState.value.copy(
                                        movies = movies,
                                        isLoadingMovies = false,
                                        hasError = false
                                    )
                                },
                                onFailure = {
                                    _uiState.value.copy(
                                        isLoadingMovies = false,
                                        hasError = true
                                    )
                                }
                            )
                        }
                    },
                    onFailure = {
                        _uiState.value = _uiState.value.copy(
                            buckets = emptyList(),
                            selectedBucketId = null,
                            isLoadingBuckets = false,
                            isLoadingMovies = false,
                            hasError = true
                        )
                    }
                )
            }
        }
    }
}
