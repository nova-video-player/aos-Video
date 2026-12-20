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

import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.data.mapper.VideoDetailsFormatter
import com.archos.mediacenter.video.ui.data.query.VideoDetailsQueries
import com.archos.mediacenter.video.ui.model.NextEpisodeInfo
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoDetailsRepositoryTest {

    @Test
    fun siblingVersionsSpecUsesVideoOnlineIdAndSeparatesMovieAndEpisodeTypes() {
        val spec = VideoDetailsQueries.buildSiblingVersionsSpec(42L)
        val sel = spec.selection!!
        assertTrue(sel.contains(VideoColumns.SCRAPER_VIDEO_ONLINE_ID))
        assertTrue(sel.contains("${VideoColumns.SCRAPER_MOVIE_ID} IS NOT NULL"))
        assertTrue(sel.contains("${VideoColumns.SCRAPER_EPISODE_ID} IS NOT NULL"))
        assertTrue(sel.contains("OR ${VideoColumns._ID} = ?"))
        assertArrayEquals(arrayOf("42", "42", "42", "42"), spec.selectionArgs)
    }

    @Test
    fun nextEpisodeSpecCoversCurrentSeasonNextAndNextSeasonEpisodeOne() {
        val spec = VideoDetailsQueries.buildNextEpisodeSpec(showId = 77L, season = 2, episode = 9)
        assertArrayEquals(arrayOf("77", "2", "10", "3", "1"), spec.selectionArgs)
        assertTrue(spec.sortOrder!!.contains("LIMIT 1"))
    }

    @Test
    fun resolveResumeStateHandlesEqualDistinctRemoteOnlyAndEndSentinel() {
        // Equal local & remote -> single resume
        val equal = VideoDetailsFormatter.resolveResumeState(
            localResumeMs = 600_000,
            remoteResumeMs = 601_000,
            durationMs = 3_600_000
        )
        assertTrue(equal.canResumeLocal)
        assertTrue(equal.canResumeRemote)
        assertFalse(equal.hasDistinctResumePositions)
        assertEquals("10m", equal.localResumeLabel)

        // Distinct positive positions (even when remote is shorter) -> both selectable
        val distinct = VideoDetailsFormatter.resolveResumeState(
            localResumeMs = 1_200_000,
            remoteResumeMs = 600_000,
            durationMs = 3_600_000
        )
        assertTrue(distinct.hasDistinctResumePositions)
        assertEquals("20m", distinct.localResumeLabel)
        assertEquals("10m", distinct.remoteResumeLabel)

        // Remote-only resume
        val remoteOnly = VideoDetailsFormatter.resolveResumeState(
            localResumeMs = 0,
            remoteResumeMs = 900_000,
            durationMs = 3_600_000
        )
        assertFalse(remoteOnly.canResumeLocal)
        assertTrue(remoteOnly.canResumeRemote)
        assertEquals("15m", remoteOnly.remoteResumeLabel)

        // End-of-video sentinel (-2) is not resumable
        val ended = VideoDetailsFormatter.resolveResumeState(
            localResumeMs = PlayerActivity.LAST_POSITION_END,
            remoteResumeMs = 0,
            durationMs = 3_600_000
        )
        assertFalse(ended.canResumeLocal)
        assertFalse(ended.canResumeRemote)
    }

    @Test
    fun measuredHdrBadgeOnlyReportsMeasuredTransferCharacteristics() {
        assertEquals("PQ", VideoDetailsFormatter.measuredHdrBadge(16))
        assertEquals("HLG", VideoDetailsFormatter.measuredHdrBadge(18))
        assertNull(VideoDetailsFormatter.measuredHdrBadge(0))
        assertNull(VideoDetailsFormatter.measuredHdrBadge(1))
    }

    @Test
    fun tagsReusePositiveAndEmptyNextEpisodeLookupsOnlyForTheSameShow() {
        val next = NextEpisodeInfo(4L, "S01E02", "Second")
        val state = VideoDetailsUiState(showId = 3L, nextEpisode = next)
        val base = VideoDetailsBaseResult(state, null, emptyList(), false, false, nextEpisodeChecked = true)
        assertEquals(next, base.nextEpisodeFor(3L) { error("Duplicate query") })
        val last = base.copy(uiState = state.copy(nextEpisode = null))
        assertNull(last.nextEpisodeFor(3L) { error("Duplicate query after empty cursor") })
        assertNull(base.nextEpisodeFor(8L) { null })
        assertEquals(next, last.copy(nextEpisodeChecked = false).nextEpisodeFor(3L) { next })
    }
}
