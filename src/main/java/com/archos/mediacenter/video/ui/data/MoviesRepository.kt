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
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.loader.MoviesLoader
import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.VideoStore
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class MoviesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    private val collectionsRepository = CollectionDetailsRepository(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    suspend fun loadAllCollections(): List<HomeVideoItem> =
        collectionsRepository.loadAllCollections(
            extraMovieWhere = null,
            hideWatched = hideWatched()
        )

    suspend fun loadAllMovies(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            MoviesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryMoviesRawWithRowCount(
            MovieQueries.buildMoviesRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null)
        )?.first ?: queryMovies(MovieQueries.buildAllMoviesSpec(hideWatched = hide, sortOrder = sortOrder))
    }

    suspend fun loadAllMoviesTwoPhase(
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: (List<HomeVideoItem>) -> Unit
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            MoviesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        val (firstBatch, rawCount) = queryMoviesRawWithRowCount(
            MovieQueries.buildMoviesRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = initialLimit)
        ) ?: queryMoviesWithRowCount(VideoQuerySpec.withLimit(MovieQueries.buildAllMoviesSpec(hideWatched = hide, sortOrder = sortOrder), initialLimit))
        if (rawCount < initialLimit) {
            return@withContext firstBatch
        }
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) {
            onInitialBatch(firstBatch)
        }
        currentCoroutineContext().ensureActive()
        queryMoviesRawWithRowCount(
            MovieQueries.buildMoviesRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null)
        )?.first ?: queryMoviesWithRowCount(MovieQueries.buildAllMoviesSpec(hideWatched = hide, sortOrder = sortOrder)).first
    }

    suspend fun loadBuckets(tab: MovieViewTab): List<MovieFilterBucket> = withContext(Dispatchers.IO) {
        if (tab == MovieViewTab.ALL) return@withContext emptyList()
        val alphaCol = if (tab == MovieViewTab.BY_ALPHA) {
            SortUtils.getAlphaBucketColumn(appContext, SortUtils.SortScope.MOVIE)
        } else {
            "m_name"
        }
        val sql = BucketQueries.buildBucketsRawSql(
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
        val sanitizedIds = VideoQuerySpec.sanitizeCsvIds(movieIdsCsv)
        if (sanitizedIds.isEmpty()) return@withContext emptyList()
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            MoviesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryMoviesRawWithRowCount(
            MovieQueries.buildMoviesRawSql(extraWhere = "m._id IN ($sanitizedIds)", hideWatched = hide, sortOrder = sortOrder, limit = null)
        )?.first ?: queryMovies(
            MovieQueries.buildMoviesByIdsSpec(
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
    }
}
