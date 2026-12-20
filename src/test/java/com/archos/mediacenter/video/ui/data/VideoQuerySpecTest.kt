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

import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQuerySpecTest {

    @Test
    fun lastAddedStandardMatchesClassicSelectionAndSort() {
        val spec = VideoQuerySpec.lastAdded(hideWatched = false, smartRecentlyRows = false)
        assertEquals(LoaderUtils.HIDE_USER_HIDDEN_FILTER, spec.selection)
        assertEquals("${VideoStore.MediaColumns.DATE_ADDED} DESC LIMIT 50", spec.sortOrder)
        assertNull(spec.groupBy)
        assertNull(spec.having)
    }

    @Test
    fun lastAddedSmartAddsUnplayedFilterAndGrouping() {
        val spec = VideoQuerySpec.lastAdded(hideWatched = true, smartRecentlyRows = true)
        val selection = spec.selection!!
        assertTrue(selection.contains(LoaderUtils.HIDE_USER_HIDDEN_FILTER))
        assertTrue(selection.contains(LoaderUtils.HIDE_WATCHED_FILTER))
        assertTrue(selection.contains("${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED}=0"))
        assertNotNull(spec.groupBy)
        assertTrue(spec.having!!.endsWith("IS NOT NULL"))
        assertTrue(spec.sortOrder!!.startsWith("MAX(${VideoStore.MediaColumns.DATE_ADDED}) DESC"))
    }

    @Test
    fun lastPlayedSmartAddsPlayedFilterAndMaxHaving() {
        val spec = VideoQuerySpec.lastPlayed(hideWatched = false, smartRecentlyRows = true)
        val selection = spec.selection!!
        assertTrue(selection.contains("${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED}!=0"))
        assertNotNull(spec.groupBy)
        assertEquals(
            "${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} = MAX(${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED})",
            spec.having
        )
        assertTrue(spec.sortOrder!!.startsWith("MAX(${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED}) DESC"))
    }

    @Test
    fun nonScrapedCountIncludesCameraExclusionAndCountProjection() {
        val spec = VideoQuerySpec.nonScrapedCount(
            hideWatched = false,
            cameraPathArg = "/storage/emulated/0/DCIM/Camera/%"
        )
        assertArrayEquals(arrayOf("count(*)"), spec.projection)
        assertArrayEquals(arrayOf("/storage/emulated/0/DCIM/Camera/%"), spec.selectionArgs)
        assertTrue(spec.selection!!.contains("${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IS NULL"))
        assertTrue(spec.selection!!.contains("${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} IS NULL"))
    }

    @Test
    fun videoByIdUsesIdSelectionAndArg() {
        val spec = VideoQuerySpec.videoById(42L)
        assertEquals("_id=?", spec.selection)
        assertArrayEquals(arrayOf("42"), spec.selectionArgs)
        assertNull(spec.sortOrder)
    }
}
