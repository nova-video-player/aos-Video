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

import android.net.Uri
import android.os.Environment
import android.provider.BaseColumns
import android.provider.MediaStore
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore

/**
 * Pure query specification for MediaLib ContentResolver queries.
 * Avoids instantiating AndroidX CursorLoaders on the main thread and avoids
 * mutating global LoaderUtils statics by passing filter flags explicitly.
 */
data class VideoQuerySpec(
    val projection: Array<String>,
    val selection: String?,
    val selectionArgs: Array<String>? = null,
    val sortOrder: String? = null,
    val groupBy: String? = null,
    val having: String? = null
) {
    fun buildUri(baseUri: Uri = VideoStore.Video.Media.EXTERNAL_CONTENT_URI): Uri {
        if (groupBy == null && having == null) return baseUri
        val builder = baseUri.buildUpon()
        if (groupBy != null) builder.appendQueryParameter("group", groupBy)
        if (having != null) builder.appendQueryParameter("having", having)
        return builder.build()
    }

    companion object {
        private val COUNT_PROJECTION = arrayOf("count(*)")

        /**
         * Narrowly extends [VideoLoader.mProjection] with stored video/audio codec and
         * probed resolution columns (without heavy Classic DETAIL_LINE_* SQL expressions).
         */
        val BADGE_PROJECTION: Array<String> = VideoLoader.concatTwoStringArrays(
            VideoLoader.mProjection,
            arrayOf(
                VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT,
                VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT,
                VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT,
                VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT,
                MediaStore.Video.VideoColumns.HEIGHT,
                MediaStore.Video.VideoColumns.WIDTH
            )
        )

        private val SMART_GROUP_BY =
            "COALESCE(${VideoStore.Video.VideoColumns.SCRAPER_M_IMDB_ID}, ${VideoStore.Video.VideoColumns.SCRAPER_S_IMDB_ID})"

        private const val WATCHING_UP_NEXT_SELECTION =
            "(" +
                "(s_id IS NOT NULL AND Archos_traktSeen = 0 AND archos_hiddenbyuser = 0 AND (bookmark IS NULL OR bookmark <= 0) AND " +
                "_id IN (SELECT _id FROM (SELECT v._id, ROW_NUMBER() OVER(PARTITION BY v.s_id ORDER BY v.e_season, v.e_episode) as rn FROM video v JOIN ( SELECT s_id, MAX(e_season * 1000 + e_episode) AS max_watched_episode FROM video WHERE Archos_traktSeen = 1 AND archos_hiddenbyuser = 0 GROUP BY s_id ) AS lw ON v.s_id = lw.s_id WHERE v.Archos_traktSeen = 0 AND v.archos_hiddenbyuser = 0 AND (v.e_season * 1000 + v.e_episode) > lw.max_watched_episode ) WHERE rn = 1))" +
                " OR " +
                "(m_coll_id IS NOT NULL AND Archos_traktSeen = 0 AND archos_hiddenbyuser = 0 AND (bookmark IS NULL OR bookmark <= 0) AND " +
                "_id IN (SELECT _id FROM (SELECT v._id, ROW_NUMBER() OVER(PARTITION BY v.m_coll_id ORDER BY v.m_year) as rn FROM video v JOIN ( SELECT m_coll_id, MAX(m_year) AS max_watched_year FROM video WHERE Archos_traktSeen = 1 AND archos_hiddenbyuser = 0 GROUP BY m_coll_id ) AS lw ON v.m_coll_id = lw.m_coll_id WHERE v.Archos_traktSeen = 0 AND v.archos_hiddenbyuser = 0 AND v.m_year > lw.max_watched_year ) WHERE rn = 1))" +
                " OR " +
                "(bookmark > 0 AND Archos_traktSeen = 0 AND archos_hiddenbyuser = 0 AND bookmark != -2)" +
                ")"

        private const val WATCHING_UP_NEXT_SORT =
            "CASE " +
                "WHEN bookmark > 0 AND Archos_traktSeen = 0 THEN 1 " +
                "ELSE 2 " +
                "END, " +
                "CASE " +
                "WHEN bookmark > 0 AND Archos_traktSeen = 0 THEN Archos_lastTimePlayed " +
                "ELSE COALESCE(" +
                "(SELECT lw.Archos_lastTimePlayed FROM video lw WHERE lw.s_id = video.s_id AND lw.Archos_traktSeen = 1 ORDER BY lw.e_season DESC, lw.e_episode DESC LIMIT 1), " +
                "(SELECT lw.Archos_lastTimePlayed FROM video lw WHERE lw.m_coll_id = video.m_coll_id AND lw.Archos_traktSeen = 1 ORDER BY lw.m_year DESC LIMIT 1), " +
                "0" +
                ") " +
                "END DESC, " +
                "s_name, e_season, e_episode, m_name, m_year LIMIT 50"

        internal fun baseSelection(
            hideWatched: Boolean,
            hideUserHidden: Boolean = true
        ): String {
            val parts = ArrayList<String>(2)
            if (hideUserHidden) {
                parts.add(LoaderUtils.HIDE_USER_HIDDEN_FILTER)
            }
            if (hideWatched) {
                parts.add(LoaderUtils.HIDE_WATCHED_FILTER)
            }
            return parts.joinToString(" AND ")
        }

        private fun appendSelection(base: String, extra: String): String {
            return if (base.isEmpty()) extra else "$base AND $extra"
        }

        fun lastAdded(
            hideWatched: Boolean,
            smartRecentlyRows: Boolean,
            hideUserHidden: Boolean = true
        ): VideoQuerySpec {
            val base = baseSelection(hideWatched = hideWatched, hideUserHidden = hideUserHidden)
            val selection = if (smartRecentlyRows) {
                appendSelection(base, "${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED}=0")
            } else {
                base
            }
            val sortOrder = if (smartRecentlyRows) {
                "MAX(${VideoStore.MediaColumns.DATE_ADDED}) DESC, " +
                    "COALESCE(${VideoStore.Video.VideoColumns.SCRAPER_M_RELEASE_DATE}, " +
                    "date(${VideoStore.Video.VideoColumns.SCRAPER_E_AIRED}/1000, 'unixepoch')) DESC LIMIT 50"
            } else {
                "${VideoStore.MediaColumns.DATE_ADDED} DESC LIMIT 50"
            }
            return VideoQuerySpec(
                projection = BADGE_PROJECTION,
                selection = selection,
                sortOrder = sortOrder,
                groupBy = if (smartRecentlyRows) SMART_GROUP_BY else null,
                having = if (smartRecentlyRows) "$SMART_GROUP_BY IS NOT NULL" else null
            )
        }

        fun lastPlayed(
            hideWatched: Boolean,
            smartRecentlyRows: Boolean,
            hideUserHidden: Boolean = true
        ): VideoQuerySpec {
            val base = baseSelection(hideWatched = hideWatched, hideUserHidden = hideUserHidden)
            val selection = appendSelection(
                base,
                "${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED}!=0"
            )
            val sortOrder = if (smartRecentlyRows) {
                "MAX(${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED}) DESC, " +
                    "COALESCE(${VideoStore.Video.VideoColumns.SCRAPER_M_RELEASE_DATE}, " +
                    "date(${VideoStore.Video.VideoColumns.SCRAPER_E_AIRED}/1000, 'unixepoch')) DESC LIMIT 50"
            } else {
                "${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} DESC LIMIT 50"
            }
            val having = if (smartRecentlyRows) {
                "${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} = MAX(${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED})"
            } else {
                null
            }
            return VideoQuerySpec(
                projection = BADGE_PROJECTION,
                selection = selection,
                sortOrder = sortOrder,
                groupBy = if (smartRecentlyRows) SMART_GROUP_BY else null,
                having = having
            )
        }

        fun watchingUpNext(
            hideWatched: Boolean,
            hideUserHidden: Boolean = true
        ): VideoQuerySpec {
            val base = baseSelection(hideWatched = hideWatched, hideUserHidden = hideUserHidden)
            return VideoQuerySpec(
                projection = BADGE_PROJECTION,
                selection = appendSelection(base, WATCHING_UP_NEXT_SELECTION),
                sortOrder = WATCHING_UP_NEXT_SORT
            )
        }

        fun nonScrapedCount(
            hideWatched: Boolean,
            cameraPathArg: String = defaultCameraPathArg(),
            hideUserHidden: Boolean = true
        ): VideoQuerySpec {
            val base = baseSelection(hideWatched = hideWatched, hideUserHidden = hideUserHidden)
            val nonScrapedFilter =
                "${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID} IS NULL AND " +
                    "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} IS NULL AND " +
                    "${VideoStore.MediaColumns.DATA} NOT LIKE ?"
            return VideoQuerySpec(
                projection = COUNT_PROJECTION,
                selection = appendSelection(base, nonScrapedFilter),
                selectionArgs = arrayOf(cameraPathArg)
            )
        }

        fun videoById(videoId: Long): VideoQuerySpec = VideoQuerySpec(
            projection = BADGE_PROJECTION,
            selection = "${BaseColumns._ID}=?",
            selectionArgs = arrayOf(videoId.toString())
        )

        private fun defaultCameraPathArg(): String {
            return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).path + "/Camera/%"
        }
    }
}
