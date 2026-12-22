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

import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.LibraryPaneUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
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

internal enum class LibraryContent { MOVIES, SHOWS, EPISODES, COLLECTIONS }

/**
 * Main-thread state for a single library. A tab either loads a whole grid (with optional
 * previews) or supplies buckets of local scraper IDs. Only complete direct grids are cached.
 * The activity-scoped owner keeps the selection and focus bookmark across details and Back.
 */
class LibraryPaneController<T> internal constructor(
    private val scope: CoroutineScope,
    initialTab: T,
    private val content: (T) -> LibraryContent,
    internal val isDirect: (T) -> Boolean,
    private val loadAll: suspend (T, ((List<HomeVideoItem>) -> Unit)?) -> List<HomeVideoItem>,
    private val loadBuckets: suspend (T) -> List<LibraryBucket>,
    private val loadBucket: suspend (T, String) -> List<HomeVideoItem>,
    internal val loadMovieHero: (suspend (HomeVideoItem) -> HomeVideoItem)? = null
) {
    private val state = MutableStateFlow(LibraryPaneUiState(activeTab = initialTab))
    val uiState = state.asStateFlow()
    private val grids = mutableMapOf<LibraryContent, List<HomeVideoItem>>()
    // Keep only the last total across invalidation. It never satisfies a grid request.
    private val confirmedCounts = mutableMapOf<T, Int>()
    private val buckets = mutableMapOf<T, List<LibraryBucket>>()
    private val episodes = mutableMapOf<Long, List<HomeVideoItem>>()
    private var request: Job? = null
    private var waitingForFocus = false
    private var visible = false
    private var stale = true

    var savedFocusedItemId: Long? = null
    var savedFocusedItemIndex = 0
    var savedFocusInGrid = false

    fun ensureLoaded() {
        visible = true
        if (stale) reload()
    }

    fun deactivate() {
        visible = false
        if (request?.isActive == true) {
            request?.cancel()
            stale = true
        }
    }

    /** Hidden panes retain their focus bookmark but must bypass every cache on return. */
    internal fun invalidate() {
        grids.clear()
        buckets.clear()
        episodes.clear()
        stale = true
        if (visible) reload()
    }

    fun retry() {
        if (state.value.hasError) invalidate()
    }

    private fun reload() = request(state.value.activeTab, state.value.selectedBucketId, immediate = true)

    fun selectTab(tab: T, immediate: Boolean = true) {
        visible = true
        val current = state.value
        if (tab == current.activeTab) {
            if (stale || (immediate && (current.hasError || waitingForFocus))) reload()
            return
        }
        request(tab, null, immediate)
    }

    fun selectBucket(bucket: LibraryBucket, immediate: Boolean = true) {
        val current = state.value
        if (bucket !in current.buckets || current.isLoadingBuckets) return
        if (bucket.id == current.selectedBucketId && !current.hasError && !(waitingForFocus && immediate)) return
        request(current.activeTab, bucket.id, immediate)
    }

    private fun request(tab: T, preferredId: Long?, immediate: Boolean) {
        request?.cancel()
        stale = false
        waitingForFocus = !immediate
        val previous = state.value
        val direct = isDirect(tab)
        val type = content(tab)
        val changed = tab != previous.activeTab || preferredId != previous.selectedBucketId
        if (changed) {
            savedFocusedItemId = null
            savedFocusedItemIndex = 0
            savedFocusInGrid = false
        }
        state.value = LibraryPaneUiState(
            activeTab = tab,
            items = if (changed) emptyList() else previous.items,
            confirmedItemCount = confirmedCounts[tab],
            buckets = buckets[tab] ?: if (changed) emptyList() else previous.buckets,
            selectedBucketId = preferredId,
            isLoadingBuckets = !direct && tab !in buckets
        )

        request = scope.launch {
            if (!immediate) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
            waitingForFocus = false
            // A blocking provider can finish after cancellation. Check before every publication,
            // including the provisional callback, caches and failures of superseded requests.
            try {
                val timing = if (LauncherPerfTracer.detailed) LauncherPerfTracer.GridLoad() else null
                val cached = direct && type in grids
                val items = if (direct) {
                    // A non-null callback triggers another SQL query. On refresh the existing
                    // grid stays mounted, including focus beyond the first page.
                    val preview: ((List<HomeVideoItem>) -> Unit)? = if (state.value.items.isEmpty()) {
                        { first ->
                            if (isActive) state.value = state.value.copy(items = first)
                        }
                    } else null
                    grids[type] ?: loadAll(tab, preview).also {
                        ensureActive()
                        grids[type] = it
                    }
                } else {
                    val options = buckets[tab] ?: loadBuckets(tab).also {
                        ensureActive()
                        buckets[tab] = it
                    }
                    val selected = options.firstOrNull { it.id == preferredId } ?: options.firstOrNull()
                    state.value = state.value.copy(
                        items = if (selected?.id == preferredId) state.value.items else emptyList(),
                        buckets = options, selectedBucketId = selected?.id, isLoadingBuckets = false
                    )
                    when {
                        selected == null -> emptyList()
                        type == LibraryContent.EPISODES -> episodes[selected.id]
                            ?: loadBucket(tab, selected.idsCsv).also {
                                ensureActive()
                                episodes[selected.id] = it
                            }
                        else -> grids[type]?.let { filterItemsByScraperIdsCsv(it, selected.idsCsv) }
                            ?.takeIf { it.size == selected.count }
                            ?: loadBucket(tab, selected.idsCsv)
                    }
                }
                ensureActive()
                if (direct) confirmedCounts[tab] = items.size
                state.value = state.value.copy(
                    items = items, isLoadingItems = false, confirmedItemCount = confirmedCounts[tab]
                )
                timing?.published(type.name, items.size, cached)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                state.value = state.value.copy(isLoadingBuckets = false, isLoadingItems = false, hasError = true)
            }
        }
    }
}
