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
import android.provider.MediaStore
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore

internal object EpisodeQueries {
    internal val SHOW_EPISODES_PROJECTION: Array<String> = VideoLoader.concatTwoStringArrays(
        VideoQuerySpec.BADGE_PROJECTION,
        arrayOf(
            VideoStore.Video.VideoColumns.SCRAPER_S_COVER,
            VideoStore.Video.VideoColumns.SCRAPER_S_PLOT,
            VideoStore.Video.VideoColumns.SCRAPER_S_RATING,
            VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING,
            VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS
        )
    )

    internal fun buildEpisodesByIdsSpec(
        episodeIdsCsv: String,
        hideWatched: Boolean
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
        val idsFilter = "${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID} IN ($episodeIdsCsv)"
        val selection = if (base.isEmpty()) idsFilter else "$base AND $idsFilter"
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION,
            selection = selection,
            sortOrder = "${VideoStore.Video.VideoColumns.SCRAPER_E_AIRED} DESC"
        )
    }

    /**
     * Indexed raw query starting from `episode` (`EPISODE_show_idx` /
     * `(show_episode, season_episode, number_episode)`) instead of scanning the
     * full 9-way LEFT JOIN `video` view from `files`.
     */
    internal fun buildEpisodesRawSql(filterBySeason: Boolean): String {
        val seasonClause = if (filterBySeason) " AND e.season_episode = ?" else ""
        return episodeRows(
            filter = "e.show_episode = ?$seasonClause",
            order = "e.season_episode ASC, e.number_episode ASC",
            includeShowHeader = true
        )
    }

    /** The weekly bucket holds episode row IDs, not file IDs. */
    internal fun buildEpisodesByIdsRawSql(episodeIdsCsv: String, hideWatched: Boolean): String =
        episodeRows(
            filter = "e._id IN (${VideoQuerySpec.sanitizeCsvIds(episodeIdsCsv)})",
            order = "e.aired_episode DESC",
            hideWatched = hideWatched
        )

    private fun episodeRows(
        filter: String,
        order: String,
        hideWatched: Boolean = false,
        includeShowHeader: Boolean = false
    ): String {
        val header = if (includeShowHeader) """
                , COALESCE(sp.s_po_large_file, s.cover_show) AS ${VideoStore.Video.VideoColumns.SCRAPER_S_COVER},
                s.plot_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PLOT},
                s.rating_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_RATING},
                s.s_content_rating AS ${VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING},
                s.s_studios AS ${VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS}
            """.trimIndent().replace("\n", " ") else ""
        return """
            SELECT
                f.${BaseColumns._ID} AS ${BaseColumns._ID},
                f.${VideoStore.MediaColumns.DATA} AS ${VideoStore.MediaColumns.DATA},
                COALESCE(s.name_show, f.${VideoStore.MediaColumns.TITLE}) AS ${VideoLoader.COLUMN_NAME},
                f.${VideoStore.Video.VideoColumns.BOOKMARK} AS ${VideoStore.Video.VideoColumns.BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK} AS ${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} AS ${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED},
                COALESCE(ep.s_po_large_file, e.cover_episode, sp.s_po_large_file, s.cover_show, '') AS ${VideoLoader.COLUMN_COVER_PATH},
                f.${VideoStore.Video.VideoColumns.DURATION} AS ${VideoStore.Video.VideoColumns.DURATION},
                f.${VideoStore.Video.VideoColumns.SIZE} AS ${VideoStore.Video.VideoColumns.SIZE},
                f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN},
                f.${VideoStore.Video.VideoColumns.CREDITS_START_MS} AS ${VideoStore.Video.VideoColumns.CREDITS_START_MS},
                f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY},
                f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO},
                f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION},
                f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} AS ${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER},
                f.${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL} AS ${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL},
                s.s_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID},
                f.${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE} AS ${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE},
                s.s_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_S_ONLINE_ID},
                s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                COALESCE(e.aired_episode, '') AS ${VideoLoader.COLUMN_DATE},
                COALESCE(e.rating_episode, '-1') AS ${VideoLoader.COLUMN_RATING},
                COALESCE(s.s_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
                COALESCE(e.plot_episode, '') AS ${VideoLoader.COLUMN_PLOT},
                s._id AS ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID},
                e._id AS ${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID},
                e.name_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_NAME},
                e.season_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON},
                e.number_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE},
                e.picture_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE},
                s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
                f.${MediaStore.Video.VideoColumns.HEIGHT} AS ${MediaStore.Video.VideoColumns.HEIGHT},
                f.${MediaStore.Video.VideoColumns.WIDTH} AS ${MediaStore.Video.VideoColumns.WIDTH}$header
            FROM episode AS e
            CROSS JOIN files AS f ON (f._id = e.video_id)
            INNER JOIN show AS s ON (s._id = e.show_episode)
            LEFT JOIN show_posters AS ep ON (e.e_poster_id = ep._id)
            LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
            LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
            WHERE $filter
              AND ${VideoQuerySpec.activeFiles(hideWatched)}
            ORDER BY $order
        """.trimIndent()
    }

    internal fun buildEpisodesSpec(showId: Long, seasonNumber: Int?): VideoQuerySpec {
        val selection = if (seasonNumber != null) {
            "${LoaderUtils.HIDE_USER_HIDDEN_FILTER} AND ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}=? AND ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON}=?"
        } else {
            "${LoaderUtils.HIDE_USER_HIDDEN_FILTER} AND ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}=?"
        }
        val args = if (seasonNumber != null) {
            arrayOf(showId.toString(), seasonNumber.toString())
        } else {
            arrayOf(showId.toString())
        }
        val sortOrder = "${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} ASC, ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE} ASC"
        return VideoQuerySpec(
            projection = SHOW_EPISODES_PROJECTION,
            selection = selection,
            selectionArgs = args,
            sortOrder = sortOrder
        )
    }
}
