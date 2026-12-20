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

import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.TvShowQueries
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvShowsAndAnimesRepositoryTest {

    @Test
    fun buildAllTvShowsSpecGroupsByShowId() {
        val spec = TvShowQueries.buildAllTvShowsSpec(hideWatched = true)
        val selection = spec.selection!!
        assertTrue(selection.contains(LoaderUtils.HIDE_WATCHED_FILTER))
        assertTrue(selection.contains("${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} > '0'"))
        assertTrue(selection.contains("GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}"))
    }

    @Test
    fun buildTvShowBucketsRawSqlCoversEveryTab() {
        assertNull(BucketQueries.buildTvShowBucketsRawSql(TvShowViewTab.ALL, hideWatched = false))

        val episodesByWeekSql = BucketQueries.buildTvShowBucketsRawSql(TvShowViewTab.EPISODES_BY_DATE, hideWatched = false)!!
        assertTrue(episodesByWeekSql.contains("weekday 1"))
        assertTrue(episodesByWeekSql.contains("weekday 0"))
        assertTrue(episodesByWeekSql.contains("e.aired_episode > 0"))

        val epIdsSpec = EpisodeQueries.buildEpisodesByIdsSpec("10,20", hideWatched = false)
        assertTrue(epIdsSpec.selection!!.contains("${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID} IN (10,20)"))

        val genreSql = BucketQueries.buildTvShowBucketsRawSql(TvShowViewTab.BY_GENRE, hideWatched = false)!!
        assertTrue(genreSql.contains("JOIN belongs_show"))
        assertTrue(genreSql.contains("JOIN genre"))

        val ratingSql = BucketQueries.buildTvShowBucketsRawSql(TvShowViewTab.BY_RATING, hideWatched = false)!!
        assertTrue(ratingSql.contains("CAST(s.rating_show AS int)"))

        val alphaSql = BucketQueries.buildTvShowBucketsRawSql(TvShowViewTab.BY_ALPHA, hideWatched = false, alphaColumn = "s_sort_name")!!
        assertTrue(alphaSql.contains("UPPER(SUBSTR(s.sort_name_show, 1, 1))"))
    }

    @Test
    fun buildAnimeSpecsAndBucketsIncludeAnimeFilter() {
        val animeFilter = "(m_genres LIKE '%Animation%')"
        val moviesSpec = MovieQueries.buildAnimeMoviesSpec(animeFilter, hideWatched = false)
        assertTrue(moviesSpec.selection!!.contains(animeFilter))

        val showsSpec = TvShowQueries.buildAnimeShowsSpec(animeFilter, hideWatched = false)
        assertTrue(showsSpec.selection!!.contains(animeFilter))
        assertTrue(showsSpec.selection!!.contains("GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}"))

        assertNull(BucketQueries.buildAnimeBucketsRawSql(AnimeViewTab.ALL_MOVIES, animeFilter, false))
        assertNull(BucketQueries.buildAnimeBucketsRawSql(AnimeViewTab.ALL_SHOWS, animeFilter, false))

        val genreSql = BucketQueries.buildAnimeBucketsRawSql(AnimeViewTab.BY_GENRE, animeFilter, false)!!
        assertTrue(genreSql.contains("JOIN belongs_movie"))
        assertTrue(genreSql.contains(animeFilter))

        val yearSql = BucketQueries.buildAnimeBucketsRawSql(AnimeViewTab.BY_YEAR, animeFilter, false)!!
        assertTrue(yearSql.contains("m.year_movie > 0"))
        assertTrue(yearSql.contains(animeFilter))

        assertNull(BucketQueries.buildAnimeBucketsRawSql(AnimeViewTab.COLLECTIONS, animeFilter, false))
    }
}
