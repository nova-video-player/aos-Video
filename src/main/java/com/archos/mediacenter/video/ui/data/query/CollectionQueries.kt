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
package com.archos.mediacenter.video.ui.data.query

import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediaprovider.video.VideoStore

internal object CollectionQueries {
    internal const val COL_ID = "m_coll_id"
    internal const val COL_NAME = "m_coll_name"
    internal const val COL_DESC = "m_coll_description"
    internal const val COL_POSTER_FILE = "m_coll_po_large_file"
    internal const val COL_POSTER_URL = "m_coll_po_large_url"
    internal const val COL_BACKDROP_FILE = "m_coll_bd_large_file"
    internal const val COL_BACKDROP_URL = "m_coll_bd_large_url"
    internal const val COL_FALLBACK_POSTER = "fallback_poster"
    internal const val COL_FALLBACK_BACKDROP = "fallback_backdrop"
    internal const val COL_MOVIE_COUNT = "movie_count"
    internal const val COL_WATCHED_COUNT = "watched_count"
    internal const val COL_MIN_YEAR = "min_year"
    internal const val COL_MAX_YEAR = "max_year"

    /**
     * Indexed raw SQL starting from `movie CROSS JOIN files` grouped by `m.m_coll_id`,
     * joined once per saga to `movie_collection`. Reused for both Movies -> Sagas and
     * Animations -> Sagas (with `extraMovieWhere = GenreUtils.getAnimeSelection(...)`).
     */
    internal fun buildCollectionsRawSql(
        extraMovieWhere: String?,
        hideWatched: Boolean,
        indexed: Boolean = true
    ): String {
        val movieIndex = if (indexed) " INDEXED BY idx_movie_saga_grid" else ""
        val poster = if (indexed) MovieQueries.GRID_POSTER else "COALESCE(mp.m_po_large_file, m.cover_movie)"
        val backdrop = if (indexed) MovieQueries.GRID_BACKDROP else "COALESCE(mb.m_bd_large_file, m.backdrop_movie)"
        val artworkJoins = if (indexed) "" else
            "LEFT JOIN movie_posters AS mp ON (m.m_poster_id = mp._id) " +
                "LEFT JOIN movie_backdrops AS mb ON (m.m_backdrop_id = mb._id)"
        // Match sagas by genre, but count the same visible movies shown in details.
        val genreFilter = if (extraMovieWhere.isNullOrBlank()) "" else
            " HAVING MAX(CASE WHEN ($extraMovieWhere) THEN 1 ELSE 0 END) = 1"
        val watchedFilter = if (hideWatched) " AND agg.watched_count < agg.movie_count" else ""
        val movieKey = BucketQueries.MOVIE_KEY
        val watched = "(f.${VideoStore.Video.VideoColumns.BOOKMARK} = ${PlayerActivity.LAST_POSITION_END}" +
            " OR f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} = 1)"
        return """
            SELECT
                c.m_coll_id AS $COL_ID,
                c.m_coll_name AS $COL_NAME,
                c.m_coll_description AS $COL_DESC,
                c.m_coll_po_large_file AS $COL_POSTER_FILE,
                c.m_coll_po_large_url AS $COL_POSTER_URL,
                c.m_coll_bd_large_file AS $COL_BACKDROP_FILE,
                c.m_coll_bd_large_url AS $COL_BACKDROP_URL,
                agg.fallback_poster AS $COL_FALLBACK_POSTER,
                agg.fallback_backdrop AS $COL_FALLBACK_BACKDROP,
                agg.movie_count AS $COL_MOVIE_COUNT,
                agg.watched_count AS $COL_WATCHED_COUNT,
                agg.min_year AS $COL_MIN_YEAR,
                agg.max_year AS $COL_MAX_YEAR
            FROM (
                SELECT
                    m.m_coll_id AS coll_id,
                    COUNT(DISTINCT $movieKey) AS movie_count,
                    COUNT(DISTINCT CASE WHEN $watched THEN $movieKey END) AS watched_count,
                    MIN(CASE WHEN m.year_movie > 0 THEN m.year_movie ELSE NULL END) AS min_year,
                    MAX(CASE WHEN m.year_movie > 0 THEN m.year_movie ELSE NULL END) AS max_year,
                    MIN($poster) AS fallback_poster,
                    MIN($backdrop) AS fallback_backdrop
                FROM movie AS m$movieIndex
                CROSS JOIN ${VideoQuerySpec.gridFiles(indexed)} ON (f._id = m.video_id)
                $artworkJoins
                WHERE m.m_coll_id > 0
                  AND ${VideoQuerySpec.ACTIVE_FILE_FILTER}
                GROUP BY m.m_coll_id$genreFilter
            ) AS agg
            INNER JOIN movie_collection AS c ON (c.m_coll_id = agg.coll_id)
            WHERE c.m_coll_name IS NOT NULL AND c.m_coll_name != ''$watchedFilter
            ORDER BY COALESCE(NULLIF(c.m_coll_sort_name, ''), c.m_coll_name) COLLATE LOCALIZED ASC
        """.trimIndent()
    }

    internal fun buildCollectionMoviesRawSql(): String = MovieQueries.buildMoviesRawSql(
        extraWhere = "m.m_coll_id = ?",
        hideWatched = false,
        includeCollection = true,
        sortOrder = "CASE WHEN m.year_movie > 0 THEN 0 ELSE 1 END, m.year_movie, " +
            "m.release_date_movie, m.sort_name_movie COLLATE LOCALIZED, f._id"
    )
}
