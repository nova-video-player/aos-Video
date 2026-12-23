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

import com.archos.mediacenter.video.browser.loader.AnimesLoader
import com.archos.mediacenter.video.browser.loader.MoviesLoader
import com.archos.mediaprovider.video.VideoStore

internal object MovieQueries {
    internal fun gridMovies(indexed: Boolean) =
        if (indexed) "movie AS m INDEXED BY idx_movie_grid" else "movie AS m"

    // v67 reconciles these paths with the selected artwork. SQLite short-circuits
    // COALESCE, so only missing paths need a lookup in the large artwork tables.
    const val GRID_POSTER = "COALESCE(NULLIF(m.cover_movie, ''), " +
        "(SELECT m_po_large_file FROM movie_posters WHERE _id=m.m_poster_id), m.cover_movie)"
    const val GRID_BACKDROP = "COALESCE(NULLIF(m.backdrop_movie, ''), " +
        "(SELECT m_bd_large_file FROM movie_backdrops WHERE _id=m.m_backdrop_id), m.backdrop_movie)"

    /**
     * Indexed raw SQL starting from `movie` + `files` (skipping all TV episodes and
     * all 4 show/episode tables from the 9-way `video` view).
     */
    internal fun buildMoviesRawSql(
        extraWhere: String?,
        hideWatched: Boolean,
        sortOrder: String = MoviesLoader.DEFAULT_SORT,
        gridOnly: Boolean = false,
        includeCollection: Boolean = false,
        indexed: Boolean = gridOnly
    ): String {
        val extraClause = if (!extraWhere.isNullOrBlank()) " AND ($extraWhere)" else ""
        val where = "${VideoQuerySpec.activeFiles(hideWatched)}$extraClause"
        // Preserve the localized file-title fallback and use the local ID to break ties.
        val order = if (includeCollection) sortOrder else "$sortOrder, m._id"
        val useGridIndex = gridOnly && indexed
        val poster = if (useGridIndex) GRID_POSTER else "COALESCE(mp.m_po_large_file, m.cover_movie)"
        val posterJoin = if (useGridIndex) "" else
            "LEFT JOIN movie_posters AS mp ON (m.m_poster_id = mp._id)"
        val backdropJoin = if (gridOnly) "" else
            "LEFT JOIN movie_backdrops AS mb ON (m.m_backdrop_id = mb._id)"
        val details = if (gridOnly) {
            // VideoCursorMapper requires a plot column even on the poster-only path.
            "'' AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_PLOT}"
        } else """
            m.m_coll_id AS ${VideoStore.Video.VideoColumns.SCRAPER_C_ID},
            m.name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
            m.name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_NAME},
            m.sort_name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_SORT_NAME},
            m.year_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_YEAR},
            m.release_date_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_RELEASE_DATE},
            m.rating_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_RATING},
            mb.m_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
            mb.m_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
            COALESCE(m.plot_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_PLOT}
        """.trimIndent()
        val collectionColumns = if (includeCollection) {
            ", m.${VideoStore.Video.VideoColumns.SCRAPER_M_ACTORS}, c.m_coll_name, c.m_coll_description," +
                " c.m_coll_poster_id, c.m_coll_backdrop_id," +
                " c.m_coll_po_large_file, c.m_coll_po_large_url," +
                " c.m_coll_po_thumb_file, c.m_coll_po_thumb_url," +
                " c.m_coll_bd_large_file, c.m_coll_bd_large_url," +
                " c.m_coll_bd_thumb_file, c.m_coll_bd_thumb_url"
        } else ""
        val collectionJoin = if (includeCollection) {
            "INNER JOIN movie_collection AS c ON (c.m_coll_id = m.m_coll_id)"
        } else ""
        return """
            SELECT
                f.${android.provider.BaseColumns._ID} AS ${android.provider.BaseColumns._ID},
                f.${VideoStore.MediaColumns.DATA} AS ${VideoStore.MediaColumns.DATA},
                COALESCE(m.name_movie, f.${VideoStore.MediaColumns.TITLE}) AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_NAME},
                f.${VideoStore.Video.VideoColumns.BOOKMARK} AS ${VideoStore.Video.VideoColumns.BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK} AS ${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} AS ${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED},
                COALESCE($poster, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_COVER_PATH},
                f.${VideoStore.Video.VideoColumns.DURATION} AS ${VideoStore.Video.VideoColumns.DURATION},
                f.${VideoStore.Video.VideoColumns.SIZE} AS ${VideoStore.Video.VideoColumns.SIZE},
                f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN},
                f.${VideoStore.Video.VideoColumns.CREDITS_START_MS} AS ${VideoStore.Video.VideoColumns.CREDITS_START_MS},
                f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY},
                f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO},
                f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION},
                f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} AS ${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER},
                f.${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL} AS ${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL},
                m.m_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID},
                f.${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE} AS ${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE},
                m._id AS ${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID},
                $details,
                m.sort_name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_SORT_NAME},
                COALESCE(m.year_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_DATE},
                COALESCE(m.rating_movie, '-1') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_RATING},
                COALESCE(m.m_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
                m.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
                f.${android.provider.MediaStore.Video.VideoColumns.HEIGHT} AS ${android.provider.MediaStore.Video.VideoColumns.HEIGHT},
                f.${android.provider.MediaStore.Video.VideoColumns.WIDTH} AS ${android.provider.MediaStore.Video.VideoColumns.WIDTH},
                f.${VideoStore.MediaColumns.DATE_ADDED} AS ${VideoStore.MediaColumns.DATE_ADDED}$collectionColumns
            FROM ${gridMovies(useGridIndex)}
            CROSS JOIN files AS f ON (f._id = m.video_id)
            $collectionJoin
            $posterJoin
            $backdropJoin
            WHERE $where
            ORDER BY $order
        """.trimIndent()
    }

