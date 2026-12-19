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
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.MoviesUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal const val LIBRARY_FOCUS_DEBOUNCE_MS = 160L

internal fun filterItemsByScraperIdsCsv(
    allItems: List<HomeVideoItem>,
    idsCsv: String
): List<HomeVideoItem> {
    if (allItems.isEmpty() || idsCsv.isBlank()) return emptyList()
    val idSet = HashSet<Long>()
    idsCsv.split(',').forEach { token ->
        token.trim().toLongOrNull()?.let { idSet.add(it) }
    }
    if (idSet.isEmpty()) return emptyList()
    return allItems.filter { it.scraperId in idSet }
}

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

    // In-memory caches cleared only on refresh()
    private var cachedAllMovies: List<HomeVideoItem>? = null
    private var cachedAllCollections: List<HomeVideoItem>? = null
    private val cachedBucketsByTab = HashMap<MovieViewTab, List<MovieFilterBucket>>()

    fun ensureLoaded() {
        if (!hasInitialized) {
            selectTab(_uiState.value.activeTab, forceReload = true, immediate = true)
        }
    }

    fun refresh() {
        if (!hasInitialized) return
        cachedAllMovies = null
        cachedAllCollections = null
        cachedBucketsByTab.clear()
        val state = _uiState.value
        loadTab(state.activeTab, preferredBucketId = state.selectedBucketId, immediate = true)
    }

    fun selectTab(
        tab: MovieViewTab,
        forceReload: Boolean = false,
        immediate: Boolean = true
    ) {
        hasInitialized = true
        if (!forceReload && _uiState.value.activeTab == tab && !_uiState.value.isLoadingMovies) {
            return
        }
        if (!forceReload) {
            savedFocusedMovieId = null
            savedFocusedMovieIndex = 0
        }
        loadTab(tab, preferredBucketId = null, immediate = immediate)
    }

    fun selectBucket(bucket: MovieFilterBucket, immediate: Boolean = true) {
        if (_uiState.value.selectedBucketId == bucket.id && !_uiState.value.isLoadingMovies) {
            return
        }
        savedFocusedMovieId = null
        savedFocusedMovieIndex = 0
        activeLoadJob?.cancel()

        val allCached = cachedAllMovies
        if (immediate && allCached != null) {
            _uiState.value = _uiState.value.copy(
                selectedBucketId = bucket.id,
                movies = filterItemsByScraperIdsCsv(allCached, bucket.movieIdsCsv),
                isLoadingMovies = false,
                hasError = false
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            selectedBucketId = bucket.id,
            isLoadingMovies = allCached == null,
            hasError = false
        )
        activeLoadJob = viewModelScope.launch {
            if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
            val cachedNow = cachedAllMovies
            if (cachedNow != null) {
                _uiState.value = _uiState.value.copy(
                    movies = filterItemsByScraperIdsCsv(cachedNow, bucket.movieIdsCsv),
                    isLoadingMovies = false,
                    hasError = false
                )
                return@launch
            }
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

    private fun loadTab(
        tab: MovieViewTab,
        preferredBucketId: Long?,
        immediate: Boolean
    ) {
        activeLoadJob?.cancel()
        val previous = _uiState.value
        if ((tab == MovieViewTab.COLLECTIONS) != (previous.activeTab == MovieViewTab.COLLECTIONS)) {
            _uiState.value = previous.copy(movies = emptyList())
        }
        if (tab == MovieViewTab.ALL || tab == MovieViewTab.COLLECTIONS) {
            val cachedList = if (tab == MovieViewTab.ALL) cachedAllMovies else cachedAllCollections
            if (cachedList != null && (immediate || tab == MovieViewTab.COLLECTIONS)) {
                _uiState.value = _uiState.value.copy(
                    activeTab = tab,
                    buckets = emptyList(),
                    selectedBucketId = null,
                    movies = cachedList,
                    isLoadingBuckets = false,
                    isLoadingMovies = false,
                    hasError = false
                )
                return
            }
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                buckets = emptyList(),
                selectedBucketId = null,
                isLoadingBuckets = false,
                isLoadingMovies = cachedList == null && _uiState.value.movies.isEmpty(),
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
                val cachedNow = if (tab == MovieViewTab.ALL) cachedAllMovies else cachedAllCollections
                if (cachedNow != null) {
                    _uiState.value = _uiState.value.copy(
                        movies = cachedNow,
                        isLoadingMovies = false,
                        hasError = false
                    )
                    return@launch
                }
                val result = runCatching {
                    if (tab == MovieViewTab.COLLECTIONS) {
                        repository.loadAllCollections()
                    } else {
                        repository.loadAllMoviesTwoPhase { initialBatch ->
                            _uiState.value = _uiState.value.copy(
                                movies = initialBatch,
                                isLoadingMovies = false,
                                hasError = false
                            )
                        }
                    }
                }
                _uiState.value = result.fold(
                    onSuccess = { movies ->
                        if (tab == MovieViewTab.COLLECTIONS) {
                            cachedAllCollections = movies
                        } else {
                            cachedAllMovies = movies
                        }
                        _uiState.value.copy(
                            movies = movies,
                            isLoadingMovies = false,
                            hasError = false
                        )
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        _uiState.value.copy(
                            isLoadingMovies = false,
                            hasError = true
                        )
                    }
                )
            }
        } else {
            val cachedBuckets = cachedBucketsByTab[tab]
            val allCached = cachedAllMovies
            if (immediate && cachedBuckets != null && allCached != null) {
                val chosen = preferredBucketId?.let { id -> cachedBuckets.firstOrNull { it.id == id } }
                    ?: cachedBuckets.firstOrNull()
                val filtered = if (chosen == null) {
                    emptyList()
                } else {
                    filterItemsByScraperIdsCsv(allCached, chosen.movieIdsCsv)
                }
                _uiState.value = _uiState.value.copy(
                    activeTab = tab,
                    buckets = cachedBuckets,
                    selectedBucketId = chosen?.id,
                    movies = filtered,
                    isLoadingBuckets = false,
                    isLoadingMovies = false,
                    hasError = false
                )
                return
            }

            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                isLoadingBuckets = cachedBuckets == null,
                isLoadingMovies = cachedBuckets == null || allCached == null,
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
                val bucketsResult = cachedBuckets?.let { Result.success(it) }
                    ?: runCatching { repository.loadBuckets(tab) }
                bucketsResult.fold(
                    onSuccess = { buckets ->
                        cachedBucketsByTab[tab] = buckets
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
                            val cachedNow = cachedAllMovies
                            if (cachedNow != null) {
                                _uiState.value = _uiState.value.copy(
                                    movies = filterItemsByScraperIdsCsv(cachedNow, chosen.movieIdsCsv),
                                    isLoadingMovies = false,
                                    hasError = false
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
