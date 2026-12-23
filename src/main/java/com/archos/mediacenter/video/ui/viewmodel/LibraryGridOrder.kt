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
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibrarySort
import com.archos.mediacenter.video.ui.model.LibrarySort.*
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The first choice restores repository order. Episode tabs choose a period instead of sorting. */
internal enum class LibraryContent(val choices: List<LibrarySort>) {
    MOVIES(listOf(TITLE_ASC, TITLE_DESC, ADDED, RELEASE_DESC, RELEASE_ASC, RATING, DURATION)),
    SHOWS(listOf(TITLE_ASC, TITLE_DESC, ADDED, PREMIERE_DESC, PREMIERE_ASC, RATING, EPISODE_COUNT)),
    EPISODES(emptyList()),
    COLLECTIONS(listOf(TITLE_ASC, TITLE_DESC, LAST_YEAR, FIRST_YEAR, MOVIE_COUNT));

    // The menu, preference validation and selection handler must agree on the available orders.
    fun choicesFor(tab: Any?): List<LibrarySort> = when (tab) {
        MovieViewTab.BY_ALPHA, TvShowViewTab.BY_ALPHA ->
            listOf(DEFAULT) + choices.filterNot { it == TITLE_ASC || it == TITLE_DESC }
        MovieViewTab.BY_YEAR, AnimeViewTab.BY_YEAR ->
            choices.filterNot { it == RELEASE_ASC || it == RELEASE_DESC }
        MovieViewTab.BY_RATING, TvShowViewTab.BY_RATING -> choices - RATING
        else -> choices
    }
}

/** Main-scope owner. Keep one derived list per direct grid, never one per year, letter or genre. */
internal class LibraryGridOrder<T>(
    private val read: (T) -> LibrarySort?,
    private val save: (T, LibrarySort) -> Unit,
    private val loadDates: suspend () -> Map<Long, Int> = { emptyMap() }
) {
    private val selections = mutableMapOf<T, LibrarySort>()
    private val ordered = mutableMapOf<T, List<HomeVideoItem>>()
    private var dates: Map<Long, Int>? = null

    fun invalidate() {
        ordered.clear()
        dates = null
    }

    fun current(tab: T, type: LibraryContent): LibrarySort? {
        if (type.choices.isEmpty()) return null
        return selections.getOrPut(tab) {
            val choices = type.choicesFor(tab)
            read(tab)?.takeIf { it in choices } ?: choices.first()
        }
    }

    fun select(tab: T, order: LibrarySort) {
        selections[tab] = order
        ordered.remove(tab)
        save(tab, order)
    }

    suspend fun apply(
        tab: T, type: LibraryContent, direct: Boolean, source: List<HomeVideoItem>
    ): List<HomeVideoItem> {
        val order = current(tab, type) ?: return source
        if (order == DEFAULT || order == type.choices.first() || source.size < 2) return source
        if (direct) ordered[tab]?.let { return it }
        if (order == RELEASE_ASC || order == RELEASE_DESC) {
            if (dates == null) {
                val loaded = loadDates()
                currentCoroutineContext().ensureActive()
                dates = loaded
            }
        }
        val release = dates.orEmpty()
        val result = withContext(Dispatchers.Default) {
            // Stable ties retain the original localized SQL order.
            fun sorted() = when (order) {
                TITLE_ASC, DEFAULT -> source
                TITLE_DESC -> source.reversed()
                ADDED -> source.sortedWith { a, b -> b.dateAdded.compareTo(a.dateAdded) }
                RATING -> source.sortedWith { a, b -> b.rating.compareTo(a.rating) }
                DURATION -> source.sortedBy { it.durationMs.takeIf { ms -> ms > 0 } ?: Int.MAX_VALUE }
                RELEASE_ASC -> source.sortedBy { release[it.scraperId] ?: fallbackDate(it, Int.MAX_VALUE) }
                RELEASE_DESC -> source.sortedByDescending { release[it.scraperId] ?: fallbackDate(it, 0) }
                PREMIERE_ASC -> source.sortedBy { it.premiereMs ?: Long.MAX_VALUE }
                PREMIERE_DESC -> source.sortedByDescending { it.premiereMs ?: Long.MIN_VALUE }
                MOVIE_COUNT, EPISODE_COUNT -> source.sortedByDescending { it.itemCount }
                LAST_YEAR -> source.sortedByDescending { it.lastYear }
                FIRST_YEAR -> source.sortedBy { if (it.year > 0) it.year else Int.MAX_VALUE }
            }
            if (LauncherPerfTracer.detailed) LauncherPerfTracer.trace("Nova.sort.grid") { sorted() }
            else sorted()
        }
        currentCoroutineContext().ensureActive()
        if (direct) ordered[tab] = result
        return result
    }

    private fun fallbackDate(item: HomeVideoItem, unknown: Int) =
        if (item.year > 0) item.year * 10000 else unknown
}
