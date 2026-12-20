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
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediaprovider.video.VideoStore

internal object BucketQueries {
    internal fun buildBucketsRawSql(
        tab: MovieViewTab,
        hideWatched: Boolean,
        alphaColumn: String = "m_name",
        animeSelection: String? = null
    ): String? {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val commonAnd = listOfNotNull(animeSelection, base).filter { it.isNotBlank() }
            .joinToString("") { " AND $it" }
        // Count the same identities as posterGroupKey, but retain every local ID for filtering.
        val online = VideoStore.Video.VideoColumns.SCRAPER_VIDEO_ONLINE_ID
        val key = "CASE WHEN $online > 0 THEN $online ELSE -m_id END AS movie_key"
        return when (tab) {
            MovieViewTab.ALL, MovieViewTab.COLLECTIONS -> null
            MovieViewTab.BY_GENRE -> """
                SELECT
                    _id,
                    name_genre AS name,
                    group_concat(DISTINCT m_id) AS list,
                    count(DISTINCT movie_key) AS number
                FROM (
                    SELECT $key, genre._id, genre.name_genre, m_id
                    FROM video
                    JOIN belongs_movie ON (m_id = movie_belongs)
                    JOIN genre ON (genre._id = genre_belongs)
                    WHERE m_id IS NOT NULL$commonAnd
                )
                GROUP BY _id
                ORDER BY name COLLATE NOCASE ASC
            """.trimIndent()
            MovieViewTab.BY_YEAR -> """
                SELECT
                    m_year AS _id,
                    m_year AS name,
                    group_concat(DISTINCT m_id) AS list,
                    count(DISTINCT movie_key) AS number
                FROM (
                    SELECT $key, m_id, m_year
                    FROM video
                    WHERE m_id IS NOT NULL AND m_year > 0$commonAnd
                )
                GROUP BY name
                ORDER BY name COLLATE NOCASE DESC
            """.trimIndent()
            MovieViewTab.BY_RATING -> """
                SELECT
                    CAST(m_rating AS int) AS _id,
                    CAST(m_rating AS int) AS name,
                    group_concat(DISTINCT m_id) AS list,
                    count(DISTINCT movie_key) AS number
                FROM (
                    SELECT $key, m_id, m_rating
                    FROM video
                    WHERE m_id IS NOT NULL AND m_rating > 0$commonAnd
                )
                GROUP BY name
                ORDER BY _id DESC
            """.trimIndent()
            MovieViewTab.BY_ALPHA -> """
                SELECT
                    UNICODE(UPPER(SUBSTR($alphaColumn, 1, 1))) AS _id,
                    UPPER(SUBSTR($alphaColumn, 1, 1)) AS name,
                    group_concat(DISTINCT m_id) AS list,
                    count(DISTINCT movie_key) AS number
                FROM (
                    SELECT $key, m_id, $alphaColumn
                    FROM video
                    WHERE m_id IS NOT NULL AND $alphaColumn IS NOT NULL$commonAnd
                )
                GROUP BY name
                ORDER BY name COLLATE LOCALIZED ASC
            """.trimIndent()
        }
    }

    internal fun buildTvShowBucketsRawSql(
        tab: TvShowViewTab,
        hideWatched: Boolean,
        alphaColumn: String = "s_name"
    ): String? {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val commonAnd = if (base.isEmpty()) "" else " AND $base"
        return when (tab) {
            TvShowViewTab.ALL -> null
            TvShowViewTab.EPISODES_BY_DATE -> weeklyEpisodes(hideWatched)
            TvShowViewTab.BY_GENRE -> """
                SELECT
                    _id,
                    name_genre AS name,
                    group_concat(DISTINCT s_id) AS list,
                    count(DISTINCT s_id) AS number
                FROM (
                    SELECT genre._id, genre.name_genre, s_id
                    FROM video
                    JOIN belongs_show ON (s_id = show_belongs)
                    JOIN genre ON (genre._id = genre_belongs)
                    WHERE s_id IS NOT NULL$commonAnd
                )
                GROUP BY _id
                ORDER BY name COLLATE LOCALIZED ASC
            """.trimIndent()
            TvShowViewTab.BY_RATING -> """
                SELECT
                    CAST(s_rating AS int) AS _id,
                    CAST(s_rating AS int) AS name,
                    group_concat(DISTINCT s_id) AS list,
                    count(DISTINCT s_id) AS number
                FROM (
                    SELECT s_id, s_rating
                    FROM video
                    WHERE s_id IS NOT NULL AND s_rating > 0$commonAnd
                )
                GROUP BY name
                ORDER BY _id DESC
            """.trimIndent()
            TvShowViewTab.BY_ALPHA -> """
                SELECT
                    UNICODE(UPPER(SUBSTR($alphaColumn, 1, 1))) AS _id,
                    UPPER(SUBSTR($alphaColumn, 1, 1)) AS name,
                    group_concat(DISTINCT s_id) AS list,
                    count(DISTINCT s_id) AS number
                FROM (
                    SELECT s_id, $alphaColumn
                    FROM video
                    WHERE s_id IS NOT NULL AND $alphaColumn IS NOT NULL$commonAnd
                )
                GROUP BY name
                ORDER BY name COLLATE LOCALIZED ASC
            """.trimIndent()
        }
    }

    // Group by local Monday. Only format the display range once per week. Keep the latest
    // broadcast as the stable bucket ID and all local episode IDs, including alternate files.
    private fun weeklyEpisodes(hideWatched: Boolean): String = """
        SELECT
            MAX(e.aired_episode) AS _id,
            strftime('%Y %m/%d', MAX(e.aired_episode) / 1000, 'unixepoch', 'localtime', '-6 days', 'weekday 1')
                || strftime('-%m/%d', MAX(e.aired_episode) / 1000, 'unixepoch', 'localtime', 'weekday 0') AS name,
            group_concat(e._id) AS list,
            count(*) AS number
        FROM episode AS e
        CROSS JOIN files AS f ON (f._id = e.video_id)
        WHERE e.aired_episode > 0 AND ${VideoQuerySpec.activeFiles(hideWatched)}
        GROUP BY date(e.aired_episode / 1000, 'unixepoch', 'localtime', '-6 days', 'weekday 1')
        ORDER BY MAX(e.aired_episode) DESC
    """.trimIndent()

    internal fun buildAnimeBucketsRawSql(
        tab: AnimeViewTab,
        animeSelection: String,
        hideWatched: Boolean
    ): String? {
        val movieTab = when (tab) {
            AnimeViewTab.BY_GENRE -> MovieViewTab.BY_GENRE
            AnimeViewTab.BY_YEAR -> MovieViewTab.BY_YEAR
            AnimeViewTab.ALL_MOVIES, AnimeViewTab.ALL_SHOWS, AnimeViewTab.COLLECTIONS -> return null
        }
        return buildBucketsRawSql(movieTab, hideWatched, animeSelection = animeSelection)
    }
}
