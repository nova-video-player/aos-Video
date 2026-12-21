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

import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPaneControllerTest {
    private val year = LibraryBucket(1984, "1984", "41", 1)
    private val film = HomeVideoItem(13, "Dune", "", "", 1984, 0f, null, null, 0f, false, null, scraperId = 41)

    @Test
    fun moviePreviewsAreBrowsableButOnlyTheCompleteGridSetsTheCount() = runBlocking {
        val movies = List(1724) { film.copy(id = it + 1L) }
        val nextBatch = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var loads = 0
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL,
            content = { LibraryContent.MOVIES },
            isDirect = { true },
            loadAll = { _, preview ->
                loads++
                checkNotNull(preview)(movies.take(19))
                nextBatch.await()
                preview(movies.take(110))
                finish.await()
                movies
            },
            loadBuckets = { error("Direct grid") },
            loadBucket = { _, _ -> error("Direct grid") }
        )
        pane.ensureLoaded()
        yield()
        assertEquals(19, pane.uiState.value.items.size)
        assertTrue(pane.uiState.value.isLoadingItems)
        assertNull(pane.uiState.value.confirmedItemCount)
        pane.ensureLoaded()
        nextBatch.complete(Unit)
        yield()
        assertEquals(110, pane.uiState.value.items.size)
        assertTrue(pane.uiState.value.isLoadingItems)
        assertNull(pane.uiState.value.confirmedItemCount)
        finish.complete(Unit)
        yield()
        assertEquals(1, loads)
        assertFalse(pane.uiState.value.isLoadingItems)
        assertEquals(1724, pane.uiState.value.confirmedItemCount)
    }

    @Test
    fun animeTabsKeepSeparateCountsDuringReloadAfterInvalidation() = runBlocking {
        val movies = listOf(film, film.copy(id = 14), film.copy(id = 15))
        val finish = CompletableDeferred<Unit>()
        var refreshing = false
        val pane = LibraryPaneController(
            this, AnimeViewTab.ALL_MOVIES,
            content = { if (it == AnimeViewTab.ALL_SHOWS) LibraryContent.SHOWS else LibraryContent.MOVIES },
            isDirect = { true },
            loadAll = { tab, preview ->
                when {
                    tab == AnimeViewTab.ALL_SHOWS -> listOf(film.copy(isTvShow = true))
                    !refreshing -> movies
                    else -> {
                        checkNotNull(preview)(movies.take(1))
                        finish.await()
                        movies.take(2)
                    }
                }
            },
            loadBuckets = { error("Direct grid") },
            loadBucket = { _, _ -> error("Direct grid") }
        )
        pane.ensureLoaded()
        yield()
        assertEquals(3, pane.uiState.value.confirmedItemCount)
        pane.selectTab(AnimeViewTab.ALL_SHOWS)
        assertNull(pane.uiState.value.confirmedItemCount)
        yield()
        assertEquals(1, pane.uiState.value.confirmedItemCount)
        refreshing = true
        pane.invalidate()
        yield()
        pane.selectTab(AnimeViewTab.ALL_MOVIES)
        assertEquals(3, pane.uiState.value.confirmedItemCount)
        yield()
        assertEquals(1, pane.uiState.value.items.size)
        assertEquals(3, pane.uiState.value.confirmedItemCount)
        finish.complete(Unit)
        yield()
        assertEquals(2, pane.uiState.value.confirmedItemCount)
    }

    @Test
    fun onlyRequestAPreviewWhenThereIsNoGridToKeep() = runBlocking {
        val requested = mutableListOf<Boolean>()
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL,
            content = { LibraryContent.MOVIES },
            isDirect = { true },
            loadAll = { _, preview ->
                requested.add(preview != null)
                listOf(film)
            },
            loadBuckets = { error("Direct grid") },
            loadBucket = { _, _ -> error("Direct grid") }
        )
        pane.ensureLoaded()
        yield()
        pane.invalidate()
        yield()
        assertEquals(listOf(true, false), requested)
        assertEquals(listOf(film), pane.uiState.value.items)
    }

    @Test
    fun retryRetainsVisiblePostersUntilAValidEmptyResult() = runBlocking {
        var attempts = 0
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL,
            content = { LibraryContent.MOVIES },
            isDirect = { true },
            loadAll = { _, _ ->
                when (++attempts) {
                    1, 3 -> error("No cursor")
                    2 -> listOf(film)
                    else -> emptyList()
                }
            },
            loadBuckets = { error("Direct grid") },
            loadBucket = { _, _ -> error("Direct grid") }
        )
        pane.ensureLoaded()
        yield()
        assertTrue(pane.uiState.value.hasError)
        assertFalse(pane.uiState.value.isLoadingItems)
        pane.retry()
        yield()
        assertEquals(listOf(film), pane.uiState.value.items)
        assertFalse(pane.uiState.value.hasError)
        pane.savedFocusedItemId = film.id
        pane.invalidate()
        assertEquals(1, pane.uiState.value.confirmedItemCount)
        yield()
        assertTrue(pane.uiState.value.hasError)
        assertEquals(1, pane.uiState.value.confirmedItemCount)
        assertEquals(listOf(film), pane.uiState.value.items)
        assertEquals(film.id, pane.savedFocusedItemId)
        pane.retry()
        yield()
        assertFalse(pane.uiState.value.hasError)
        assertTrue(pane.uiState.value.items.isEmpty())
        assertEquals(0, pane.uiState.value.confirmedItemCount)
    }

    @Test
    fun lateProviderFailureCannotClearNewTab() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL,
            content = { LibraryContent.MOVIES },
            isDirect = { it == MovieViewTab.ALL },
            loadAll = { _, _ -> emptyList() },
            loadBuckets = { tab ->
                if (tab == MovieViewTab.BY_GENRE) {
                    withContext(NonCancellable) {
                        release.await()
                        error("Provider failed after cancellation")
                    }
                }
                listOf(year)
            },
            loadBucket = { _, _ -> listOf(film) }
        )
        pane.selectTab(MovieViewTab.BY_GENRE)
        yield()
        pane.selectTab(MovieViewTab.BY_YEAR)
        yield()
        val finished = pane.uiState.value
        assertEquals(year, finished.selectedBucket)
        assertEquals(listOf(film), finished.items)
        assertFalse(finished.hasError)
        release.complete(Unit)
        yield()
        assertEquals(finished, pane.uiState.value)
    }

    @Test
    fun clickBypassesFocusDelayAndInvalidationKeepsOnlyTheBookmark() = runBlocking {
        var loads = 0
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL,
            content = { LibraryContent.MOVIES },
            isDirect = { it == MovieViewTab.ALL },
            loadAll = { _, _ -> listOf(film) },
            loadBuckets = { loads++; listOf(year, year.copy(id = 2021, label = "2021")) },
            loadBucket = { _, _ -> listOf(film) }
        )
        pane.ensureLoaded()
        yield()
        pane.selectTab(MovieViewTab.BY_YEAR, immediate = false)
        yield()
        assertEquals(0, loads)
        pane.selectTab(MovieViewTab.BY_YEAR)
        yield()
        assertEquals(1, loads)
        pane.selectBucket(pane.uiState.value.buckets.last())
        yield()
        pane.savedFocusedItemId = 13
        pane.deactivate()
        pane.invalidate()
        yield()
        assertEquals(1, loads)
        pane.ensureLoaded()
        yield()
        assertEquals(2, loads)
        assertEquals(2021L, pane.uiState.value.selectedBucketId)
        assertEquals(13L, pane.savedFocusedItemId)
    }

    @Test
    fun cancelledPreviewAndFinalResultCannotReplaceDirectSagaGridOrFillCache() = runBlocking {
        val release = CompletableDeferred<Unit>()
        var attempts = 0
        val saga = film.copy(isCollection = true)
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL,
            content = { if (it == MovieViewTab.ALL) LibraryContent.MOVIES else LibraryContent.COLLECTIONS },
            isDirect = { true },
            loadAll = { tab, preview ->
                if (tab == MovieViewTab.COLLECTIONS) listOf(saga) else {
                    attempts++
                    checkNotNull(preview)(listOf(film))
                    withContext(NonCancellable) {
                        release.await()
                        preview(emptyList())
                        listOf(film, film.copy(id = 14))
                    }
                }
            },
            loadBuckets = { error("Direct grid") },
            loadBucket = { _, _ -> error("Direct grid") }
        )
        pane.ensureLoaded()
        yield()
        assertEquals(listOf(film), pane.uiState.value.items)
        pane.savedFocusedItemId = film.id
        pane.selectTab(MovieViewTab.COLLECTIONS)
        assertTrue(pane.uiState.value.items.isEmpty())
        yield()
        release.complete(Unit)
        yield()
        assertEquals(null, pane.savedFocusedItemId)
        assertEquals(listOf(saga), pane.uiState.value.items)
        assertEquals(1, pane.uiState.value.confirmedItemCount)
        pane.selectTab(MovieViewTab.ALL)
        assertNull(pane.uiState.value.confirmedItemCount)
        yield()
        assertEquals(2, attempts)
        assertEquals(2, pane.uiState.value.items.size)
    }

    @Test
    fun dateBucketsUseEpisodeIdsEvenWhenShowIdsOverlap() = runBlocking {
        var queries = 0
        val episode = film.copy(id = 14)
        val pane = LibraryPaneController(
            this, TvShowViewTab.ALL,
            content = { if (it == TvShowViewTab.ALL) LibraryContent.SHOWS else LibraryContent.EPISODES },
            isDirect = { it == TvShowViewTab.ALL },
            loadAll = { _, _ -> listOf(film.copy(isTvShow = true)) },
            loadBuckets = { listOf(year) },
            loadBucket = { _, _ -> queries++; listOf(episode) }
        )
        repeat(2) {
            pane.selectTab(TvShowViewTab.ALL)
            yield()
            assertEquals(1, pane.uiState.value.confirmedItemCount)
            pane.selectTab(TvShowViewTab.EPISODES_BY_DATE)
            yield()
            assertEquals(listOf(episode), pane.uiState.value.items)
            assertNull(pane.uiState.value.confirmedItemCount)
        }
        assertEquals(1, queries)
    }
}
