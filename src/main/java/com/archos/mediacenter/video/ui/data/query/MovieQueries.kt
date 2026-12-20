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
    /** Same two sort modes as All Movies. Keep artwork, plots and codecs out of the sort. */
    fun movieIndexSql(hideWatched: Boolean, sortOrder: String): String {
        val title = if (sortOrder == MoviesLoader.DEFAULT_SORT) {
            "COALESCE(m.name_movie, f.${VideoStore.MediaColumns.TITLE})"
        } else {
            "m.sort_name_movie"
        }
        return """
            SELECT m._id AS ${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID}, f._id AS _id,
                   m.m_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID}
            FROM movie AS m CROSS JOIN files AS f ON f._id = m.video_id
            WHERE ${VideoQuerySpec.activeFiles(hideWatched)}
            ORDER BY $title COLLATE LOCALIZED ASC, m._id
        """.trimIndent()
    }

    /**
     * Indexed raw SQL starting from `movie` + `files` (skipping all TV episodes and
     * all 4 show/episode tables from the 9-way `video` view).
     */
    internal fun buildMoviesRawSql(
        extraWhere: String?,
        hideWatched: Boolean,
        sortOrder: String = MoviesLoader.DEFAULT_SORT,
        limit: Int? = null,
        includeCollection: Boolean = false
    ): String {
        val extraClause = if (!extraWhere.isNullOrBlank()) " AND ($extraWhere)" else ""
        val limitClause = if (limit != null && limit > 0) " LIMIT $limit" else ""
        val eligible = "${VideoQuerySpec.activeFiles(hideWatched)}$extraClause"
        // The default title needs the file fallback, so SQLite sorts the whole library.
        // Sort narrow eligible rows before joining artwork. Article-free sorting already
        // has an index and can stop at the limit. Use the same tie order on the full read.
        val ordinaryTitle = !includeCollection && sortOrder == MoviesLoader.DEFAULT_SORT
        val order = if (ordinaryTitle) "$sortOrder, m._id" else sortOrder
        val where = if (ordinaryTitle && limitClause.isNotEmpty()) {
            "m._id IN (SELECT m._id FROM movie AS m CROSS JOIN files AS f ON f._id = m.video_id " +
                "WHERE $eligible ORDER BY COALESCE(m.name_movie, f.${VideoStore.MediaColumns.TITLE}) " +
                "COLLATE LOCALIZED ASC, m._id$limitClause)"
        } else eligible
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
                COALESCE(mp.m_po_large_file, m.cover_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_COVER_PATH},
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
                m.m_coll_id AS ${VideoStore.Video.VideoColumns.SCRAPER_C_ID},
                m.name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                m.name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_NAME},
                m.sort_name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_SORT_NAME},
                m.sort_name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_SORT_NAME},
                m.year_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_YEAR},
                m.release_date_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_RELEASE_DATE},
                m.rating_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_M_RATING},
                mb.m_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                mb.m_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                COALESCE(m.year_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_DATE},
                COALESCE(m.rating_movie, '-1') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_RATING},
                COALESCE(m.m_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
                COALESCE(m.plot_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_PLOT},
                m.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
                f.${android.provider.MediaStore.Video.VideoColumns.HEIGHT} AS ${android.provider.MediaStore.Video.VideoColumns.HEIGHT},
                f.${android.provider.MediaStore.Video.VideoColumns.WIDTH} AS ${android.provider.MediaStore.Video.VideoColumns.WIDTH},
                f.${VideoStore.MediaColumns.DATE_ADDED} AS ${VideoStore.MediaColumns.DATE_ADDED}$collectionColumns
            FROM movie AS m
            CROSS JOIN files AS f ON (f._id = m.video_id)
            $collectionJoin
            LEFT JOIN movie_posters AS mp ON (m.m_poster_id = mp._id)
            LEFT JOIN movie_backdrops AS mb ON (m.m_backdrop_id = mb._id)
            WHERE $where
            ORDER BY $order$limitClause
        """.trimIndent()
    }

    internal fun buildAllMoviesSpec(
        hideWatched: Boolean,
        sortOrder: String = MoviesLoader.DEFAULT_SORT
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val movieFilter = "${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IS NOT NULL"
        val selection = if (base.isEmpty()) movieFilter else "$base AND $movieFilter"
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION,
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
            projection = VideoQuerySpec.BADGE_PROJECTION,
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
            projection = VideoQuerySpec.BADGE_PROJECTION,
            selection = selection,
            sortOrder = sortOrder
        )
    }
}
