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
import android.view.View
import androidx.recyclerview.widget.RecyclerView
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NativePosterGridTest {
    private val movie = HomeVideoItem(1L, "Film", "2020", "", 2020, 0f, null, null, 0.4f, false, "HD")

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
                val adapter = PosterGridAdapter(NovaColorPalettes.novaBlack(), scope, { _, _ -> }) { _, item, _ ->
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
                focused.performClick()
                assertEquals(items[position], clicked)
                grid.adapter = null
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun idlePreloadStartsBeyondTheVisibleRowAndFollowsTravelDirection() {
        assertEquals((12..35).toList(), posterPreloadPositions(10, 100, down = true).toList())
        assertEquals((41 downTo 18).toList(), posterPreloadPositions(43, 100, down = false).toList())
    }

    @Test
    fun idlePreloadRespectsPreviewAndPartialRowBounds() {
        assertEquals((12..17).toList(), posterPreloadPositions(11, 18, down = true).toList())
        assertEquals((48..52).toList(), posterPreloadPositions(47, 53, down = true).toList())
        assertEquals((5 downTo 0).toList(), posterPreloadPositions(6, 53, down = false).toList())
        assertTrue(posterPreloadPositions(52, 53, down = true).isEmpty())
        assertTrue(posterPreloadPositions(0, 53, down = false).isEmpty())
        assertTrue(posterPreloadPositions(-1, 53, down = true).isEmpty())
        assertTrue(posterPreloadPositions(53, 53, down = false).isEmpty())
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
