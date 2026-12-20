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

import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.model.EpisodeRowItem
import com.archos.mediaprovider.video.VideoStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvShowDetailsRepositoryTest {

    @Test
    fun buildEpisodesSpec_includesShowHeaderAndBadgeColumnsInSingleQuery() {
        val allSpec = EpisodeQueries.buildEpisodesSpec(showId = 42L, seasonNumber = null)
        assertTrue(allSpec.selection!!.contains(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID))
        assertEquals(listOf("42"), allSpec.selectionArgs?.toList())
        assertTrue(allSpec.sortOrder!!.contains(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON))
        assertTrue(allSpec.sortOrder!!.contains(VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE))
        assertNull(allSpec.groupBy)

        val projection = allSpec.projection.toSet()
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.SCRAPER_S_COVER))
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.SCRAPER_S_PLOT))
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.SCRAPER_S_RATING))
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING))
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS))
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE))
        assertTrue(projection.contains(VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT))
    }

    @Test
    fun buildEpisodesRawSql_startsFromIndexedEpisodeTableAndSupportsSeasonFilter() {
        val allSql = EpisodeQueries.buildEpisodesRawSql(filterBySeason = false)
        assertTrue(allSql.contains("FROM episode AS e"))
        assertTrue(allSql.contains("CROSS JOIN files AS f ON (f._id = e.video_id)"))
        assertTrue(allSql.contains("WHERE e.show_episode = ?"))
        assertTrue(!allSql.contains("e.season_episode = ?"))
        assertTrue(allSql.contains("ORDER BY e.season_episode ASC, e.number_episode ASC"))

        val seasonSql = EpisodeQueries.buildEpisodesRawSql(filterBySeason = true)
        assertTrue(seasonSql.contains("AND e.season_episode = ?"))
    }

    @Test
    fun buildEpisodesSpec_filtersBySeasonWhenRequested() {
        val s2Spec = EpisodeQueries.buildEpisodesSpec(showId = 10L, seasonNumber = 2)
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
