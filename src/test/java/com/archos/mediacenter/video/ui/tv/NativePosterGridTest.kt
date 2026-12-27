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
package com.archos.mediacenter.video.ui.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NativePosterGridTest {
    private val movie = HomeVideoItem(1L, "Film", "2020", "", 2020, 0f, null, null, 0.4f, false, "HD")

    @Test
    fun mixedResultsWithEqualSourceIdsHaveIndependentPosters() {
        val mixed = listOf(movie, movie.copy(isTvShow = true), movie.copy(isCollection = true))
        assertEquals(3, mixed.map { it.gridId }.distinct().size)
        assertEquals(2, libraryGridTarget(mixed, mixed.last().gridId, 0) { it.gridId })
    }

    @Test
    fun firstArtworkTracksTheDrawnCardEvenWhenAnotherLoadedFirst() {
        val trace = LauncherPerfTracer.FirstArtwork()
        val offscreen = requireNotNull(trace.bind())
        offscreen.enqueued()
        offscreen.loaded("MEMORY_CACHE")
        val visible = requireNotNull(trace.bind())
        visible.enqueued()
        visible.loaded("DISK")
        visible.drawn()
        offscreen.drawn()
        assertEquals(null, trace.bind())
        val result = ShadowLog.getLogsForTag("NovaPerf").single { it.msg.startsWith("gridFirstArtwork") }
        assertTrue(result.msg.endsWith("source=DISK"))
    }

    @Test
    fun pendingMovieSkipsTemporaryPosterButKeepsResolvedFallback() {
        val pending = movie.copy(posterModel = "poster", backdropModel = "poster", deferredMovieHero = true)
        val previous = movie.copy(id = 2L, backdropModel = "previous")
        val resolved = pending.copy(backdropModel = "backdrop", deferredMovieHero = false)
        assertEquals(null, libraryBackdrop(pending, null))
        assertEquals("previous", libraryBackdrop(pending, previous))
        assertEquals("backdrop", libraryBackdrop(resolved, resolved))
        assertEquals("poster", libraryBackdrop(pending, pending))
        assertEquals("poster", libraryBackdrop(pending.copy(deferredMovieHero = false), previous))
        assertEquals(null, libraryBackdrop(null, previous))
    }

    @Test
    fun heldVerticalKeysStayInTheGridUntilAFreshUpFromTheFirstRow() {
        val scope = MainScope()
        val exits = mutableListOf<Int>()
        val grid = PosterRecyclerView(RuntimeEnvironment.getApplication()) { index, key ->
            assertEquals(KeyEvent.KEYCODE_DPAD_UP, key)
            exits.add(index)
        }
        try {
            val adapter = PosterGridAdapter(NovaColorPalettes.novaBlack(), scope, { _, _ -> }) { _, _, _ -> }
            grid.adapter = adapter
            adapter.show(grid, List(53) { movie.copy(id = it + 1L) }, 52)
            grid.measure(
                View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
            )
            grid.layout(0, 0, 1440, 480)

            // Dispatch repeats without waiting for the row animation to finish.
            fun press(key: Int, repeat: Int, expected: Int) {
                assertTrue(grid.dispatchKeyEvent(KeyEvent(0, repeat * 50L, KeyEvent.ACTION_DOWN, key, repeat)))
                assertEquals(expected, grid.getChildAdapterPosition(requireNotNull(grid.focusedChild)))
            }
            repeat(10) { press(KeyEvent.KEYCODE_DPAD_UP, it, (52 - 6 * (it + 1)).coerceAtLeast(4)) }
            assertTrue(exits.isEmpty())
            press(KeyEvent.KEYCODE_DPAD_UP, 0, 4)
            assertEquals(listOf(4), exits)

            // Column six has no match in the five-poster final row.
            assertTrue(requireNotNull(grid.findViewHolderForAdapterPosition(5)).itemView.requestFocus())
            repeat(10) { press(KeyEvent.KEYCODE_DPAD_DOWN, it, (5 + 6 * (it + 1)).coerceAtMost(52)) }
            assertEquals(listOf(4), exits)
        } finally {
            grid.adapter = null
            scope.cancel()
        }
    }

    @Test
    fun recyclerRestoresTheExactColumnAndOpensTheBookmarkedItem() {
        val scope = MainScope()
        try {
            // The same numeric ID can lead to different Details destinations across tabs.
            for ((position, type) in listOf(
                0 to movie,
                26 to movie.copy(isTvShow = true),
                52 to movie.copy(isCollection = true)
            )) {
                val items = List(53) { type.copy(id = it + 1L) }
                var clicked: HomeVideoItem? = null
                val grid = RecyclerView(RuntimeEnvironment.getApplication())
                grid.layoutManager = PosterLayoutManager(grid.context)
                var extended: Pair<Long, Boolean>? = null
                val adapter = PosterGridAdapter(NovaColorPalettes.novaBlack(), scope, { _, _ -> },
                    { id, isShow -> extended = id to isShow }) { _, item, _ ->
                    clicked = item
                }
                grid.adapter = adapter
                adapter.show(grid, items, position)
                grid.measure(
                    View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
                )
                grid.layout(0, 0, 1440, 480)
                val focused = requireNotNull(grid.focusedChild)
                assertEquals(position, grid.getChildAdapterPosition(focused))
                assertTrue(focused.top >= 0 && focused.bottom <= grid.height)
                if (!type.isCollection) {
                    assertTrue(focused.performLongClick())
                    assertEquals(items[position].id to type.isTvShow, extended)
                    assertEquals(null, clicked)
                }
                focused.performClick()
                assertEquals(items[position], clicked)
                grid.adapter = null
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun preloadDepthTracksTheCurrentCoilLimit() {
        val mib = 1024L * 1024
        assertEquals(2, posterPreloadRows(16 * mib))
        assertEquals(2, posterPreloadRows(24 * mib))
        assertEquals(3, posterPreloadRows(24 * mib + 1))
        assertEquals(3, posterPreloadRows(48 * mib - 1))
        assertEquals(4, posterPreloadRows(48 * mib))
        assertEquals(4, posterPreloadRows(53_687_091L)) // Chromecast HD
        assertEquals(4, posterPreloadRows(96 * mib))
        assertEquals(6, posterPreloadRows(96 * mib + 1))
        assertEquals(6, posterPreloadRows(512 * mib))
    }

    @Test
    fun tinyOrDisabledCachesLimitSpeculativeDecoding() {
        val mib = 1024L * 1024
        assertEquals(0, posterPreloadRows(0))
        assertEquals(0, posterPreloadRows(4 * mib))
        assertEquals(1, posterPreloadRows(8 * mib))
        assertTrue(posterPreloadPositions(12..23, 100, rows = 0, down = true).isEmpty())
    }

    @Test
    fun centeredWindowSkipsPartlyVisibleRowsAndPrioritizesTravelDirection() {
        val above = 41 downTo 18
        val below = 54..77
        assertEquals(below + above, posterPreloadPositions(43..51, 100, rows = 4, down = true))
        assertEquals(above + below, posterPreloadPositions(43..51, 100, rows = 4, down = false))
        for (rows in listOf(1, 2, 3, 4, 6)) {
            val positions = posterPreloadPositions(43..51, 100, rows, down = true)
            assertEquals(2 * rows * LIBRARY_GRID_COLUMNS, positions.distinct().size)
            assertTrue(positions.none { it in 42..53 })
        }
    }

    @Test
    fun idlePreloadClipsEachSideToThePreviewAndPartialLastRow() {
        assertEquals((12..17).toList(), posterPreloadPositions(0..11, 18, rows = 4, down = false))
        assertEquals((48..52) + (35 downTo 24), posterPreloadPositions(36..47, 53, rows = 2, down = true))
        assertEquals((41 downTo 30).toList(), posterPreloadPositions(42..52, 53, rows = 2, down = true))
        assertTrue(posterPreloadPositions(0..5, 6, rows = 4, down = false).isEmpty())
        assertTrue(posterPreloadPositions(53..-1, 53, rows = 4, down = true).isEmpty())
        assertTrue(posterPreloadPositions(-1..5, 53, rows = 4, down = true).isEmpty())
        assertTrue(posterPreloadPositions(48..53, 53, rows = 4, down = false).isEmpty())
    }

    @Test
    fun focusFollowsTheFileThroughInsertionsAndResorting() {
        val movies = List(53) { movie.copy(id = it + 1L) }
        assertEquals(8, libraryGridTarget(movies.take(18), 9, 8))
        assertEquals(9, libraryGridTarget(listOf(movie.copy(id = 100)) + movies, 9, 8))
        assertEquals(44, libraryGridTarget(movies.reversed(), 9, 8))
    }

    @Test
    fun missingFocusFallsBackToAValidSlotEvenOnAPartialLastRow() {
        val movies = List(53) { movie.copy(id = it + 1L) }
        assertEquals(52, libraryGridTarget(movies, 60, 59))
        assertEquals(7, libraryGridTarget(movies, 60, 7))
        assertEquals(0, libraryGridTarget(movies, null, -1))
        assertEquals(0, libraryGridTarget(emptyList(), 1, 0))
    }

    @Test
    fun recycledCardClearsPreviousCaptionBadgesAndProgress() {
        val card = NativePosterCard(RuntimeEnvironment.getApplication(), NovaColorPalettes.novaBlack(), 240)
        card.layout(0, 0, 240, card.layoutParams.height)
        val canvas = Canvas(Bitmap.createBitmap(240, card.height, Bitmap.Config.ARGB_8888))
        card.bind(movie)
        card.draw(canvas)
        assertEquals("Film, 2020, HD, 40%", card.contentDescription)
        card.recycle()
        card.bind(movie.copy(id = 2L, title = "Other", subtitle = "", resolutionBadge = null, progressFraction = 0f))
        card.draw(canvas)
        assertEquals("Other", card.contentDescription)
        assertTrue(card.posterBounds().bottom < card.height)
    }
}
