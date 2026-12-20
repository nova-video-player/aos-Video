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
import android.provider.BaseColumns
import android.util.Log
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader
import com.archos.mediacenter.video.browser.loader.AnimesLoader
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries
import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.TvShowQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.GenreUtils
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class TvShowsAndAnimesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    private val collectionsRepository = CollectionDetailsRepository(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    suspend fun loadAllAnimeCollections(): List<HomeVideoItem> =
        collectionsRepository.loadAllCollections(
            extraMovieWhere = GenreUtils.getAnimeSelection(appContext, false, true),
            hideWatched = hideWatched()
        )

    // --- TV Shows ---

    suspend fun loadAllTvShows(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val rawSql = TvShowQueries.buildTvShowsRawSql(
            extraWhere = null,
            hideWatched = hideWatched(),
            sortOrder = sortOrder,
            limit = null
        )
        queryTvShowsRaw(rawSql) ?: queryTvShows(
            TvShowQueries.buildAllTvShowsSpec(hideWatched = hideWatched(), sortOrder = sortOrder)
        )
    }

    suspend fun loadAllTvShowsTwoPhase(
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: (List<HomeVideoItem>) -> Unit
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val hide = hideWatched()
        if (!sortOrder.contains("date_added", ignoreCase = true)) {
            val fastShows = queryTvShowsRaw(
                rawSql = TvShowQueries.buildTvShowsFastRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder),
                label = "fastAllShows"
            )
            if (!fastShows.isNullOrEmpty()) {
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Main.immediate) {
                    onInitialBatch(fastShows)
                }
                currentCoroutineContext().ensureActive()
                return@withContext queryTvShowsRaw(
                    rawSql = TvShowQueries.buildTvShowsRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null),
                    label = "fullAllShows"
                ) ?: fastShows
            }
        }
        queryTvShowsRaw(
            rawSql = TvShowQueries.buildTvShowsRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null),
            label = "fullAllShows"
        )?.let { return@withContext it }

        val fullSpec = TvShowQueries.buildAllTvShowsSpec(hideWatched = hide, sortOrder = sortOrder)
        val firstBatch = queryTvShows(VideoQuerySpec.withLimit(fullSpec, initialLimit))
        if (firstBatch.size < initialLimit) {
            return@withContext firstBatch
        }
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) {
            onInitialBatch(firstBatch)
        }
        currentCoroutineContext().ensureActive()
        queryTvShows(fullSpec)
    }

    suspend fun loadTvShowBuckets(tab: TvShowViewTab): List<MovieFilterBucket> = withContext(Dispatchers.IO) {
        val alphaCol = if (tab == TvShowViewTab.BY_ALPHA) {
            SortUtils.getAlphaBucketColumn(appContext, SortUtils.SortScope.SHOW)
        } else {
            "s_name"
        }
        val sql = BucketQueries.buildTvShowBucketsRawSql(
            tab = tab,
            hideWatched = hideWatched(),
            alphaColumn = alphaCol
        ) ?: return@withContext emptyList()
        queryBuckets(sql, isRatingTab = tab == TvShowViewTab.BY_RATING)
    }

    suspend fun loadTvShowsForBucket(showIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitized = VideoQuerySpec.sanitizeCsvIds(showIdsCsv)
        if (sanitized.isEmpty()) return@withContext emptyList()
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val hide = hideWatched()
        val rawSql = TvShowQueries.buildTvShowsRawSql(
            extraWhere = "s._id IN ($sanitized)",
            hideWatched = hide,
            sortOrder = sortOrder,
            limit = null
        )
        queryTvShowsRaw(rawSql) ?: queryTvShows(
            TvShowQueries.buildTvShowsByIdsSpec(
                showIdsCsv = sanitized,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun loadEpisodesForBucket(episodeIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitized = VideoQuerySpec.sanitizeCsvIds(episodeIdsCsv)
        if (sanitized.isEmpty()) return@withContext emptyList()
        val spec = EpisodeQueries.buildEpisodesByIdsSpec(
            episodeIdsCsv = sanitized,
            hideWatched = hideWatched()
        )
        queryVideos(spec)
    }

    // --- Animations ---

    suspend fun loadAllAnimeMovies(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val animeSelection = GenreUtils.getAnimeSelection(appContext, false, true)
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            AnimesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryVideosRawWithRowCount(
            MovieQueries.buildMoviesRawSql(
                extraWhere = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = null
            )
        )?.first ?: queryVideos(
            MovieQueries.buildAnimeMoviesSpec(
                animeSelection = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun loadAllAnimeMoviesTwoPhase(
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: (List<HomeVideoItem>) -> Unit
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val animeSelection = GenreUtils.getAnimeSelection(appContext, false, true)
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            AnimesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        val (firstBatch, rawCount) = queryVideosRawWithRowCount(
            MovieQueries.buildMoviesRawSql(
                extraWhere = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = initialLimit
            )
        ) ?: queryVideosWithRowCount(
            VideoQuerySpec.withLimit(
                MovieQueries.buildAnimeMoviesSpec(animeSelection = animeSelection, hideWatched = hide, sortOrder = sortOrder),
                initialLimit
            )
        )
        if (rawCount < initialLimit) {
            return@withContext firstBatch
        }
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) {
            onInitialBatch(firstBatch)
        }
        currentCoroutineContext().ensureActive()
        queryVideosRawWithRowCount(
            MovieQueries.buildMoviesRawSql(
                extraWhere = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = null
            )
        )?.first ?: queryVideosWithRowCount(
            MovieQueries.buildAnimeMoviesSpec(animeSelection = animeSelection, hideWatched = hide, sortOrder = sortOrder)
        ).first
    }

    suspend fun loadAllAnimeShows(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val animeSelection = GenreUtils.getAnimeSelection(appContext, true, true)
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val hide = hideWatched()
        val rawSql = TvShowQueries.buildTvShowsRawSql(
            extraWhere = animeSelection,
            hideWatched = hide,
            sortOrder = sortOrder,
            limit = null
        )
        queryTvShowsRaw(rawSql) ?: queryTvShows(
            TvShowQueries.buildAnimeShowsSpec(
                animeSelection = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun loadAllAnimeShowsTwoPhase(
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: (List<HomeVideoItem>) -> Unit
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val animeSelection = GenreUtils.getAnimeSelection(appContext, true, true)
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val hide = hideWatched()
        if (!sortOrder.contains("date_added", ignoreCase = true)) {
            val fastShows = queryTvShowsRaw(
                rawSql = TvShowQueries.buildTvShowsFastRawSql(extraWhere = animeSelection, hideWatched = hide, sortOrder = sortOrder),
                label = "fastAnimeShows"
            )
            if (!fastShows.isNullOrEmpty()) {
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Main.immediate) {
                    onInitialBatch(fastShows)
                }
                currentCoroutineContext().ensureActive()
                return@withContext queryTvShowsRaw(
                    rawSql = TvShowQueries.buildTvShowsRawSql(extraWhere = animeSelection, hideWatched = hide, sortOrder = sortOrder, limit = null),
                    label = "fullAnimeShows"
                ) ?: fastShows
            }
        }
        queryTvShowsRaw(
            rawSql = TvShowQueries.buildTvShowsRawSql(extraWhere = animeSelection, hideWatched = hide, sortOrder = sortOrder, limit = null),
            label = "fullAnimeShows"
        )?.let { return@withContext it }

        val fullSpec = TvShowQueries.buildAnimeShowsSpec(animeSelection = animeSelection, hideWatched = hide, sortOrder = sortOrder)
        val firstBatch = queryTvShows(VideoQuerySpec.withLimit(fullSpec, initialLimit))
        if (firstBatch.size < initialLimit) {
            return@withContext firstBatch
        }
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main.immediate) {
            onInitialBatch(firstBatch)
        }
        currentCoroutineContext().ensureActive()
        queryTvShows(fullSpec)
    }

    suspend fun loadAnimeBuckets(tab: AnimeViewTab): List<MovieFilterBucket> = withContext(Dispatchers.IO) {
        val animeSelection = GenreUtils.getAnimeSelection(appContext, false, true)
        val sql = BucketQueries.buildAnimeBucketsRawSql(
            tab = tab,
            animeSelection = animeSelection,
            hideWatched = hideWatched()
        ) ?: return@withContext emptyList()
        queryBuckets(sql, isRatingTab = false)
    }

    suspend fun loadAnimeMoviesForBucket(movieIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitized = VideoQuerySpec.sanitizeCsvIds(movieIdsCsv)
        if (sanitized.isEmpty()) return@withContext emptyList()
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            AnimesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryVideosRawWithRowCount(
            MovieQueries.buildMoviesRawSql(
                extraWhere = "m._id IN ($sanitized)",
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = null
            )
        )?.first ?: queryVideos(
            MovieQueries.buildMoviesByIdsSpec(
                movieIdsCsv = sanitized,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    // --- Cursor execution ---

    private fun queryBuckets(sql: String, isRatingTab: Boolean): List<MovieFilterBucket> {
        val uri = VideoStore.RAW_QUERY.buildUpon()
            .appendQueryParameter("group", ONLINE_ID_GROUP)
            .build()
        val result = ArrayList<MovieFilterBucket>()
        val cursor = appContext.contentResolver.query(uri, null, sql, null, null)
            ?: return emptyList()
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList()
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
                    val label = if (isRatingTab) "★ $rawName+" else rawName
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
        return result
    }

    private fun queryTvShowsRaw(rawSql: String, label: String = "tvShows"): List<HomeVideoItem>? {
        val cursor = runCatching {
            appContext.contentResolver.query(VideoStore.RAW_QUERY, null, rawSql, null, null)
        }.onFailure { err ->
            Log.w("TvShowsRepo", "queryTvShowsRaw($label) failed, falling back: ${err.message}")
        }.getOrNull() ?: return null
        return parseTvShowCursor(cursor)
    }

    private fun queryTvShows(spec: VideoQuerySpec): List<HomeVideoItem> {
        val cursor = appContext.contentResolver.query(
            spec.buildUri(),
            spec.projection,
            spec.selection,
            spec.selectionArgs,
            spec.sortOrder
        ) ?: return emptyList()
        return parseTvShowCursor(cursor)
    }

    private fun parseTvShowCursor(cursor: android.database.Cursor): List<HomeVideoItem> {
        val result = ArrayList<HomeVideoItem>()
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList()
            val idCol = c.getColumnIndex(BaseColumns._ID)
            val titleCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_TITLE)
            val coverCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_COVER)
            val backdropFileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
            val backdropUrlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
            val plotCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PLOT)
            val ratingCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_RATING)
            val seasonCountCol = c.getColumnIndex(AllTvshowsLoader.COLUMN_SEASON_COUNT)
            val episodeCountCol = c.getColumnIndex(AllTvshowsLoader.COLUMN_EPISODE_COUNT)
            val watchedCountCol = c.getColumnIndex(AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT)
            do {
                val id = if (idCol >= 0) c.getLong(idCol) else continue
                val title = if (titleCol >= 0) c.getString(titleCol).orEmpty() else ""
                val coverPath = if (coverCol >= 0) c.getString(coverCol) else null
                val backdropFile = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null
                val backdropUrl = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
                val plot = if (plotCol >= 0) c.getString(plotCol).orEmpty() else ""
                val rating = if (ratingCol >= 0) c.getFloat(ratingCol) else 0f
                val seasons = if (seasonCountCol >= 0) c.getInt(seasonCountCol) else 0
                val episodes = if (episodeCountCol >= 0) c.getInt(episodeCountCol) else 0
                val watched = if (watchedCountCol >= 0) c.getInt(watchedCountCol) else 0

                val parts = ArrayList<String>(2)
                if (seasons > 0 && episodes > 0) {
                    parts.add("${seasons}S · ${episodes}E")
                } else if (episodes > 0) {
                    parts.add("${episodes}E")
                }
                if (rating > 0f) {
                    parts.add(String.format(Locale.US, "★ %.1f", rating))
                }
                val posterModel = resolveImageModel(coverPath, null)
                val backdropModel = resolveImageModel(backdropFile, backdropUrl) ?: posterModel
                val progress = if (episodes > 0 && watched > 0 && watched < episodes) {
                    (watched.toFloat() / episodes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                result.add(
                    HomeVideoItem(
                        id = id,
                        title = title,
                        subtitle = parts.joinToString(" · "),
                        plot = plot,
                        year = 0,
                        rating = rating,
                        posterModel = posterModel,
                        backdropModel = backdropModel,
                        progressFraction = progress,
                        isWatched = episodes > 0 && watched >= episodes,
                        resolutionBadge = null,
                        isTvShow = true,
                        scraperId = id
                    )
                )
            } while (c.moveToNext())
        }
        return result
    }

    private fun queryVideos(spec: VideoQuerySpec): List<HomeVideoItem> =
        queryVideosWithRowCount(spec).first

    private fun queryVideosRawWithRowCount(rawSql: String): Pair<List<HomeVideoItem>, Int>? {
        val cursor = runCatching {
            appContext.contentResolver.query(VideoStore.RAW_QUERY, null, rawSql, null, null)
        }.getOrNull() ?: return null
        return parseVideosCursor(cursor)
    }

    private fun queryVideosWithRowCount(spec: VideoQuerySpec): Pair<List<HomeVideoItem>, Int> {
        val cursor = appContext.contentResolver.query(
            spec.buildUri(),
            spec.projection,
            spec.selection,
            spec.selectionArgs,
            spec.sortOrder
        ) ?: return emptyList<HomeVideoItem>() to 0
        return parseVideosCursor(cursor)
    }

    private fun parseVideosCursor(cursor: android.database.Cursor): Pair<List<HomeVideoItem>, Int> {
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
            mapVideoToItem(
                video = candidate.payload.first,
                backdropModel = candidate.payload.second,
                profile = candidate.profile,
                versionCount = candidate.versionCount
            )
        }
        return items to rawRowCount
    }

    private fun mapVideoToItem(
        video: Video,
        backdropModel: Any?,
        profile: VideoQualityProfile,
        versionCount: Int
    ): HomeVideoItem {
        val title: String
        val subtitle: String
        var year = 0
        var rating = 0f

        when (video) {
            is Episode -> {
                title = video.showName?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
                val epCode = String.format(Locale.US, "S%02dE%02d", video.seasonNumber, video.episodeNumber)
                val epName = video.episodeName?.takeIf { it.isNotBlank() }
                subtitle = if (epName != null) "$epCode · $epName" else epCode
            }
            is Movie -> {
                title = video.name.orEmpty()
                year = video.year
                rating = video.rating
                val parts = ArrayList<String>(2)
                if (year > 0) parts.add(year.toString())
                if (rating > 0f) parts.add(String.format(Locale.US, "★ %.1f", rating))
                subtitle = parts.joinToString(" · ")
            }
            else -> {
                title = video.name.orEmpty()
                subtitle = ""
            }
        }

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
            title = title,
            subtitle = subtitle,
            plot = video.descriptionBody.orEmpty(),
            year = year,
            rating = rating,
            posterModel = posterModel,
            backdropModel = backdropModel ?: posterModel,
            progressFraction = progress,
            isWatched = video.isWatched,
            resolutionBadge = profile.resolutionBadge,
            technicalBadges = profile.toTechnicalBadges(versionCount),
            isTvShow = false,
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
        private val ONLINE_ID_GROUP =
            "CASE WHEN ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID}>0 " +
                "THEN ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID} " +
                "ELSE ${VideoStore.Video.VideoColumns._ID} END"
    }
}
