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

import com.archos.mediacenter.video.ui.data.MoviesRepository
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.ui.data.TvShowsRepository
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryPaneUiState
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AnimesViewModel(application: Application) : AndroidViewModel(application) {

    private val movies = MoviesRepository(application)
    private val shows = TvShowsRepository(application)
    private val _uiState = MutableStateFlow(LibraryPaneUiState(activeTab = AnimeViewTab.ALL_MOVIES))
    val uiState: StateFlow<LibraryPaneUiState<AnimeViewTab>> = _uiState.asStateFlow()

    var savedFocusedItemId: Long? = null
    var savedFocusedItemIndex: Int = 0
    var savedFocusInGrid: Boolean = false

    private var activeLoadJob: Job? = null
    private var hasInitialized = false

    private var cachedAllAnimeMovies: List<HomeVideoItem>? = null
    private var cachedAllAnimeShows: List<HomeVideoItem>? = null
    private var cachedAllAnimeCollections: List<HomeVideoItem>? = null
    private val cachedBucketsByTab = HashMap<AnimeViewTab, List<MovieFilterBucket>>()

    fun ensureLoaded() {
        if (!hasInitialized) {
            selectTab(_uiState.value.activeTab, forceReload = true, immediate = true)
        }
    }

    fun refresh() {
        if (!hasInitialized) return
        cachedAllAnimeMovies = null
        cachedAllAnimeShows = null
        cachedAllAnimeCollections = null
        cachedBucketsByTab.clear()
        val state = _uiState.value
        loadTab(state.activeTab, preferredBucketId = state.selectedBucketId, immediate = true)
    }

    fun selectTab(
        tab: AnimeViewTab,
        forceReload: Boolean = false,
        immediate: Boolean = true
    ) {
        hasInitialized = true
        if (!forceReload && _uiState.value.activeTab == tab && !_uiState.value.isLoadingItems) {
            return
        }
        if (!forceReload) {
            savedFocusedItemId = null
            savedFocusedItemIndex = 0
        }
        loadTab(tab, preferredBucketId = null, immediate = immediate)
    }

    fun selectBucket(bucket: MovieFilterBucket, immediate: Boolean = true) {
        if (_uiState.value.selectedBucketId == bucket.id && !_uiState.value.isLoadingItems) {
            return
        }
        savedFocusedItemId = null
        savedFocusedItemIndex = 0
        activeLoadJob?.cancel()

        val allCached = cachedAllAnimeMovies
        if (immediate && allCached != null) {
            _uiState.value = _uiState.value.copy(
                selectedBucketId = bucket.id,
                items = filterItemsByScraperIdsCsv(allCached, bucket.movieIdsCsv),
                isLoadingItems = false,
                hasError = false
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            selectedBucketId = bucket.id,
            isLoadingItems = allCached == null,
            hasError = false
        )
        activeLoadJob = viewModelScope.launch {
            if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
            val cachedNow = cachedAllAnimeMovies
            if (cachedNow != null) {
                _uiState.value = _uiState.value.copy(
                    items = filterItemsByScraperIdsCsv(cachedNow, bucket.movieIdsCsv),
                    isLoadingItems = false,
                    hasError = false
                )
                return@launch
            }
            val result = runCatching { movies.loadMoviesForBucket(bucket.movieIdsCsv, animeOnly = true) }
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

    private fun loadTab(
        tab: AnimeViewTab,
        preferredBucketId: Long?,
        immediate: Boolean
    ) {
        activeLoadJob?.cancel()
        val previous = _uiState.value
        if ((tab == AnimeViewTab.COLLECTIONS) != (previous.activeTab == AnimeViewTab.COLLECTIONS)) {
            _uiState.value = previous.copy(items = emptyList())
        }
        if (tab == AnimeViewTab.ALL_MOVIES || tab == AnimeViewTab.ALL_SHOWS || tab == AnimeViewTab.COLLECTIONS) {
            val cached = when (tab) {
                AnimeViewTab.ALL_MOVIES -> cachedAllAnimeMovies
                AnimeViewTab.ALL_SHOWS -> cachedAllAnimeShows
                else -> cachedAllAnimeCollections
            }
            if (cached != null && (immediate || tab == AnimeViewTab.COLLECTIONS)) {
                _uiState.value = _uiState.value.copy(
                    activeTab = tab,
                    buckets = emptyList(),
                    selectedBucketId = null,
                    items = cached,
                    isLoadingBuckets = false,
                    isLoadingItems = false,
                    hasError = false
                )
                return
            }
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                buckets = emptyList(),
                selectedBucketId = null,
                isLoadingBuckets = false,
                isLoadingItems = cached == null && _uiState.value.items.isEmpty(),
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
                val cachedNow = when (tab) {
                    AnimeViewTab.ALL_MOVIES -> cachedAllAnimeMovies
                    AnimeViewTab.ALL_SHOWS -> cachedAllAnimeShows
                    else -> cachedAllAnimeCollections
                }
                if (cachedNow != null) {
                    _uiState.value = _uiState.value.copy(
                        items = cachedNow,
                        isLoadingItems = false,
                        hasError = false
                    )
                    return@launch
                }
                val result = runCatching {
                    when (tab) {
                        AnimeViewTab.ALL_MOVIES -> movies.loadAllMovies(animeOnly = true) { initialBatch ->
                            _uiState.value = _uiState.value.copy(
                                items = initialBatch,
                                isLoadingItems = false,
                                hasError = false
                            )
                        }
                        AnimeViewTab.ALL_SHOWS -> shows.loadAllTvShows(animeOnly = true) { initialBatch ->
                            _uiState.value = _uiState.value.copy(
                                items = initialBatch,
                                isLoadingItems = false,
                                hasError = false
                            )
                        }
                        else -> movies.loadAllCollections(animeOnly = true)
                    }
                }
                _uiState.value = result.fold(
                    onSuccess = { items ->
                        when (tab) {
                            AnimeViewTab.ALL_MOVIES -> cachedAllAnimeMovies = items
                            AnimeViewTab.ALL_SHOWS -> cachedAllAnimeShows = items
                            else -> cachedAllAnimeCollections = items
                        }
                        _uiState.value.copy(items = items, isLoadingItems = false, hasError = false)
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        _uiState.value.copy(isLoadingItems = false, hasError = true)
                    }
                )
            }
        } else {
            val cachedBuckets = cachedBucketsByTab[tab]
            val allCached = cachedAllAnimeMovies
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
                    items = filtered,
                    isLoadingBuckets = false,
                    isLoadingItems = false,
                    hasError = false
                )
                return
            }

            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                isLoadingBuckets = cachedBuckets == null,
                isLoadingItems = cachedBuckets == null || allCached == null,
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
                val bucketsResult = cachedBuckets?.let { Result.success(it) }
                    ?: runCatching { movies.loadAnimeBuckets(tab) }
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
                            _uiState.value = _uiState.value.copy(items = emptyList(), isLoadingItems = false)
                        } else {
                            val cachedNow = cachedAllAnimeMovies
                            if (cachedNow != null) {
                                _uiState.value = _uiState.value.copy(
                                    items = filterItemsByScraperIdsCsv(cachedNow, chosen.movieIdsCsv),
                                    isLoadingItems = false,
                                    hasError = false
                                )
                            } else {
                                val itemsResult = runCatching { movies.loadMoviesForBucket(chosen.movieIdsCsv, animeOnly = true) }
                                _uiState.value = itemsResult.fold(
                                    onSuccess = { items ->
                                        _uiState.value.copy(items = items, isLoadingItems = false, hasError = false)
                                    },
                                    onFailure = {
                                        _uiState.value.copy(isLoadingItems = false, hasError = true)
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
                            isLoadingItems = false,
                            hasError = true
                        )
                    }
                )
            }
        }
    }
}
