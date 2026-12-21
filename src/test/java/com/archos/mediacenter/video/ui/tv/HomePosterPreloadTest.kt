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

import com.archos.mediacenter.video.ui.common.ESTIMATED_POSTER_BYTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePosterPreloadTest {
    @Test
    fun fullRowFitsAtHalfTheCacheAndSkipsVisiblePosters() {
        val budget = 2 * 50 * ESTIMATED_POSTER_BYTES
        assertEquals((7..49).toList(), homePosterPositions(0..6, 50, budget, forward = true))
        assertEquals((42 downTo 0).toList(), homePosterPositions(43..49, 50, budget, forward = false))
        assertEquals((19 downTo 0) + (27..49), homePosterPositions(20..26, 50, budget, forward = false))
        assertEquals((7..30).toList(), homePosterPositions(0..6, 50, budget - 1, forward = true))
    }

    @Test
    fun smallCachePrioritizesTravelDirectionAndClipsAtEitherEnd() {
        val budget = 8L * 1024 * 1024
        val before = 19 downTo 14
        val after = 27..32
        assertEquals(after + before, homePosterPositions(20..26, 50, budget, forward = true))
        assertEquals(before + after, homePosterPositions(20..26, 50, budget, forward = false))
        assertEquals((8..13) + listOf(0), homePosterPositions(1..7, 50, budget, forward = true))
        assertEquals((42 downTo 37).toList(), homePosterPositions(43..49, 50, budget, forward = false))
    }

    @Test
    fun skipDisabledCachesFullyVisibleRowsAndStaleLayouts() {
        val budget = 48L * 1024 * 1024
        assertTrue(homePosterPositions(0..6, 50, 0, true).isEmpty())
        assertTrue(homePosterPositions(0..6, 50, ESTIMATED_POSTER_BYTES, false).isEmpty())
        assertTrue(homePosterPositions(0..4, 5, budget, true).isEmpty())
        assertTrue(homePosterPositions(0..-1, 0, budget, true).isEmpty())
        assertTrue(homePosterPositions(2..7, 5, budget, false).isEmpty())
    }
}
