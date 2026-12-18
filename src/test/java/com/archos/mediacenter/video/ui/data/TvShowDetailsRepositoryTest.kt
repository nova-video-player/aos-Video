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

import com.archos.mediacenter.video.browser.loader.SeasonsLoader
import com.archos.mediacenter.video.browser.loader.TvshowLoader
import com.archos.mediacenter.video.ui.model.EpisodeRowItem
import com.archos.mediaprovider.video.VideoStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvShowDetailsRepositoryTest {

    @Test
    fun buildShowHeaderSpec_filtersByShowIdAndCountsSeasonsAndEpisodes() {
        val spec = TvShowDetailsRepository.buildShowHeaderSpec(42L)
        assertTrue(spec.selection!!.contains(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID))
        assertEquals(listOf("42"), spec.selectionArgs?.toList())
        assertTrue(spec.projection.any { it.contains(TvshowLoader.COLUMN_SEASON_COUNT) })
        assertTrue(spec.projection.any { it.contains(TvshowLoader.COLUMN_EPISODE_COUNT) })
        assertTrue(spec.projection.any { it.contains(TvshowLoader.COLUMN_EPISODE_WATCHED_COUNT) })
        assertNull(spec.groupBy)
    }

    @Test
    fun buildSeasonsSpec_groupsBySeasonAscending() {
        val spec = TvShowDetailsRepository.buildSeasonsSpec(77L)
        assertTrue(spec.selection!!.contains(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID))
        assertEquals(listOf("77"), spec.selectionArgs?.toList())
        assertEquals(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON, spec.groupBy)
        assertEquals("${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} ASC", spec.sortOrder)
        assertTrue(spec.projection.any { it.contains(SeasonsLoader.COLUMN_EPISODE_TOTAL_COUNT) })
        assertTrue(spec.projection.any { it.contains(SeasonsLoader.COLUMN_EPISODE_WATCHED_COUNT) })
    }

    @Test
    fun buildEpisodesSpec_supportsAllSeasonsAndSingleSeason() {
        val allSpec = TvShowDetailsRepository.buildEpisodesSpec(showId = 10L, seasonNumber = null)
        assertEquals(listOf("10"), allSpec.selectionArgs?.toList())
        assertTrue(allSpec.sortOrder!!.contains(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON))
        assertTrue(allSpec.sortOrder!!.contains(VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE))
        assertTrue(allSpec.projection.contentEquals(VideoQuerySpec.BADGE_PROJECTION))

        val s2Spec = TvShowDetailsRepository.buildEpisodesSpec(showId = 10L, seasonNumber = 2)
        assertEquals(listOf("10", "2"), s2Spec.selectionArgs?.toList())
        assertTrue(s2Spec.selection!!.contains(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON))
    }

    @Test
    fun pickResumeEpisode_prefersInProgressThenFirstUnwatchedThenFirst() {
        val ep1Watched = episode(id = 1L, ep = 1, isWatched = true, progress = 1f) to "ep1"
        val ep2InProgress = episode(id = 2L, ep = 2, isWatched = false, progress = 0.4f) to "ep2"
        val ep3Unwatched = episode(id = 3L, ep = 3, isWatched = false, progress = 0f) to "ep3"

        assertNull(TvShowDetailsRepository.pickResumeEpisode<String>(emptyList()))
        assertEquals("ep2", TvShowDetailsRepository.pickResumeEpisode(listOf(ep1Watched, ep2InProgress, ep3Unwatched))?.second)
        assertEquals("ep3", TvShowDetailsRepository.pickResumeEpisode(listOf(ep1Watched, ep3Unwatched))?.second)
        assertEquals("ep1", TvShowDetailsRepository.pickResumeEpisode(listOf(ep1Watched))?.second)
    }

    private fun episode(
        id: Long,
        ep: Int,
        isWatched: Boolean,
        progress: Float
    ) = EpisodeRowItem(
        videoId = id,
        seasonNumber = 1,
        episodeNumber = ep,
        codeLabel = "S01E0$ep",
        title = "Episode $ep",
        plot = "",
        durationLabel = "45 min",
        posterModel = null,
        progressFraction = progress,
        isWatched = isWatched
    )
}
