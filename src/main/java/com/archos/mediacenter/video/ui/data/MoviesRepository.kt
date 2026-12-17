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
        val spec = buildAllMoviesSpec(hideWatched = hideWatched(), sortOrder = sortOrder)
        queryMovies(spec)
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
        val fullSpec = buildAllMoviesSpec(hideWatched = hideWatched(), sortOrder = sortOrder)
        val (firstBatch, rawCount) = queryMoviesWithRowCount(withLimit(fullSpec, initialLimit))
        if (rawCount < initialLimit) {
            return@withContext firstBatch
        }
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) {
            onInitialBatch(firstBatch)
        }
        currentCoroutineContext().ensureActive()
        queryMoviesWithRowCount(fullSpec).first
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
        val spec = buildMoviesByIdsSpec(
            movieIdsCsv = sanitizedIds,
            hideWatched = hideWatched(),
            sortOrder = sortOrder
        )
        queryMovies(spec)
    }

    private fun queryMovies(spec: VideoQuerySpec): List<HomeVideoItem> =
        queryMoviesWithRowCount(spec).first

    private fun queryMoviesWithRowCount(spec: VideoQuerySpec): Pair<List<HomeVideoItem>, Int> {
        val rawRows = ArrayList<Pair<Video, Any?>>()
        var rawRowCount = 0
        val cursor = appContext.contentResolver.query(
            spec.buildUri(),
            spec.projection,
            spec.selection,
            spec.selectionArgs,
            spec.sortOrder
        ) ?: return emptyList<HomeVideoItem>() to 0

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
