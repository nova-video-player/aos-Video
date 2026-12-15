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
        val spec = TvShowsAndAnimesRepository.buildAllTvShowsSpec(hideWatched = true)
        val selection = spec.selection!!
        assertTrue(selection.contains(LoaderUtils.HIDE_WATCHED_FILTER))
        assertTrue(selection.contains("${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} > '0'"))
        assertTrue(selection.contains("GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}"))
    }

    @Test
    fun buildTvShowBucketsRawSqlCoversEveryTab() {
        assertNull(TvShowsAndAnimesRepository.buildTvShowBucketsRawSql(TvShowViewTab.ALL, hideWatched = false))

        val episodesByWeekSql = TvShowsAndAnimesRepository.buildTvShowBucketsRawSql(TvShowViewTab.EPISODES_BY_DATE, hideWatched = false)!!
        assertTrue(episodesByWeekSql.contains("weekday 1"))
        assertTrue(episodesByWeekSql.contains("weekday 0"))
        assertTrue(episodesByWeekSql.contains("e_aired > 0"))

        val epIdsSpec = TvShowsAndAnimesRepository.buildEpisodesByIdsSpec("10,20", hideWatched = false)
        assertTrue(epIdsSpec.selection!!.contains("${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID} IN (10,20)"))

        val genreSql = TvShowsAndAnimesRepository.buildTvShowBucketsRawSql(TvShowViewTab.BY_GENRE, hideWatched = false)!!
        assertTrue(genreSql.contains("JOIN belongs_show"))
        assertTrue(genreSql.contains("JOIN genre"))

        val ratingSql = TvShowsAndAnimesRepository.buildTvShowBucketsRawSql(TvShowViewTab.BY_RATING, hideWatched = false)!!
        assertTrue(ratingSql.contains("CAST(s_rating AS int)"))

        val alphaSql = TvShowsAndAnimesRepository.buildTvShowBucketsRawSql(TvShowViewTab.BY_ALPHA, hideWatched = false, alphaColumn = "s_sort_name")!!
        assertTrue(alphaSql.contains("UPPER(SUBSTR(s_sort_name, 1, 1))"))
    }

    @Test
    fun buildAnimeSpecsAndBucketsIncludeAnimeFilter() {
        val animeFilter = "(m_genres LIKE '%Animation%')"
        val moviesSpec = TvShowsAndAnimesRepository.buildAnimeMoviesSpec(animeFilter, hideWatched = false)
        assertTrue(moviesSpec.selection!!.contains(animeFilter))

        val showsSpec = TvShowsAndAnimesRepository.buildAnimeShowsSpec(animeFilter, hideWatched = false)
        assertTrue(showsSpec.selection!!.contains(animeFilter))
        assertTrue(showsSpec.selection!!.contains("GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}"))

        assertNull(TvShowsAndAnimesRepository.buildAnimeBucketsRawSql(AnimeViewTab.ALL_MOVIES, animeFilter, false))
        assertNull(TvShowsAndAnimesRepository.buildAnimeBucketsRawSql(AnimeViewTab.ALL_SHOWS, animeFilter, false))

        val genreSql = TvShowsAndAnimesRepository.buildAnimeBucketsRawSql(AnimeViewTab.BY_GENRE, animeFilter, false)!!
        assertTrue(genreSql.contains("JOIN belongs_movie"))
        assertTrue(genreSql.contains(animeFilter))

        val yearSql = TvShowsAndAnimesRepository.buildAnimeBucketsRawSql(AnimeViewTab.BY_YEAR, animeFilter, false)!!
        assertTrue(yearSql.contains("m_year > 0"))
        assertTrue(yearSql.contains(animeFilter))

        val collSql = TvShowsAndAnimesRepository.buildAnimeBucketsRawSql(AnimeViewTab.COLLECTIONS, animeFilter, false)!!
        assertTrue(collSql.contains(VideoStore.Video.VideoColumns.SCRAPER_C_ID))
        assertTrue(collSql.contains(animeFilter))
    }
}
