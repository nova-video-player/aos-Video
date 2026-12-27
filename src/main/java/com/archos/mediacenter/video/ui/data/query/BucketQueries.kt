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

import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.EpisodePeriod
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediaprovider.video.VideoStore

internal object BucketQueries {
    // A logical movie can have several file IDs. Use the same key as the saga grid, while
    // retaining every local movie row ID for filtering and explicit version selection.
    internal const val MOVIE_KEY = "CASE WHEN m.m_online_id > 0 THEN m.m_online_id ELSE -m._id END"

    internal fun buildBucketsRawSql(
        tab: MovieViewTab,
        hideWatched: Boolean,
        alphaColumn: String = "m_name",
        animeSelection: String? = null,
        indexed: Boolean = true
    ): String? {
        val column = if (alphaColumn == VideoStore.Video.VideoColumns.SCRAPER_M_SORT_NAME) {
            "m.sort_name_movie"
        } else "m.name_movie"
        val anime = if (animeSelection.isNullOrBlank()) "" else " AND ($animeSelection)"
        val source = "FROM ${MovieQueries.gridMovies(indexed)} " +
            "CROSS JOIN ${VideoQuerySpec.gridFiles(indexed)} ON (f._id = m.video_id)"
        val eligible = VideoQuerySpec.activeFiles(hideWatched) + anime
        val rows = "group_concat(m._id) AS list, count(DISTINCT $MOVIE_KEY) AS number"
        return when (tab) {
            MovieViewTab.ALL, MovieViewTab.COLLECTIONS -> null
            MovieViewTab.BY_GENRE -> """
                SELECT g._id AS _id, g.name_genre AS name, $rows
                $source
                JOIN belongs_movie AS b ON (b.movie_belongs = m._id)
                JOIN genre AS g ON (g._id = b.genre_belongs)
                WHERE $eligible
                GROUP BY g._id ORDER BY name COLLATE NOCASE ASC
            """.trimIndent()
            MovieViewTab.BY_YEAR -> """
                SELECT m.year_movie AS _id, m.year_movie AS name, $rows
                $source
                WHERE m.year_movie > 0 AND $eligible
                GROUP BY m.year_movie ORDER BY name COLLATE NOCASE DESC
            """.trimIndent()
            MovieViewTab.BY_RATING -> """
                SELECT CAST(m.rating_movie AS int) AS _id, CAST(m.rating_movie AS int) AS name, $rows
                $source
                WHERE m.rating_movie > 0 AND $eligible
                GROUP BY 1 ORDER BY 1 DESC
            """.trimIndent()
            MovieViewTab.BY_ALPHA -> initials(column, rows, source, eligible)
        }
    }

    internal fun buildTvShowBucketsRawSql(
        tab: TvShowViewTab,
        hideWatched: Boolean,
        alphaColumn: String = "s_name",
        indexed: Boolean = true,
        period: EpisodePeriod = EpisodePeriod.WEEK,
        showFilter: String? = null
    ): String? {
        val column = if (alphaColumn == VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME) {
            "s.sort_name_show"
        } else "s.name_show"
        // One row per eligible show (also one per genre by the belongs_show primary key).
        val filter = if (showFilter.isNullOrBlank()) "" else "($showFilter) AND "
        val eligible = filter + TvShowQueries.hasVisibleEpisode(hideWatched, indexed)
        val rows = "group_concat(s._id) AS list, count(*) AS number"
        return when (tab) {
            TvShowViewTab.BY_GENRE -> """
                SELECT g._id AS _id, g.name_genre AS name, $rows
                FROM show AS s
                JOIN belongs_show AS b ON (b.show_belongs = s._id)
                JOIN genre AS g ON (g._id = b.genre_belongs)
                WHERE $eligible
                GROUP BY g._id ORDER BY name COLLATE LOCALIZED ASC
            """.trimIndent()
            TvShowViewTab.BY_RATING -> """
                SELECT CAST(s.rating_show AS int) AS _id, CAST(s.rating_show AS int) AS name, $rows
                FROM show AS s
                WHERE s.rating_show > 0 AND $eligible
                GROUP BY 1 ORDER BY 1 DESC
            """.trimIndent()
            TvShowViewTab.BY_ALPHA -> initials(column, rows, "FROM show AS s", eligible)
            TvShowViewTab.EPISODES_BY_DATE -> episodeGroups(period, hideWatched, indexed, showFilter)
            TvShowViewTab.ALL -> null
        }
    }

    private fun initials(column: String, rows: String, source: String, eligible: String): String = """
        SELECT UNICODE(UPPER(SUBSTR($column, 1, 1))) AS _id,
               UPPER(SUBSTR($column, 1, 1)) AS name, $rows
        $source
        WHERE $column IS NOT NULL AND $eligible
        GROUP BY 2 ORDER BY name COLLATE LOCALIZED ASC
    """.trimIndent()

    // Group in local time. Each period keeps the latest broadcast timestamp as its ID.
    private fun episodeGroups(
        period: EpisodePeriod, hideWatched: Boolean, indexed: Boolean, showFilter: String?
    ): String {
        val local = "e.aired_episode / 1000, 'unixepoch', 'localtime'"
        val latest = "MAX(e.aired_episode) / 1000, 'unixepoch', 'localtime'"
        val group = when (period) {
            EpisodePeriod.WEEK -> "date($local, '-6 days', 'weekday 1')"
            EpisodePeriod.MONTH -> "strftime('%Y-%m', $local)"
            EpisodePeriod.YEAR -> "strftime('%Y', $local)"
        }
        val label = when (period) {
            EpisodePeriod.WEEK -> "strftime('%Y %m/%d', $latest, '-6 days', 'weekday 1')" +
                " || strftime('-%m/%d', $latest, 'weekday 0')"
            EpisodePeriod.MONTH -> "strftime('%Y/%m', $latest)"
            EpisodePeriod.YEAR -> "strftime('%Y', $latest)"
        }
        val eligibleShows = if (showFilter.isNullOrBlank()) "" else
            " AND e.show_episode IN (SELECT s._id FROM show AS s WHERE ($showFilter))"
        return """
            SELECT MAX(e.aired_episode) AS _id, $label AS name,
                group_concat(e._id) AS list, count(*) AS number
            ${TvShowQueries.episodeFiles(indexed)}
            WHERE e.aired_episode > 0 AND ${VideoQuerySpec.activeFiles(hideWatched)}$eligibleShows
            GROUP BY $group
            ORDER BY MAX(e.aired_episode) DESC
        """.trimIndent()
    }

    internal fun buildAnimeBucketsRawSql(
        tab: AnimeViewTab,
        animeSelection: String,
        hideWatched: Boolean,
        indexed: Boolean = true
    ): String? {
        val movieTab = when (tab) {
            AnimeViewTab.BY_GENRE -> MovieViewTab.BY_GENRE
            AnimeViewTab.BY_YEAR -> MovieViewTab.BY_YEAR
            AnimeViewTab.ALL_MOVIES, AnimeViewTab.ALL_SHOWS, AnimeViewTab.COLLECTIONS -> return null
        }
        return buildBucketsRawSql(movieTab, hideWatched, animeSelection = animeSelection, indexed = indexed)
    }
}
