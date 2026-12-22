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
package com.archos.mediacenter.video.ui.data

import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.RowLoadStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRepositoryTest {

    private fun fakeItem(id: Long, title: String): HomeVideoItem {
        return HomeVideoItem(
            id = id,
            title = title,
            subtitle = "2026",
            plot = "Plot for $title",
            year = 2026,
            rating = 8.0f,
            posterModel = null,
            backdropModel = null,
            progressFraction = 0f,
            isWatched = false,
            resolutionBadge = "1080p"
        )
    }

    @Test
    fun watchingUpNextGuardBlocksStoredTrueFalseAndMissingPrefs() = runBlocking {
        for (storedPref in listOf(false, true)) {
            assertFalse(
                "Guard must disable Watching Up Next when feature guard is off (pref=$storedPref)",
                isWatchingUpNextEnabled(prefEnabled = storedPref, featureGuardEnabled = false)
            )
            var watchingQueryCalled = false
            val emissions = streamHomeRows(
                previousState = HomeUiState(),
                prefs = HomePrefSnapshot(
                    showWatchingUpNextPref = storedPref,
                    showLastAdded = true,
                    showLastPlayed = false,
                    isSmartRecentlyRows = false,
                    showAnimesRow = true,
                    isPrivateMode = false
                ),
                featureWatchingUpNext = false,
                loadWatchingUpNext = {
                    watchingQueryCalled = true
                    listOf(fakeItem(1L, "ShouldNotRun"))
                },
                loadLastAdded = { listOf(fakeItem(2L, "RecentMovie")) },
                loadLastPlayed = { emptyList() },
                loadNonScrapedCount = { 0 }
            ).toList()

            assertFalse("Watching Up Next loader must not execute while guard is off", watchingQueryCalled)
            val finalState = emissions.last()
            assertFalse(finalState.showWatchingUpNext)
            assertTrue(finalState.watchingUpNext.isEmpty())
            assertEquals(1, finalState.lastAdded.size)
        }
    }

    @Test
    fun filesCountWaitsForBothRowsWhileTheFirstRowIsAlreadyVisible() = runBlocking {
        val releaseAdded = CompletableDeferred<Unit>()
        val playedVisible = CompletableDeferred<Unit>()
        var countStarted = false
        val collector = launch {
            streamHomeRows(
                previousState = HomeUiState(),
                prefs = HomePrefSnapshot(false, true, true, true, true, false),
                loadWatchingUpNext = { emptyList() },
                loadLastAdded = { releaseAdded.await(); emptyList() },
                loadLastPlayed = { listOf(fakeItem(1, "Played")) },
                loadNonScrapedCount = { countStarted = true; 1 }
            ).collect { if (it.lastPlayed.isNotEmpty()) playedVisible.complete(Unit) }
        }
        withTimeout(5_000) { playedVisible.await() }
        assertFalse(countStarted)
        releaseAdded.complete(Unit)
        collector.join()
        assertTrue(countStarted)
    }

    @Test
    fun slowNonScrapedCountAndFailedRowDoNotBlockHealthyVideoRow() = runBlocking {
        val delayedCount = CompletableDeferred<Int>()
        val lastAddedReady = CompletableDeferred<Unit>()
        val emissions = mutableListOf<HomeUiState>()
        val expectedItem = fakeItem(10L, "FastMovie")

        val collectorJob = launch {
            streamHomeRows(
                previousState = HomeUiState(),
                prefs = HomePrefSnapshot(
                    showWatchingUpNextPref = false,
                    showLastAdded = true,
                    showLastPlayed = true,
                    isSmartRecentlyRows = false,
                    showAnimesRow = true,
                    isPrivateMode = false
                ),
                featureWatchingUpNext = false,
                loadWatchingUpNext = { emptyList() },
                loadLastAdded = { listOf(expectedItem) },
                loadLastPlayed = { throw IllegalStateException("Simulated SQLite error") },
                loadNonScrapedCount = { delayedCount.await() }
            ).collect { state ->
                emissions.add(state)
                if (state.lastAdded.isNotEmpty() && state.lastPlayedState.status == RowLoadStatus.ERROR) {
                    lastAddedReady.complete(Unit)
                }
            }
        }

        // Wait until healthy row and failed row have both emitted BEFORE delayedCount completes
        lastAddedReady.await()
        val beforeCountState = emissions.last()
        assertEquals(listOf(expectedItem), beforeCountState.lastAdded)
        assertEquals(RowLoadStatus.CONTENT, beforeCountState.lastAddedState.status)
        assertEquals(RowLoadStatus.ERROR, beforeCountState.lastPlayedState.status)
        assertEquals(RowLoadStatus.LOADING, beforeCountState.nonScrapedStatus)
        assertFalse("Home should stop showing full-screen loading as soon as a row has content", beforeCountState.isLoading)

        // Now complete the slow non-scraped count and verify healthy row is preserved
        delayedCount.complete(42)
        collectorJob.join()

        val finalState = emissions.last()
        assertEquals(42, finalState.nonScrapedCount)
        assertEquals(RowLoadStatus.CONTENT, finalState.nonScrapedStatus)
        assertEquals(listOf(expectedItem), finalState.lastAdded)
        assertEquals(RowLoadStatus.ERROR, finalState.lastPlayedState.status)
    }
}
