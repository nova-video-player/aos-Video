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

import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore

internal object VideoDetailsQueries {
    internal fun buildNextEpisodeRawSql(): String = """
        SELECT
            f.${android.provider.BaseColumns._ID},
            e.season_episode,
            e.number_episode,
            e.name_episode
        FROM episode AS e
        CROSS JOIN files AS f ON (f._id = e.video_id)
        WHERE e.show_episode = ?
          AND ((e.season_episode = ? AND e.number_episode = ?) OR (e.season_episode = ? AND e.number_episode = 1))
          AND ${VideoQuerySpec.ACTIVE_FILE_FILTER}
        ORDER BY e.season_episode ASC, e.number_episode ASC
        LIMIT 1
    """.trimIndent()

    internal fun buildMovieSiblingsRawSql(): String = """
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
            f.${android.provider.MediaStore.Video.VideoColumns.WIDTH} AS ${android.provider.MediaStore.Video.VideoColumns.WIDTH}
        FROM movie AS m
        CROSS JOIN files AS f ON (f._id = m.video_id)
        LEFT JOIN movie_posters AS mp ON (m.m_poster_id = mp._id)
        LEFT JOIN movie_backdrops AS mb ON (m.m_backdrop_id = mb._id)
        WHERE m.m_online_id = ?
          AND ${VideoQuerySpec.ACTIVE_FILE_FILTER}
    """.trimIndent()

    // Use all local shows with this online ID. Constraining show_episode lets SQLite
    // seek the (show, season, episode) index even when several rows describe one show.
    internal fun buildEpisodeSiblingsRawSql(): String = """
        SELECT
            f.${android.provider.BaseColumns._ID} AS ${android.provider.BaseColumns._ID},
            f.${VideoStore.MediaColumns.DATA} AS ${VideoStore.MediaColumns.DATA},
            COALESCE(s.name_show, f.${VideoStore.MediaColumns.TITLE}) AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_NAME},
            f.${VideoStore.Video.VideoColumns.BOOKMARK} AS ${VideoStore.Video.VideoColumns.BOOKMARK},
            f.${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK} AS ${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK},
            f.${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} AS ${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED},
            COALESCE(ep.s_po_large_file, e.cover_episode, sp.s_po_large_file, s.cover_show, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_COVER_PATH},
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
            s._id AS ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID},
            e._id AS ${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID},
            e.name_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_NAME},
            e.season_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON},
            e.number_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE},
            e.picture_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE},
            s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
            sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
            sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
            COALESCE(e.aired_episode, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_DATE},
            COALESCE(e.rating_episode, '-1') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_RATING},
            COALESCE(s.s_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
            COALESCE(e.plot_episode, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_PLOT},
            s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
            f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
            f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
            f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
            f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
            f.${android.provider.MediaStore.Video.VideoColumns.HEIGHT} AS ${android.provider.MediaStore.Video.VideoColumns.HEIGHT},
            f.${android.provider.MediaStore.Video.VideoColumns.WIDTH} AS ${android.provider.MediaStore.Video.VideoColumns.WIDTH}
        FROM episode AS e
        CROSS JOIN files AS f ON (f._id = e.video_id)
        INNER JOIN show AS s ON (s._id = e.show_episode)
        LEFT JOIN show_posters AS ep ON (e.e_poster_id = ep._id)
        LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
        LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
        WHERE e.season_episode = ?
          AND e.number_episode = ?
          AND e.show_episode IN (SELECT _id FROM show WHERE s_online_id = ?)
          AND ${VideoQuerySpec.ACTIVE_FILE_FILTER}
    """.trimIndent()

    /**
     * Matches Classic [MultipleVideoLoader] semantics: groups by `video_online_id > 0`,
     * keeps movie and episode types separate, and always includes the requested `_id`.
     */
    internal fun buildSiblingVersionsSpec(videoId: Long): VideoQuerySpec {
        val idCol = VideoStore.Video.VideoColumns._ID
        val onlineCol = VideoStore.Video.VideoColumns.SCRAPER_VIDEO_ONLINE_ID
        val movieCol = VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID
        val epCol = VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID
        val hideFilter = LoaderUtils.HIDE_USER_HIDDEN_FILTER

        val selection = "$hideFilter AND (" +
            "($onlineCol = (SELECT $onlineCol FROM video WHERE $idCol = ? AND $hideFilter) " +
            "AND $onlineCol > 0 AND (" +
            "($movieCol IS NOT NULL AND (SELECT $movieCol FROM video WHERE $idCol = ?) IS NOT NULL) OR " +
            "($epCol IS NOT NULL AND (SELECT $epCol FROM video WHERE $idCol = ?) IS NOT NULL)" +
            ")) OR $idCol = ?)"
        val arg = videoId.toString()
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION,
            selection = selection,
            selectionArgs = arrayOf(arg, arg, arg, arg)
        )
    }

    /**
     * Matches Classic [NextEpisodeLoader] lookup rules: next episode in current season
     * or S+1 E01, ordered by season, episode LIMIT 1.
     */
    internal fun buildNextEpisodeSpec(
        showId: Long,
        season: Int,
        episode: Int
    ): VideoQuerySpec {
        val base = VideoQuerySpec.baseSelection(hideWatched = false, hideUserHidden = true)
        val showCol = VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID
        val seasonCol = VideoStore.Video.VideoColumns.SCRAPER_E_SEASON
        val epCol = VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE
        val filter = "$showCol=? AND (($seasonCol=? AND $epCol=?) OR ($seasonCol=? AND $epCol=?))"
        val selection = if (base.isEmpty()) filter else "$base AND $filter"
        return VideoQuerySpec(
            projection = VideoQuerySpec.BADGE_PROJECTION,
            selection = selection,
            selectionArgs = arrayOf(
                showId.toString(),
                season.toString(),
                (episode + 1).toString(),
                (season + 1).toString(),
                "1"
            ),
            sortOrder = "$seasonCol, $epCol LIMIT 1"
        )
    }
}
