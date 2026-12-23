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
        internal fun sanitizeCsvIds(csv: String): String =
            csv.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.all(Char::isDigit) }
                .distinct()
                .joinToString(",")

        internal const val INITIAL_LIBRARY_BATCH_LIMIT = 48

        internal fun withLimit(spec: VideoQuerySpec, limit: Int): VideoQuerySpec {
            if (limit <= 0) return spec
            val baseSort = spec.sortOrder?.trim().orEmpty()
            val limitedSort = when {
                baseSort.isEmpty() -> "LIMIT $limit"
                baseSort.contains("LIMIT", ignoreCase = true) -> baseSort
                else -> "$baseSort LIMIT $limit"
            }
            return spec.copy(sortOrder = limitedSort)
        }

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

        // For counts and visibility probes. Movie cards also need technical data
        // from the file record, so leave that lookup to the planner.
        internal fun gridFiles(indexed: Boolean) =
            if (indexed) "files AS f INDEXED BY idx_files_grid" else "files AS f"

        internal const val ACTIVE_FILE_FILTER =
            "f.volume_hidden = 0 AND f.media_type = 3 AND f.Archos_hiddenByUser = 0 AND " +
                "(f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))"

        /** Raw queries must use f for files. The video view applies volume, media and SMB checks itself. */
        internal fun activeFiles(hideWatched: Boolean): String =
            if (hideWatched) "$ACTIVE_FILE_FILTER AND (${LoaderUtils.HIDE_WATCHED_FILTER})" else ACTIVE_FILE_FILTER

        private const val WATCHING_UP_NEXT_SELECTION =
            "(" +
                "_id IN (SELECT _id FROM (" +
                    "SELECT f._id, ROW_NUMBER() OVER(PARTITION BY e.show_episode ORDER BY e.season_episode, e.number_episode) AS rn " +
                    "FROM episode e " +
                    "INNER JOIN files f ON f._id = e.video_id " +
                    "INNER JOIN (" +
                        "SELECT e2.show_episode, MAX(e2.season_episode * 1000 + e2.number_episode) AS max_watched_episode " +
                        "FROM episode e2 INNER JOIN files f2 ON f2._id = e2.video_id " +
                        "WHERE f2.Archos_traktSeen = 1 AND f2.Archos_hiddenByUser = 0 AND f2.volume_hidden = 0 AND f2.media_type = 3 " +
                        "GROUP BY e2.show_episode" +
                    ") AS lw ON e.show_episode = lw.show_episode " +
                    "WHERE $ACTIVE_FILE_FILTER AND f.Archos_traktSeen = 0 AND (f.bookmark IS NULL OR f.bookmark <= 0) " +
                    "AND (e.season_episode * 1000 + e.number_episode) > lw.max_watched_episode" +
                ") WHERE rn = 1)" +
                " OR " +
                "_id IN (SELECT _id FROM (" +
                    "SELECT f._id, ROW_NUMBER() OVER(PARTITION BY m.m_coll_id ORDER BY m.year_movie) AS rn " +
                    "FROM movie m " +
                    "INNER JOIN files f ON f._id = m.video_id " +
                    "INNER JOIN (" +
                        "SELECT m2.m_coll_id, MAX(m2.year_movie) AS max_watched_year " +
                        "FROM movie m2 INNER JOIN files f2 ON f2._id = m2.video_id " +
                        "WHERE m2.m_coll_id IS NOT NULL AND f2.Archos_traktSeen = 1 AND f2.Archos_hiddenByUser = 0 AND f2.volume_hidden = 0 AND f2.media_type = 3 " +
                        "GROUP BY m2.m_coll_id" +
                    ") AS lw ON m.m_coll_id = lw.m_coll_id " +
                    "WHERE $ACTIVE_FILE_FILTER AND f.Archos_traktSeen = 0 AND (f.bookmark IS NULL OR f.bookmark <= 0) " +
                    "AND m.year_movie > lw.max_watched_year" +
                ") WHERE rn = 1)" +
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
                "(SELECT f.Archos_lastTimePlayed FROM episode e INNER JOIN files f ON f._id = e.video_id WHERE e.show_episode = video.s_id AND f.Archos_traktSeen = 1 ORDER BY e.season_episode DESC, e.number_episode DESC LIMIT 1), " +
                "(SELECT f.Archos_lastTimePlayed FROM movie m INNER JOIN files f ON f._id = m.video_id WHERE m.m_coll_id = video.m_coll_id AND f.Archos_traktSeen = 1 ORDER BY m.year_movie DESC LIMIT 1), " +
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

        private const val DATE_ADDED = VideoStore.MediaColumns.DATE_ADDED
        private val RELEASE_ORDER =
            "COALESCE(${VideoStore.Video.VideoColumns.SCRAPER_M_RELEASE_DATE}, " +
                "date(${VideoStore.Video.VideoColumns.SCRAPER_E_AIRED}/1000, 'unixepoch')) DESC"

        private val SMART_ADDED_TIES = "$RELEASE_ORDER, $SMART_GROUP_BY"
        internal const val LAST_ADDED_LIMIT = 50
        private const val RECENT_FILE_WINDOW = 2048

        /**
         * Find the newest IMDb groups without joining artwork for every file. The window
         * sets a date floor, not a row limit: keep every tie, even across a bulk import.
         * Once 50 groups qualify, no older file can change a winner or its MAX date.
         * A missing cutoff (small library) or too few groups requires the full query.
         */
        internal fun recentSmartAddedSql(hideWatched: Boolean): String {
            // Repeat the partial-index predicate in both scans for older SQLite planners.
            val files = "files f INDEXED BY idx_video_date_added"
            val eligible = "f.date_added IS NOT NULL AND ${activeFiles(hideWatched)} AND f.Archos_lastTimePlayed=0"
            val cutoff = "SELECT f.date_added FROM $files WHERE $eligible " +
                "ORDER BY f.date_added DESC LIMIT 1 OFFSET ${RECENT_FILE_WINDOW - 1}"
            val picks = "SELECT f.local_id AS chosen FROM $files " +
                "LEFT JOIN movie m ON m.video_id=f._id " +
                "LEFT JOIN episode e ON e.video_id=f._id " +
                "LEFT JOIN show s ON s._id=e.show_episode " +
                "WHERE $eligible AND f._id IS NOT NULL AND f.date_added >= ($cutoff) " +
                "GROUP BY $SMART_GROUP_BY HAVING $SMART_GROUP_BY IS NOT NULL " +
                "ORDER BY MAX(f.date_added) DESC, " +
                "COALESCE(m.release_date_movie, date(e.aired_episode/1000, 'unixepoch')) DESC, " +
                "$SMART_GROUP_BY LIMIT $LAST_ADDED_LIMIT"
            return HomeCardQueries.added(picks, SMART_ADDED_TIES)
        }

        // Standard row and full-library fallback for smart rows, including undated entries.
        internal fun lastAddedRawSql(hideWatched: Boolean, smartRecentlyRows: Boolean): String {
            if (!smartRecentlyRows) {
                val files = "SELECT f.local_id AS chosen FROM files f WHERE ${activeFiles(hideWatched)} " +
                    "AND f._id IS NOT NULL ORDER BY $DATE_ADDED DESC, f._id LIMIT $LAST_ADDED_LIMIT"
                return HomeCardQueries.added(files, "_id")
            }
            val spec = lastAdded(hideWatched, smartRecentlyRows = true)
            val picks = "SELECT _id FROM video WHERE ${spec.selection} GROUP BY ${spec.groupBy} " +
                "HAVING ${spec.having} ORDER BY ${spec.sortOrder}"
            // Preserve IMDb key order on ties when looking the full set of winners up again.
            return "SELECT ${BADGE_PROJECTION.joinToString(", ")} FROM video WHERE _id IN ($picks) " +
                "ORDER BY $DATE_ADDED DESC, $SMART_ADDED_TIES"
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
                "MAX($DATE_ADDED) DESC, $SMART_ADDED_TIES LIMIT $LAST_ADDED_LIMIT"
            } else {
                "$DATE_ADDED DESC LIMIT $LAST_ADDED_LIMIT"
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

        internal fun nonScrapedCountSql(hideWatched: Boolean, indexed: Boolean = true) =
            "SELECT COUNT(*) " + nonScrapedFiles(hideWatched, indexed)

        // The Home badge and the browser must agree, including never-attempted files.
        private fun nonScrapedFiles(hideWatched: Boolean, indexed: Boolean): String {
            val index = if (indexed) " INDEXED BY files_scraper_idx" else ""
            return """
                FROM files f$index
                WHERE ${activeFiles(hideWatched)}
                  AND (f.${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_ID} IS NULL OR f.${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_ID} <= 0)
                  AND f.${VideoStore.MediaColumns.DATA} NOT LIKE ?
            """.trimIndent()
        }

        // Supply the plain Video branch of VideoCursorMapper without joining movie, show
        // or artwork tables. Pick one stored thumbnail even if several sizes exist.
        internal fun nonScrapedVideosSql(hideWatched: Boolean, indexed: Boolean): String = """
            SELECT f._id, f._data, COALESCE(f.archos_title, f.title) AS name,
                   f.date_added, f._size, f.duration, f.bookmark, f.Archos_lastTimePlayed,
                   f.Archos_traktSeen, f.Archos_traktLibrary, f.credits_start_ms,
                   f.Archos_hiddenByUser, f.subtitle_count_ext, f.Archos_videoStereo,
                   f.Archos_videoDefinition, f.width, f.height, f.Archos_bestAudiotrackFormat,
                   f.Archos_calculatedVideoFormat, f.Archos_guessedAudioFormat, f.Archos_guessedVideoFormat,
                   f.ArchosMediaScraper_id, 0 AS ArchosMediaScraper_type,
                   (SELECT t._data FROM videothumbnails t WHERE t.video_id = f._id
                    AND t._data LIKE '/%' LIMIT 1) AS cover
            ${nonScrapedFiles(hideWatched, indexed)}
            ORDER BY name COLLATE LOCALIZED, f._id
        """.trimIndent()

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
