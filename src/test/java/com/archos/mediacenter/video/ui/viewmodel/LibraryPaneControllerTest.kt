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
import com.archos.mediacenter.video.ui.model.EpisodePeriod
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.LibrarySort
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
    fun allMoviesSortKeepsTheBaseGridAndBucketOrder() = runBlocking {
        val movies = listOf(
            film.copy(id = 1, scraperId = 41, title = "The Artist", rating = 9f, year = 2021, dateAdded = 7),
            film.copy(id = 2, scraperId = 42, title = "Dune", rating = 8f, year = 2021, dateAdded = 9, durationMs = 100),
            film.copy(id = 3, scraperId = 43, title = "Z", rating = 8f, year = 0, dateAdded = 2, durationMs = 80)
        )
        var loads = 0
        var dateQueries = 0
        val saved = mutableListOf<LibrarySort>()
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL, content = { LibraryContent.MOVIES },
            isDirect = { it == MovieViewTab.ALL },
            loadAll = { _, _ -> loads++; movies },
            loadBuckets = { _, _ -> listOf(LibraryBucket(1, "2021", "41,42", 2)) },
            loadBucket = { _, _ -> error("Expected the canonical grid") },
            gridOrder = LibraryGridOrder({ null }, { _, choice -> saved.add(choice) }) {
                dateQueries++
                mapOf(41L to 20210504, 42L to 20211002)
            }
        )
        suspend fun expect(order: LibrarySort, vararg ids: Long) {
            pane.selectSort(order)
            val state = withTimeout(3000) { pane.uiState.first { it.appliedSort == order && !it.isLoadingItems } }
            assertEquals(3, state.confirmedItemCount)
            assertEquals(ids.toList(), state.items.map { it.id })
            assertTrue(state.items.all { it === movies[it.id.toInt() - 1] })
        }
        pane.ensureLoaded()
        expect(LibrarySort.TITLE_ASC, 1, 2, 3)
        pane.savedFocusedItemId = 2
        expect(LibrarySort.TITLE_DESC, 3, 2, 1)
        expect(LibrarySort.TITLE_DESC, 3, 2, 1)
        assertEquals(listOf(LibrarySort.TITLE_DESC), saved)
        assertEquals(2L, pane.savedFocusedItemId)
        expect(LibrarySort.ADDED, 2, 1, 3)
        expect(LibrarySort.DURATION, 3, 2, 1)
        expect(LibrarySort.RATING, 1, 2, 3)
        assertEquals(0, dateQueries)
        expect(LibrarySort.RELEASE_ASC, 1, 2, 3)
        expect(LibrarySort.RELEASE_DESC, 2, 1, 3)
        pane.selectTab(MovieViewTab.BY_YEAR)
        yield()
        assertEquals(listOf(1L, 2L), pane.uiState.value.items.map { it.id })
        assertEquals(LibrarySort.TITLE_ASC, pane.sortFor(MovieViewTab.BY_YEAR))
        pane.selectTab(MovieViewTab.ALL)
        expect(LibrarySort.RELEASE_DESC, 2, 1, 3)
        assertEquals(1, loads)
        assertEquals(1, dateQueries)
        pane.invalidate()
        expect(LibrarySort.RELEASE_DESC, 2, 1, 3)
        assertEquals(2, loads)
        assertEquals(2, dateQueries)
        expect(LibrarySort.TITLE_ASC, 1, 2, 3)
        assertTrue(pane.uiState.value.items === movies)
    }

    @Test
    fun changingOrderKeepsTheSelectedBucketWithoutAnotherQuery() = runBlocking {
        val buckets = listOf(year, LibraryBucket(2026, "2026", "11,12", 2))
        val first = film.copy(id = 1, title = "A")
        val last = film.copy(id = 2, title = "B")
        var queries = 0
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL, content = { LibraryContent.MOVIES },
            isDirect = { it == MovieViewTab.ALL }, loadAll = { _, _ -> error("No full scan") },
            loadBuckets = { _, _ -> buckets }, loadBucket = { _, ids ->
                queries++
                if (ids == "41") listOf(film) else listOf(first, last)
            },
            gridOrder = LibraryGridOrder({ null }, { _, _ -> })
        )
        pane.selectTab(MovieViewTab.BY_YEAR)
        yield()
        pane.selectBucket(buckets.last())
        yield()
        pane.savedFocusedItemId = first.id
        pane.selectSort(LibrarySort.TITLE_DESC)
        val result = withTimeout(3000) { pane.uiState.first { it.appliedSort == LibrarySort.TITLE_DESC } }
        assertEquals(2026L, result.selectedBucketId)
        assertEquals(listOf(last, first), result.items)
        assertTrue(pane.savedFocusInGrid)
        assertEquals(first.id, pane.savedFocusedItemId)
        assertEquals(2, queries)
        pane.selectSort(LibrarySort.TITLE_ASC)
        yield()
        assertEquals(listOf(first, last), pane.uiState.value.items)
        assertEquals(2, queries)
        pane.selectBucket(year)
        yield()
        assertEquals(listOf(film), pane.uiState.value.items)
        assertEquals(3, queries)
    }

    @Test
    fun seriesAndSagasUseTheirOwnKeysAndRejectIncompatibleOrders() = runBlocking {
        val a = film.copy(id = 1, title = "Alpha", premiereMs = 501, itemCount = 1, lastYear = 2025)
        val b = film.copy(id = 2, title = "Beta", premiereMs = 401, itemCount = 3, year = 1980, lastYear = 1999)
        val unknown = film.copy(id = 3, title = "Other", year = 0)
        val source = listOf(a, b, unknown)
        val order = LibraryGridOrder<LibraryContent>({ LibrarySort.RELEASE_ASC }, { _, _ -> })
        suspend fun check(type: LibraryContent, choice: LibrarySort, expected: List<HomeVideoItem>) {
            assertTrue(choice in type.choices)
            order.select(type, choice)
            assertEquals(expected, order.apply(type, type, true, source))
        }
        val shows = LibraryContent.SHOWS
        val sagas = LibraryContent.COLLECTIONS
        assertEquals(LibrarySort.TITLE_ASC, order.current(shows, shows))
        check(shows, LibrarySort.PREMIERE_ASC, listOf(b, a, unknown))
        check(shows, LibrarySort.PREMIERE_DESC, source)
        check(shows, LibrarySort.EPISODE_COUNT, listOf(b, a, unknown))
        check(sagas, LibrarySort.MOVIE_COUNT, listOf(b, a, unknown))
        check(sagas, LibrarySort.FIRST_YEAR, listOf(b, a, unknown))
        check(sagas, LibrarySort.LAST_YEAR, source)
        assertEquals(LibrarySort.EPISODE_COUNT, order.current(shows, shows))
    }

    @Test
    fun groupedMenusOmitOnlyTheGroupingCriterion() {
        val movies = LibraryContent.MOVIES
        val shows = LibraryContent.SHOWS
        val dates = setOf(LibrarySort.RELEASE_ASC, LibrarySort.RELEASE_DESC)
        val titles = setOf(LibrarySort.TITLE_ASC, LibrarySort.TITLE_DESC)
        assertEquals(movies.choices - dates, movies.choicesFor(MovieViewTab.BY_YEAR))
        assertEquals(movies.choices - dates, movies.choicesFor(AnimeViewTab.BY_YEAR))
        assertEquals(movies.choices - LibrarySort.RATING, movies.choicesFor(MovieViewTab.BY_RATING))
        assertEquals(shows.choices - LibrarySort.RATING, shows.choicesFor(TvShowViewTab.BY_RATING))
        assertEquals(listOf(LibrarySort.DEFAULT) + (movies.choices - titles), movies.choicesFor(MovieViewTab.BY_ALPHA))
        assertEquals(listOf(LibrarySort.DEFAULT) + (shows.choices - titles), shows.choicesFor(TvShowViewTab.BY_ALPHA))
        assertTrue(LibraryContent.EPISODES.choicesFor(TvShowViewTab.EPISODES_BY_DATE).isEmpty())
        assertEquals(movies.choices, movies.choicesFor(MovieViewTab.BY_GENRE))
        assertEquals(movies.choices, movies.choicesFor(AnimeViewTab.BY_GENRE))
        assertEquals(shows.choices, shows.choicesFor(TvShowViewTab.BY_GENRE))
    }

    @Test
    fun unavailableSavedSortFallsBackAndDefaultRestoresTheSameAlphabeticalGroup() = runBlocking {
        val source = listOf(film, film.copy(id = 14, title = "Dune Part Two", rating = 9f))
        val saved = mutableListOf<LibrarySort>()
        var queries = 0
        val pane = LibraryPaneController(
            this, MovieViewTab.BY_ALPHA, content = { LibraryContent.MOVIES }, isDirect = { false },
            loadAll = { _, _ -> error("No full scan") },
            loadBuckets = { _, _ -> listOf(LibraryBucket(1, "D", "41,42", 2)) },
            loadBucket = { _, _ -> queries++; source },
            gridOrder = LibraryGridOrder({ tab ->
                when (tab) {
                    MovieViewTab.BY_ALPHA -> LibrarySort.TITLE_DESC
                    MovieViewTab.BY_RATING -> LibrarySort.RATING
                    else -> LibrarySort.RELEASE_ASC
                }
            }, { _, choice -> saved.add(choice) }) { error("No date query") }
        )
        suspend fun items(order: LibrarySort) = withTimeout(3000) {
            pane.uiState.first { it.appliedSort == order && !it.isLoadingItems }.items
        }
        assertEquals(LibrarySort.TITLE_ASC, pane.sortFor(MovieViewTab.BY_YEAR))
        assertEquals(LibrarySort.TITLE_ASC, pane.sortFor(MovieViewTab.BY_RATING))
        assertEquals(LibrarySort.RELEASE_ASC, pane.sortFor(MovieViewTab.BY_GENRE))
        pane.ensureLoaded()
        assertTrue(items(LibrarySort.DEFAULT) === source)
        pane.selectSort(LibrarySort.TITLE_DESC)
        assertTrue(saved.isEmpty())
        pane.selectSort(LibrarySort.RATING)
        assertEquals(source.reversed(), items(LibrarySort.RATING))
        pane.selectSort(LibrarySort.DEFAULT)
        assertTrue(items(LibrarySort.DEFAULT) === source)
        assertEquals(listOf(LibrarySort.RATING, LibrarySort.DEFAULT), saved)
        assertEquals(1, queries)
    }

    @Test
    fun savedSeriesSortSkipsTitlePreviewAndRefreshesTheDerivedGrid() = runBlocking {
        var loads = 0
        val pane = LibraryPaneController(
            this, TvShowViewTab.ALL, content = { LibraryContent.SHOWS }, isDirect = { true },
            loadAll = { _, preview ->
                assertNull(preview)
                loads++
                listOf(film.copy(id = 1, itemCount = loads), film.copy(id = 2, itemCount = 2))
            },
            loadBuckets = { _, _ -> emptyList() }, loadBucket = { _, _ -> emptyList() },
            gridOrder = LibraryGridOrder({ LibrarySort.EPISODE_COUNT }, { _, _ -> error("Unexpected save") })
        )
        suspend fun firstShow() = withTimeout(3000) { pane.uiState.first { !it.isLoadingItems }.items.first().id }
        pane.ensureLoaded()
        assertEquals(2L, firstShow())
        pane.selectSort(LibrarySort.DURATION)
        assertEquals(LibrarySort.EPISODE_COUNT, pane.sortFor(TvShowViewTab.ALL))
        pane.invalidate()
        assertEquals(1L, firstShow())
        assertEquals(2, loads)
    }

    @Test
    fun changingSortDuringAnInitialLoadUsesTheLatestChoiceWithoutRestarting() = runBlocking {
        var loads = 0
        val gate = CompletableDeferred<Unit>()
        val pane = LibraryPaneController(
            this, MovieViewTab.ALL, content = { LibraryContent.MOVIES }, isDirect = { true },
            loadAll = { _, _ -> loads++; gate.await(); listOf(film, film.copy(id = 2)) },
            loadBuckets = { _, _ -> emptyList() }, loadBucket = { _, _ -> emptyList() },
            gridOrder = LibraryGridOrder({ null }, { _, _ -> }) { error("Superseded choice") }
        )
        pane.ensureLoaded()
        yield()
        pane.selectSort(LibrarySort.RELEASE_ASC)
        pane.selectSort(LibrarySort.TITLE_DESC)
        gate.complete(Unit)
        val state = withTimeout(3000) { pane.uiState.first { !it.isLoadingItems } }
        assertEquals(2L, state.items.first().id)
        assertEquals(1, loads)
    }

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
            loadBuckets = { _, _ -> error("Direct grid") },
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
            loadBuckets = { _, _ -> error("Direct grid") },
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
            loadBuckets = { _, _ -> error("Direct grid") },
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
            loadBuckets = { _, _ -> error("Direct grid") },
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
            loadBuckets = { tab, _ ->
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
            loadBuckets = { _, _ -> loads++; listOf(year, year.copy(id = 2021, label = "2021")) },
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
            loadBuckets = { _, _ -> error("Direct grid") },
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
    fun changingEpisodePeriodReplacesOnlyTheDateGroupsEvenWhenBroadcastIdsMatch() = runBlocking {
        var allLoads = 0
        val loads = mutableListOf<EpisodePeriod>()
        val saved = mutableListOf<EpisodePeriod>()
        val episodes = TvShowViewTab.EPISODES_BY_DATE
        val pane = LibraryPaneController(
            this, TvShowViewTab.ALL,
            content = { if (it == episodes) LibraryContent.EPISODES else LibraryContent.SHOWS },
            isDirect = { it == TvShowViewTab.ALL },
            loadAll = { _, _ -> allLoads++; listOf(film.copy(isTvShow = true)) },
            loadBuckets = { _, mode ->
                loads.add(mode)
                val count = if (mode == EpisodePeriod.MONTH) 2 else 3
                listOf(LibraryBucket(100, mode.name, (1..count).joinToString(","), count))
            },
            loadBucket = { _, ids -> ids.split(',').map { film.copy(id = it.toLong()) } },
            initialEpisodePeriod = EpisodePeriod.MONTH,
            saveEpisodePeriod = { saved.add(it) },
            gridOrder = LibraryGridOrder({ LibrarySort.TITLE_DESC }, { _, _ -> error("No episode sorting") })
        )
        pane.ensureLoaded()
        yield()
        pane.selectEpisodePeriod(EpisodePeriod.WEEK)
        pane.selectTab(episodes)
        yield()
        assertNull(pane.sortFor(episodes))
        pane.selectSort(LibrarySort.TITLE_DESC)
        assertEquals(listOf(1L, 2L), pane.uiState.value.items.map { it.id })
        pane.savedFocusedItemId = 2L
        pane.savedFocusInGrid = true
        pane.selectEpisodePeriod(EpisodePeriod.YEAR)
        yield()
        assertEquals(100L, pane.uiState.value.selectedBucketId)
        assertEquals("YEAR", pane.uiState.value.selectedBucket?.label)
        assertEquals(listOf(1L, 2L, 3L), pane.uiState.value.items.map { it.id })
        assertNull(pane.savedFocusedItemId)
        assertFalse(pane.savedFocusInGrid)
        pane.selectEpisodePeriod(EpisodePeriod.YEAR)
        pane.selectTab(TvShowViewTab.ALL)
        yield()
        pane.selectTab(episodes)
        yield()
        assertEquals(EpisodePeriod.YEAR, pane.uiState.value.episodePeriod)
        assertEquals(1, allLoads)
        assertEquals(listOf(EpisodePeriod.MONTH, EpisodePeriod.YEAR), loads)
        assertEquals(listOf(EpisodePeriod.YEAR), saved)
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
            loadBuckets = { _, _ -> listOf(year) },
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
