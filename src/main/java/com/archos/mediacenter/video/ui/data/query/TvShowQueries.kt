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

import android.provider.BaseColumns
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries
import com.archos.mediaprovider.video.VideoStore

internal object TvShowQueries {
    // Keep season zero (specials) and count a completed episode once across all visible copies.
    private fun episodeKey(season: String, episode: String) = "(($season << 32) | $episode)"
    private val viewKey = episodeKey(
        VideoStore.Video.VideoColumns.SCRAPER_E_SEASON, VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE
    )
    private val rawKey = episodeKey("e.season_episode", "e.number_episode")

    private fun watchedCount(prefix: String, key: String) =
        "COUNT(DISTINCT CASE WHEN $prefix${VideoStore.Video.VideoColumns.BOOKMARK} = " +
            "${PlayerActivity.LAST_POSITION_END} OR $prefix${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} = 1 " +
            "THEN $key END)"

    private val TVSHOW_PROJECTION = arrayOf(
        VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + " AS " + BaseColumns._ID,
        VideoStore.Video.VideoColumns.SCRAPER_TITLE,
        VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME,
        VideoStore.Video.VideoColumns.SCRAPER_S_COVER,
        VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE,
        VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL,
        VideoStore.Video.VideoColumns.SCRAPER_S_PLOT,
        VideoStore.Video.VideoColumns.SCRAPER_S_RATING,
        VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED,
        "max(${VideoStore.Video.VideoColumns.DATE_ADDED}) AS ${AllTvshowsLoader.SORT_COUMN_LAST_ADDED}",
        "COUNT(DISTINCT ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON}) AS ${AllTvshowsLoader.COLUMN_SEASON_COUNT}",
        "COUNT(DISTINCT $viewKey) AS ${AllTvshowsLoader.COLUMN_EPISODE_COUNT}",
        "${watchedCount("", viewKey)} AS ${AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT}"
    )

    internal fun episodeFiles(indexed: Boolean): String {
        val episodes = if (indexed) " INDEXED BY idx_episode_grid" else ""
        return "FROM episode AS e$episodes CROSS JOIN ${VideoQuerySpec.gridFiles(indexed)} ON (f._id = e.video_id)"
    }

    /** Probe only as far as the first eligible episode per show in previews and buckets. */
    internal fun hasVisibleEpisode(hideWatched: Boolean, indexed: Boolean): String = """
        EXISTS (
            SELECT 1
            ${episodeFiles(indexed)}
            WHERE e.show_episode = s._id AND ${VideoQuerySpec.activeFiles(hideWatched)}
        )
    """.trimIndent()

    internal fun buildTvShowsFastRawSql(
        extraWhere: String?,
        hideWatched: Boolean,
        sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT,
        indexed: Boolean = true
    ): String {
        val extraClause = if (!extraWhere.isNullOrBlank()) " AND ($extraWhere)" else ""
        return """
            SELECT
                s._id AS ${BaseColumns._ID},
                s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_NAME},
                s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME},
                s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_SORT_NAME},
                s.premiered_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED},
                s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                COALESCE(sp.s_po_large_file, s.cover_show) AS ${VideoStore.Video.VideoColumns.SCRAPER_S_COVER},
                sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                s.plot_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PLOT},
                s.rating_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_RATING},
                0 AS ${AllTvshowsLoader.COLUMN_SEASON_COUNT},
                0 AS ${AllTvshowsLoader.COLUMN_EPISODE_COUNT},
                0 AS ${AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT}
            FROM show AS s
            LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
            LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
            WHERE ${hasVisibleEpisode(hideWatched, indexed)}$extraClause
            ORDER BY $sortOrder
        """.trimIndent()
    }

    /**
     * Indexed raw SQL aggregating `episode` + `files` per `show_episode` first (using
     * integer episode keys instead of string concat), then joining `show`, `show_posters`,
     * and `show_backdrops` only once per show (~228 rows instead of once per episode).
     */
    internal fun buildTvShowsRawSql(
        extraWhere: String?,
        hideWatched: Boolean,
        sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT,
        limit: Int? = null,
        showIdsCsv: String? = null,
        indexed: Boolean = true
    ): String {
        // Filtering the outer show rows leaves SQLite materializing counts for every series.
        // Match the leading column of the episode index before GROUP BY. Keep genre names
        // and IDs scoped to the show table, including the legacy localized genre fallback.
        val episodeFilter = buildString {
            if (showIdsCsv != null) append(" AND e.show_episode IN (${VideoQuerySpec.sanitizeCsvIds(showIdsCsv)})")
            if (!extraWhere.isNullOrBlank()) {
                append(" AND e.show_episode IN (SELECT s._id FROM show AS s WHERE ($extraWhere))")
            }
        }
        val limitClause = if (limit != null && limit > 0) " LIMIT $limit" else ""
        // Map max(date_added) sort expression to the pre-aggregated column.
        val mappedSort = sortOrder
            .replace("max(date_added)", "agg.max_date_added", ignoreCase = true)
        return """
            SELECT
                s._id AS ${BaseColumns._ID},
                s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_NAME},
                s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME},
                s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_SORT_NAME},
                s.premiered_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED},
                s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                COALESCE(sp.s_po_large_file, s.cover_show) AS ${VideoStore.Video.VideoColumns.SCRAPER_S_COVER},
                sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                s.plot_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PLOT},
                s.rating_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_RATING},
                agg.max_date_added AS ${AllTvshowsLoader.SORT_COUMN_LAST_ADDED},
                agg.season_count AS ${AllTvshowsLoader.COLUMN_SEASON_COUNT},
                agg.episode_count AS ${AllTvshowsLoader.COLUMN_EPISODE_COUNT},
                agg.episode_watched_count AS ${AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT}
            FROM (
                SELECT
                    e.show_episode AS show_id,
                    COUNT(DISTINCT e.season_episode) AS season_count,
                    COUNT(DISTINCT $rawKey) AS episode_count,
                    ${watchedCount("f.", rawKey)} AS episode_watched_count,
                    MAX(f.${VideoStore.MediaColumns.DATE_ADDED}) AS max_date_added
                ${episodeFiles(indexed)}
                WHERE ${VideoQuerySpec.activeFiles(hideWatched)}$episodeFilter
                GROUP BY e.show_episode
            ) AS agg
            INNER JOIN show AS s ON (s._id = agg.show_id)
            LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
            LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
            ORDER BY $mappedSort$limitClause
        """.trimIndent()
    }

    internal fun buildAllTvShowsSpec(
        hideWatched: Boolean,
        sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val showFilter = "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} > '0'"
        val where = if (base.isEmpty()) showFilter else "$base AND $showFilter"
        return VideoQuerySpec(
            projection = TVSHOW_PROJECTION,
            selection = "$where) GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}",
            sortOrder = sortOrder
        )
    }

    internal fun buildTvShowsByIdsSpec(
        showIdsCsv: String,
        hideWatched: Boolean,
        sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val idsFilter = "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} IN ($showIdsCsv)"
        val where = if (base.isEmpty()) idsFilter else "$base AND $idsFilter"
        return VideoQuerySpec(
            projection = TVSHOW_PROJECTION,
            selection = "$where) GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}",
            sortOrder = sortOrder
        )
    }

    internal fun buildAnimeShowsSpec(
        animeSelection: String,
        hideWatched: Boolean,
        sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val filter = "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} > '0' AND $animeSelection"
        val where = if (base.isEmpty()) filter else "$base AND $filter"
        return VideoQuerySpec(
            projection = TVSHOW_PROJECTION,
            selection = "$where) GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}",
            sortOrder = sortOrder
        )
    }
}
