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

import android.content.Context
import android.net.Uri
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.MoviesLoader
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MoviesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    suspend fun loadAllMovies(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            MoviesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryMoviesRawWithRowCount(
            buildMoviesRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null)
        )?.first ?: queryMovies(buildAllMoviesSpec(hideWatched = hide, sortOrder = sortOrder))
    }

    suspend fun loadAllMoviesTwoPhase(
        initialLimit: Int = INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: (List<HomeVideoItem>) -> Unit
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            MoviesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        val (firstBatch, rawCount) = queryMoviesRawWithRowCount(
            buildMoviesRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = initialLimit)
        ) ?: queryMoviesWithRowCount(withLimit(buildAllMoviesSpec(hideWatched = hide, sortOrder = sortOrder), initialLimit))
        if (rawCount < initialLimit) {
            return@withContext firstBatch
        }
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) {
            onInitialBatch(firstBatch)
        }
        currentCoroutineContext().ensureActive()
        queryMoviesRawWithRowCount(
            buildMoviesRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null)
        )?.first ?: queryMoviesWithRowCount(buildAllMoviesSpec(hideWatched = hide, sortOrder = sortOrder)).first
    }

    suspend fun loadBuckets(tab: MovieViewTab): List<MovieFilterBucket> = withContext(Dispatchers.IO) {
        if (tab == MovieViewTab.ALL) return@withContext emptyList()
        val alphaCol = if (tab == MovieViewTab.BY_ALPHA) {
            SortUtils.getAlphaBucketColumn(appContext, SortUtils.SortScope.MOVIE)
        } else {
            "m_name"
        }
        val sql = buildBucketsRawSql(
            tab = tab,
            hideWatched = hideWatched(),
            alphaColumn = alphaCol
        ) ?: return@withContext emptyList()

        val uri = VideoStore.RAW_QUERY.buildUpon()
            .appendQueryParameter("group", MOVIE_ONLINE_ID_GROUP)
            .build()

        val result = ArrayList<MovieFilterBucket>()
        val cursor = appContext.contentResolver.query(uri, null, sql, null, null)
            ?: return@withContext emptyList()
        cursor.use { c ->
            if (!c.moveToFirst()) return@withContext emptyList()
            val idCol = c.getColumnIndex("_id")
            val nameCol = c.getColumnIndex("name")
            val listCol = c.getColumnIndex("list")
            val countCol = c.getColumnIndex("number")
            do {
                val id = if (idCol >= 0) c.getLong(idCol) else result.size.toLong()
                val rawName = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                val listCsv = if (listCol >= 0) c.getString(listCol).orEmpty() else ""
                val count = if (countCol >= 0) c.getInt(countCol) else 0
                if (rawName.isNotBlank() && listCsv.isNotBlank()) {
                    val label = if (tab == MovieViewTab.BY_RATING) "★ $rawName+" else rawName
                    result.add(
                        MovieFilterBucket(
                            id = id,
                            label = label,
                            movieIdsCsv = listCsv,
                            count = count
                        )
                    )
                }
            } while (c.moveToNext())
        }
        result
    }

    suspend fun loadMoviesForBucket(movieIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitizedIds = sanitizeCsvIds(movieIdsCsv)
        if (sanitizedIds.isEmpty()) return@withContext emptyList()
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            MoviesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryMoviesRawWithRowCount(
            buildMoviesRawSql(extraWhere = "m._id IN ($sanitizedIds)", hideWatched = hide, sortOrder = sortOrder, limit = null)
        )?.first ?: queryMovies(
            buildMoviesByIdsSpec(
                movieIdsCsv = sanitizedIds,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    private fun queryMovies(spec: VideoQuerySpec): List<HomeVideoItem> =
        queryMoviesWithRowCount(spec).first

    private fun queryMoviesRawWithRowCount(rawSql: String): Pair<List<HomeVideoItem>, Int>? {
        val cursor = runCatching {
            appContext.contentResolver.query(VideoStore.RAW_QUERY, null, rawSql, null, null)
        }.getOrNull() ?: return null
        return parseMoviesCursor(cursor)
    }

    private fun queryMoviesWithRowCount(spec: VideoQuerySpec): Pair<List<HomeVideoItem>, Int> {
        val cursor = appContext.contentResolver.query(
            spec.buildUri(),
            spec.projection,
            spec.selection,
            spec.selectionArgs,
            spec.sortOrder
        ) ?: return emptyList<HomeVideoItem>() to 0
        return parseMoviesCursor(cursor)
    }

    private fun parseMoviesCursor(cursor: android.database.Cursor): Pair<List<HomeVideoItem>, Int> {
        val rawRows = ArrayList<Pair<Video, Any?>>()
        var rawRowCount = 0
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList<HomeVideoItem>() to 0
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            val backdropFileCol =
                c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
            val backdropUrlCol =
                c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
            do {
                rawRowCount++
                val obj = runCatching { mapper.bind(c) }.getOrNull()
                if (obj is Video) {
                    val backdropModel = resolveImageModel(
                        filePath = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null,
                        urlOrUri = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
                    )
                    rawRows.add(obj to backdropModel)
                }
            } while (c.moveToNext())
        }
        val selected = VideoBadgeFormatter.selectBestCandidates(
            candidates = rawRows,
            keySelector = { VideoBadgeFormatter.posterGroupKey(it.first) },
            profileSelector = { VideoBadgeFormatter.profileOf(it.first) }
        )
        val items = selected.map { candidate ->
            mapMovieToItem(
                video = candidate.payload.first,
                backdropModel = candidate.payload.second,
                profile = candidate.profile,
                versionCount = candidate.versionCount
            )
        }
        return items to rawRowCount
    }

    private fun mapMovieToItem(
        video: Video,
        backdropModel: Any?,
        profile: VideoQualityProfile,
        versionCount: Int
    ): HomeVideoItem {
        val year = if (video is Movie) video.year else 0
        val rating = if (video is Movie) video.rating else 0f
        val parts = ArrayList<String>(2)
        if (year > 0) parts.add(year.toString())
        if (rating > 0f) parts.add(String.format(Locale.US, "★ %.1f", rating))

        val duration = video.durationMs
        val resume = video.resumeMs
        val progress = if (duration > 0 && resume > 0) {
            (resume.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val posterModel = resolveUriModel(video.posterUri)
        return HomeVideoItem(
            id = video.id,
            title = video.name.orEmpty(),
            subtitle = parts.joinToString(" · "),
            plot = video.descriptionBody.orEmpty(),
            year = year,
            rating = rating,
            posterModel = posterModel,
            backdropModel = backdropModel ?: posterModel,
            progressFraction = progress,
            isWatched = video.isWatched,
            resolutionBadge = profile.resolutionBadge,
            technicalBadges = profile.toTechnicalBadges(versionCount),
            scraperId = if (video is Movie) video.movieId else -1L
        )
    }

    private fun resolveUriModel(uri: Uri?): Any? {
        if (uri == null) return null
        val path = uri.path
        if ((uri.scheme == null || uri.scheme == "file") && !path.isNullOrBlank()) {
            return File(path)
        }
        return uri
    }

    private fun resolveImageModel(filePath: String?, urlOrUri: String?): Any? {
        if (!filePath.isNullOrBlank()) {
            return File(filePath)
        }
        if (!urlOrUri.isNullOrBlank()) return urlOrUri
        return null
    }

    companion object {
        private val MOVIE_ONLINE_ID_GROUP =
            "CASE WHEN ${VideoStore.Video.VideoColumns.SCRAPER_VIDEO_ONLINE_ID}>0 " +
                "THEN ${VideoStore.Video.VideoColumns.SCRAPER_VIDEO_ONLINE_ID} " +
                "ELSE ${VideoStore.Video.VideoColumns._ID} END"

        internal fun sanitizeCsvIds(csv: String): String =
            csv.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.all(Char::isDigit) }
                .distinct()
                .joinToString(",")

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
            val watchedClause = if (hideWatched) {
                " AND (${com.archos.mediaprovider.video.LoaderUtils.HIDE_WATCHED_FILTER})"
            } else {
                ""
            }
            val extraClause = if (!extraWhere.isNullOrBlank()) " AND ($extraWhere)" else ""
            val limitClause = if (limit != null && limit > 0) " LIMIT $limit" else ""
            val collectionColumns = if (includeCollection) {
                ", c.m_coll_name, c.m_coll_description," +
                    " c.m_coll_po_large_file, c.m_coll_po_large_url," +
                    " c.m_coll_bd_large_file, c.m_coll_bd_large_url"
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
                WHERE f.volume_hidden = 0
                  AND f.media_type = 3
                  AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
                  AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))$watchedClause$extraClause
                ORDER BY $sortOrder$limitClause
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

        internal fun buildBucketsRawSql(
            tab: MovieViewTab,
            hideWatched: Boolean,
            alphaColumn: String = "m_name"
        ): String? {
            val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
            val commonAnd = if (base.isEmpty()) "" else " AND $base"
            return when (tab) {
                MovieViewTab.ALL -> null
                MovieViewTab.BY_GENRE -> """
                    SELECT
                        _id,
                        name_genre AS name,
                        group_concat(m_id) AS list,
                        count(DISTINCT m_id) AS number
                    FROM (
                        SELECT genre._id, genre.name_genre, m_id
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
                        group_concat(m_id) AS list,
                        count(DISTINCT m_id) AS number
                    FROM (
                        SELECT m_id, m_year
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
                        group_concat(m_id) AS list,
                        count(DISTINCT m_id) AS number
                    FROM (
                        SELECT m_id, m_rating
                        FROM video
                        WHERE m_id IS NOT NULL AND m_rating > 0$commonAnd
                    )
                    GROUP BY name
                    ORDER BY _id DESC
                """.trimIndent()
                MovieViewTab.BY_ALPHA -> """
                    SELECT
                        UNICODE(SUBSTR($alphaColumn, 1, 1)) AS _id,
                        UPPER(SUBSTR($alphaColumn, 1, 1)) AS name,
                        group_concat(m_id) AS list,
                        count(DISTINCT m_id) AS number
                    FROM (
                        SELECT m_id, $alphaColumn
                        FROM video
                        WHERE m_id IS NOT NULL AND $alphaColumn IS NOT NULL$commonAnd
                        GROUP BY $alphaColumn COLLATE NOCASE
                    )
                    GROUP BY name
                    ORDER BY name COLLATE LOCALIZED ASC
                """.trimIndent()
                MovieViewTab.COLLECTIONS -> """
                    SELECT
                        ${VideoStore.Video.VideoColumns.SCRAPER_C_ID} AS _id,
                        ${VideoStore.Video.VideoColumns.SCRAPER_C_NAME} AS name,
                        group_concat(m_id) AS list,
                        count(DISTINCT m_id) AS number
                    FROM (
                        SELECT
                            m_id,
                            ${VideoStore.Video.VideoColumns.SCRAPER_C_ID},
                            ${VideoStore.Video.VideoColumns.SCRAPER_C_NAME}
                        FROM video
                        WHERE m_id IS NOT NULL
                          AND ${VideoStore.Video.VideoColumns.SCRAPER_C_ID} > 0
                          AND ${VideoStore.Video.VideoColumns.SCRAPER_C_NAME} IS NOT NULL$commonAnd
                    )
                    GROUP BY _id
                    ORDER BY name COLLATE LOCALIZED ASC
                """.trimIndent()
            }
        }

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
    }
}
