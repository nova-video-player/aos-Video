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
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryPaneUiState
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TvShowsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TvShowsAndAnimesRepository(application)
    private val _uiState = MutableStateFlow(LibraryPaneUiState(activeTab = TvShowViewTab.ALL))
    val uiState: StateFlow<LibraryPaneUiState<TvShowViewTab>> = _uiState.asStateFlow()

    var savedFocusedItemId: Long? = null
    var savedFocusedItemIndex: Int = 0
    var savedFocusInGrid: Boolean = false

    private var activeLoadJob: Job? = null
    private var hasInitialized = false

    private var cachedAllShows: List<HomeVideoItem>? = null
    private val cachedBucketsByTab = HashMap<TvShowViewTab, List<MovieFilterBucket>>()
    private val cachedEpisodesByBucket = HashMap<Long, List<HomeVideoItem>>()

    fun ensureLoaded() {
        if (!hasInitialized) {
            hasInitialized = true
            selectTab(_uiState.value.activeTab, forceReload = true, immediate = true)
        }
    }

    fun refresh() {
        if (!hasInitialized) return
        cachedAllShows = null
        cachedBucketsByTab.clear()
        cachedEpisodesByBucket.clear()
        val state = _uiState.value
        loadTab(state.activeTab, preferredBucketId = state.selectedBucketId, immediate = true)
    }

    fun selectTab(
        tab: TvShowViewTab,
        forceReload: Boolean = false,
        immediate: Boolean = true
    ) {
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

        val currentTab = _uiState.value.activeTab
        val instantItems = resolveCachedBucketItems(currentTab, bucket)
        if (immediate && instantItems != null) {
            _uiState.value = _uiState.value.copy(
                selectedBucketId = bucket.id,
                items = instantItems,
                isLoadingItems = false,
                hasError = false
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            selectedBucketId = bucket.id,
            isLoadingItems = instantItems == null,
            hasError = false
        )
        activeLoadJob = viewModelScope.launch {
            if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
            val cachedNow = resolveCachedBucketItems(currentTab, bucket)
            if (cachedNow != null) {
                _uiState.value = _uiState.value.copy(
                    items = cachedNow,
                    isLoadingItems = false,
                    hasError = false
                )
                return@launch
            }
            val result = runCatching {
                if (currentTab == TvShowViewTab.EPISODES_BY_DATE) {
                    repository.loadEpisodesForBucket(bucket.movieIdsCsv)
                } else {
                    repository.loadTvShowsForBucket(bucket.movieIdsCsv)
                }
            }
            _uiState.value = result.fold(
                onSuccess = { items ->
                    if (currentTab == TvShowViewTab.EPISODES_BY_DATE) {
                        cachedEpisodesByBucket[bucket.id] = items
                    }
                    _uiState.value.copy(items = items, isLoadingItems = false, hasError = false)
                },
                onFailure = {
                    _uiState.value.copy(isLoadingItems = false, hasError = true)
                }
            )
        }
    }

    private fun resolveCachedBucketItems(
        tab: TvShowViewTab,
        bucket: MovieFilterBucket
    ): List<HomeVideoItem>? {
        if (tab == TvShowViewTab.EPISODES_BY_DATE) {
            return cachedEpisodesByBucket[bucket.id]
        }
        val shows = cachedAllShows ?: return null
        return filterItemsByScraperIdsCsv(shows, bucket.movieIdsCsv)
    }

    private fun loadTab(
        tab: TvShowViewTab,
        preferredBucketId: Long?,
        immediate: Boolean
    ) {
        activeLoadJob?.cancel()
        if (tab == TvShowViewTab.ALL) {
            val allCached = cachedAllShows
            if (immediate && allCached != null) {
                _uiState.value = _uiState.value.copy(
                    activeTab = tab,
                    buckets = emptyList(),
                    selectedBucketId = null,
                    items = allCached,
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
                isLoadingItems = allCached == null && _uiState.value.items.isEmpty(),
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
                val cachedNow = cachedAllShows
                if (cachedNow != null) {
                    _uiState.value = _uiState.value.copy(
                        items = cachedNow,
                        isLoadingItems = false,
                        hasError = false
                    )
                    return@launch
                }
                val result = runCatching {
                    repository.loadAllTvShowsTwoPhase { initialBatch ->
                        _uiState.value = _uiState.value.copy(
                            items = initialBatch,
                            isLoadingItems = false,
                            hasError = false
                        )
                    }
                }
                _uiState.value = result.fold(
                    onSuccess = { items ->
                        cachedAllShows = items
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
            _uiState.value = _uiState.value.copy(
                activeTab = tab,
                isLoadingBuckets = cachedBuckets == null,
                isLoadingItems = true,
                hasError = false
            )
            activeLoadJob = viewModelScope.launch {
                if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
                val bucketsResult = cachedBuckets?.let { Result.success(it) }
                    ?: runCatching { repository.loadTvShowBuckets(tab) }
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
                            val cachedItems = resolveCachedBucketItems(tab, chosen)
                            if (cachedItems != null) {
                                _uiState.value = _uiState.value.copy(
                                    items = cachedItems,
                                    isLoadingItems = false,
                                    hasError = false
                                )
                            } else {
                                val itemsResult = runCatching {
                                    if (tab == TvShowViewTab.EPISODES_BY_DATE) {
                                        repository.loadEpisodesForBucket(chosen.movieIdsCsv)
                                    } else {
                                        repository.loadTvShowsForBucket(chosen.movieIdsCsv)
                                    }
                                }
                                _uiState.value = itemsResult.fold(
                                    onSuccess = { items ->
                                        if (tab == TvShowViewTab.EPISODES_BY_DATE) {
                                            cachedEpisodesByBucket[chosen.id] = items
                                        }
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