    // Check both IDs so an in-flight rescrape cannot attach another file's artwork.
    const val MOVIE_HERO = "SELECT m.plot_movie, mb.m_bd_large_file, mb.m_bd_large_url " +
        "FROM movie AS m LEFT JOIN movie_backdrops AS mb ON mb._id = m.m_backdrop_id " +
        "WHERE m._id = ? AND m.video_id = ?"

    // Keep release_date_movie out of the hot grid projection. The existing release date
    // index can answer this narrow, on-demand read without touching the poster or plot.
    const val RELEASE_DATES = "SELECT _id, release_date_movie FROM movie WHERE release_date_movie IS NOT NULL"

    internal fun buildAllMoviesSpec(
        hideWatched: Boolean,
        sortOrder: String = MoviesLoader.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val movieFilter = "${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IS NOT NULL"
        val selection = if (base.isEmpty()) movieFilter else "$base AND $movieFilter"
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION + VideoStore.MediaColumns.DATE_ADDED,
            selection = selection,
            sortOrder = sortOrder
        )
    }

    internal fun buildAnimeMoviesSpec(
        animeSelection: String,
        hideWatched: Boolean,
        sortOrder: String = AnimesLoader.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val filter = "${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IS NOT NULL AND $animeSelection"
        val selection = if (base.isEmpty()) filter else "$base AND $filter"
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION + VideoStore.MediaColumns.DATE_ADDED,
            selection = selection,
            sortOrder = sortOrder
        )
    }

    internal fun buildMoviesByIdsSpec(
        movieIdsCsv: String,
        hideWatched: Boolean,
        sortOrder: String = MoviesLoader.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val idsFilter = "${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IN ($movieIdsCsv)"
        val selection = if (base.isEmpty()) idsFilter else "$base AND $idsFilter"
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION + VideoStore.MediaColumns.DATE_ADDED,
            selection = selection,
            sortOrder = sortOrder
        )
    }
}
