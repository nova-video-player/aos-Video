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
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoviesRepositoryTest {

    @Test
    fun sanitizeCsvIdsDropsInvalidAndDuplicateTokens() {
        assertEquals(
            "12,34,56",
            VideoQuerySpec.sanitizeCsvIds(" 12, 34, 12, bad, 56 , ")
        )
        assertEquals("", VideoQuerySpec.sanitizeCsvIds("abc, ; DROP TABLE video"))
    }

    @Test
    fun buildAllMoviesSpecAppliesMovieAndWatchedFilters() {
        val spec = MovieQueries.buildAllMoviesSpec(hideWatched = true)
        val selection = spec.selection!!
        assertTrue(selection.contains(LoaderUtils.HIDE_USER_HIDDEN_FILTER))
        assertTrue(selection.contains(LoaderUtils.HIDE_WATCHED_FILTER))
        assertTrue(selection.contains("${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IS NOT NULL"))
        assertNull(spec.groupBy)
    }

    @Test
    fun buildMoviesByIdsSpecUsesSanitizedIdList() {
        val spec = MovieQueries.buildMoviesByIdsSpec(movieIdsCsv = "5,8,13", hideWatched = false)
        assertTrue(spec.selection!!.contains("${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IN (5,8,13)"))
    }

    @Test
    fun buildBucketsRawSqlCoversEveryMovieTab() {
        assertNull(BucketQueries.buildBucketsRawSql(MovieViewTab.ALL, hideWatched = false))

        val genreSql = BucketQueries.buildBucketsRawSql(MovieViewTab.BY_GENRE, hideWatched = false)!!
        assertTrue(genreSql.contains("JOIN belongs_movie"))
        assertTrue(genreSql.contains("JOIN genre"))

        val yearSql = BucketQueries.buildBucketsRawSql(MovieViewTab.BY_YEAR, hideWatched = true)!!
        assertTrue(yearSql.contains("m.year_movie > 0"))
        assertTrue(yearSql.contains(LoaderUtils.HIDE_WATCHED_FILTER))

        val ratingSql = BucketQueries.buildBucketsRawSql(MovieViewTab.BY_RATING, hideWatched = false)!!
        assertTrue(ratingSql.contains("CAST(m.rating_movie AS int)"))

        val alphaSql = BucketQueries.buildBucketsRawSql(MovieViewTab.BY_ALPHA, hideWatched = false, alphaColumn = "m_sort_name")!!
        assertTrue(alphaSql.contains("UPPER(SUBSTR(m.sort_name_movie, 1, 1))"))

        assertNull(BucketQueries.buildBucketsRawSql(MovieViewTab.COLLECTIONS, hideWatched = false))
    }

    @Test
    fun withLimitAppendsLimitOnceAndHandlesEmptySort() {
        val base = MovieQueries.buildAllMoviesSpec(hideWatched = false, sortOrder = "m_name ASC")
        val limited = VideoQuerySpec.withLimit(base, 48)
        assertEquals("m_name ASC LIMIT 48", limited.sortOrder)
        assertEquals("m_name ASC LIMIT 48", VideoQuerySpec.withLimit(limited, 24).sortOrder)

        val noSort = base.copy(sortOrder = null)
        assertEquals("LIMIT 48", VideoQuerySpec.withLimit(noSort, 48).sortOrder)
    }
}
