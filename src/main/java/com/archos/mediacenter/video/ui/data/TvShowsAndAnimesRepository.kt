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
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader
import com.archos.mediacenter.video.browser.loader.AnimesLoader
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieFilterBucket
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.GenreUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class TvShowsAndAnimesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    // --- TV Shows ---

    suspend fun loadAllTvShows(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val rawSql = buildTvShowsRawSql(
            extraWhere = null,
            hideWatched = hideWatched(),
            sortOrder = sortOrder,
            limit = null
        )
        queryTvShowsRaw(rawSql) ?: queryTvShows(
            buildAllTvShowsSpec(hideWatched = hideWatched(), sortOrder = sortOrder)
        )
    }

    suspend fun loadAllTvShowsTwoPhase(
        initialLimit: Int = MoviesRepository.INITIAL_LIBRARY_BATCH_LIMIT,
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
                rawSql = buildTvShowsFastRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder),
                label = "fastAllShows"
            )
            if (!fastShows.isNullOrEmpty()) {
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Main.immediate) {
                    onInitialBatch(fastShows)
                }
                currentCoroutineContext().ensureActive()
                return@withContext queryTvShowsRaw(
                    rawSql = buildTvShowsRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null),
                    label = "fullAllShows"
                ) ?: fastShows
            }
        }
        queryTvShowsRaw(
            rawSql = buildTvShowsRawSql(extraWhere = null, hideWatched = hide, sortOrder = sortOrder, limit = null),
            label = "fullAllShows"
        )?.let { return@withContext it }

        val fullSpec = buildAllTvShowsSpec(hideWatched = hide, sortOrder = sortOrder)
        val firstBatch = queryTvShows(MoviesRepository.withLimit(fullSpec, initialLimit))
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
        val sql = buildTvShowBucketsRawSql(
            tab = tab,
            hideWatched = hideWatched(),
            alphaColumn = alphaCol
        ) ?: return@withContext emptyList()
        queryBuckets(sql, isRatingTab = tab == TvShowViewTab.BY_RATING)
    }

    suspend fun loadTvShowsForBucket(showIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitized = MoviesRepository.sanitizeCsvIds(showIdsCsv)
        if (sanitized.isEmpty()) return@withContext emptyList()
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.SHOW,
            TvshowSortOrderEntries.DEFAULT_SORT
        )
        val hide = hideWatched()
        val rawSql = buildTvShowsRawSql(
            extraWhere = "s._id IN ($sanitized)",
            hideWatched = hide,
            sortOrder = sortOrder,
            limit = null
        )
        queryTvShowsRaw(rawSql) ?: queryTvShows(
            buildTvShowsByIdsSpec(
                showIdsCsv = sanitized,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun loadEpisodesForBucket(episodeIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitized = MoviesRepository.sanitizeCsvIds(episodeIdsCsv)
        if (sanitized.isEmpty()) return@withContext emptyList()
        val spec = buildEpisodesByIdsSpec(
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
            MoviesRepository.buildMoviesRawSql(
                extraWhere = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = null
            )
        )?.first ?: queryVideos(
            buildAnimeMoviesSpec(
                animeSelection = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun loadAllAnimeMoviesTwoPhase(
        initialLimit: Int = MoviesRepository.INITIAL_LIBRARY_BATCH_LIMIT,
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
            MoviesRepository.buildMoviesRawSql(
                extraWhere = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = initialLimit
            )
        ) ?: queryVideosWithRowCount(
            MoviesRepository.withLimit(
                buildAnimeMoviesSpec(animeSelection = animeSelection, hideWatched = hide, sortOrder = sortOrder),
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
            MoviesRepository.buildMoviesRawSql(
                extraWhere = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = null
            )
        )?.first ?: queryVideosWithRowCount(
            buildAnimeMoviesSpec(animeSelection = animeSelection, hideWatched = hide, sortOrder = sortOrder)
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
        val rawSql = buildTvShowsRawSql(
            extraWhere = animeSelection,
            hideWatched = hide,
            sortOrder = sortOrder,
            limit = null
        )
        queryTvShowsRaw(rawSql) ?: queryTvShows(
            buildAnimeShowsSpec(
                animeSelection = animeSelection,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun loadAllAnimeShowsTwoPhase(
        initialLimit: Int = MoviesRepository.INITIAL_LIBRARY_BATCH_LIMIT,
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
                rawSql = buildTvShowsFastRawSql(extraWhere = animeSelection, hideWatched = hide, sortOrder = sortOrder),
                label = "fastAnimeShows"
            )
            if (!fastShows.isNullOrEmpty()) {
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Main.immediate) {
                    onInitialBatch(fastShows)
                }
                currentCoroutineContext().ensureActive()
                return@withContext queryTvShowsRaw(
                    rawSql = buildTvShowsRawSql(extraWhere = animeSelection, hideWatched = hide, sortOrder = sortOrder, limit = null),
                    label = "fullAnimeShows"
                ) ?: fastShows
            }
        }
        queryTvShowsRaw(
            rawSql = buildTvShowsRawSql(extraWhere = animeSelection, hideWatched = hide, sortOrder = sortOrder, limit = null),
            label = "fullAnimeShows"
        )?.let { return@withContext it }

        val fullSpec = buildAnimeShowsSpec(animeSelection = animeSelection, hideWatched = hide, sortOrder = sortOrder)
        val firstBatch = queryTvShows(MoviesRepository.withLimit(fullSpec, initialLimit))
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
        val sql = buildAnimeBucketsRawSql(
            tab = tab,
            animeSelection = animeSelection,
            hideWatched = hideWatched()
        ) ?: return@withContext emptyList()
        queryBuckets(sql, isRatingTab = false)
    }

    suspend fun loadAnimeMoviesForBucket(movieIdsCsv: String): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sanitized = MoviesRepository.sanitizeCsvIds(movieIdsCsv)
        if (sanitized.isEmpty()) return@withContext emptyList()
        val sortOrder = SortUtils.resolveSortOrder(
            appContext,
            SortUtils.SortScope.MOVIE,
            AnimesLoader.DEFAULT_SORT
        )
        val hide = hideWatched()
        queryVideosRawWithRowCount(
            MoviesRepository.buildMoviesRawSql(
                extraWhere = "m._id IN ($sanitized)",
                hideWatched = hide,
                sortOrder = sortOrder,
                limit = null
            )
        )?.first ?: queryVideos(
            MoviesRepository.buildMoviesByIdsSpec(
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

        private val TVSHOW_PROJECTION = arrayOf(
            VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + " AS " + BaseColumns._ID,
            VideoStore.Video.VideoColumns.SCRAPER_TITLE,
            VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME,
            VideoStore.Video.VideoColumns.SCRAPER_S_COVER,
            VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE,
            VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL,
            VideoStore.Video.VideoColumns.SCRAPER_S_PLOT,
            VideoStore.Video.VideoColumns.SCRAPER_S_RATING,
            "max(${VideoStore.Video.VideoColumns.DATE_ADDED}) AS ${AllTvshowsLoader.SORT_COUMN_LAST_ADDED}",
            "COUNT(DISTINCT ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON}) AS ${AllTvshowsLoader.COLUMN_SEASON_COUNT}",
            "COUNT(DISTINCT ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} || ',' || ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE}) AS ${AllTvshowsLoader.COLUMN_EPISODE_COUNT}",
            "COUNT(CASE ${VideoStore.Video.VideoColumns.BOOKMARK} WHEN ${PlayerActivity.LAST_POSITION_END} THEN 1 ELSE NULL END) AS ${AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT}"
        )

        /**
         * Fast Phase-1 query directly on `show` (~228 rows) using `CROSS JOIN` inside `EXISTS`
         * so SQLite seeks `EPISODE_show_idx (show_episode=?)` and checks only the first active
         * episode per show (228 PK lookups instead of ~10,000+ rows).
         */
        internal fun buildTvShowsFastRawSql(
            extraWhere: String?,
            hideWatched: Boolean,
            sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
        ): String {
            val watchedClause = if (hideWatched) {
                " AND (${LoaderUtils.HIDE_WATCHED_FILTER})"
            } else {
                ""
            }
            val extraClause = if (!extraWhere.isNullOrBlank()) " AND ($extraWhere)" else ""
            return """
                SELECT
                    s._id AS ${BaseColumns._ID},
                    s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                    s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_NAME},
                    s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME},
                    s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_SORT_NAME},
                    s.premiered_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED},
                    s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                    COALESCE(sp.s_po_large_file, s.cover_show) AS ${VideoStore.Video.VideoColumns.SCRAPER_S_COVER},
                    sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                    sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                    s.plot_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PLOT},
                    s.rating_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_RATING},
                    0 AS ${AllTvshowsLoader.COLUMN_SEASON_COUNT},
                    0 AS ${AllTvshowsLoader.COLUMN_EPISODE_COUNT},
                    0 AS ${AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT}
                FROM show AS s
                LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
                LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
                WHERE EXISTS (
                    SELECT 1
                    FROM episode AS e
                    CROSS JOIN files AS f ON (f._id = e.video_id)
                    WHERE e.show_episode = s._id
                      AND f.volume_hidden = 0
                      AND f.media_type = 3
                      AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
                      AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))$watchedClause
                )$extraClause
                ORDER BY $sortOrder
            """.trimIndent()
        }

        /**
         * Indexed raw SQL aggregating `episode` + `files` per `show_episode` first (using
         * integer episode keys instead of string concat), then joining `show`, `show_posters`,
         * and `show_backdrops` only once per show (~228 rows instead of once per episode).
         */
        internal fun buildTvShowsRawSql(
            extraWhere: String?,
            hideWatched: Boolean,
            sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT,
            limit: Int? = null
        ): String {
            val watchedClause = if (hideWatched) {
                " AND (${LoaderUtils.HIDE_WATCHED_FILTER})"
            } else {
                ""
            }
            val extraClause = if (!extraWhere.isNullOrBlank()) " WHERE ($extraWhere)" else ""
            val limitClause = if (limit != null && limit > 0) " LIMIT $limit" else ""
            // Map max(date_added) sort expression to the pre-aggregated column.
            val mappedSort = sortOrder
                .replace("max(date_added)", "agg.max_date_added", ignoreCase = true)
            return """
                SELECT
                    s._id AS ${BaseColumns._ID},
                    s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                    s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_NAME},
                    s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_SORT_NAME},
                    s.sort_name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_SORT_NAME},
                    s.premiered_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED},
                    s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                    COALESCE(sp.s_po_large_file, s.cover_show) AS ${VideoStore.Video.VideoColumns.SCRAPER_S_COVER},
                    sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                    sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                    s.plot_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PLOT},
                    s.rating_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_RATING},
                    agg.season_count AS ${AllTvshowsLoader.COLUMN_SEASON_COUNT},
                    agg.episode_count AS ${AllTvshowsLoader.COLUMN_EPISODE_COUNT},
                    agg.episode_watched_count AS ${AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT}
                FROM (
                    SELECT
                        e.show_episode AS show_id,
                        COUNT(DISTINCT e.season_episode) AS season_count,
                        COUNT(DISTINCT e.season_episode * 10000 + e.number_episode) AS episode_count,
                        COUNT(CASE f.${VideoStore.Video.VideoColumns.BOOKMARK} WHEN ${PlayerActivity.LAST_POSITION_END} THEN 1 ELSE NULL END) AS episode_watched_count,
                        MAX(f.${VideoStore.MediaColumns.DATE_ADDED}) AS max_date_added
                    FROM episode AS e
                    CROSS JOIN files AS f ON (f._id = e.video_id)
                    WHERE f.volume_hidden = 0
                      AND f.media_type = 3
                      AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
                      AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))$watchedClause
                    GROUP BY e.show_episode
                ) AS agg
                INNER JOIN show AS s ON (s._id = agg.show_id)
                LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
                LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)$extraClause
                ORDER BY $mappedSort$limitClause
            """.trimIndent()
        }

        internal fun buildAllTvShowsSpec(
            hideWatched: Boolean,
            sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
        ): VideoQuerySpec {
            val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
            val showFilter = "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} > '0'"
            val where = if (base.isEmpty()) showFilter else "$base AND $showFilter"
            return VideoQuerySpec(
                projection = TVSHOW_PROJECTION,
                selection = "$where) GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}",
                sortOrder = sortOrder
            )
        }

        internal fun buildTvShowsByIdsSpec(
            showIdsCsv: String,
            hideWatched: Boolean,
            sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
        ): VideoQuerySpec {
            val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
            val idsFilter = "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} IN ($showIdsCsv)"
            val where = if (base.isEmpty()) idsFilter else "$base AND $idsFilter"
            return VideoQuerySpec(
                projection = TVSHOW_PROJECTION,
                selection = "$where) GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}",
                sortOrder = sortOrder
            )
        }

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

        internal fun buildTvShowBucketsRawSql(
            tab: TvShowViewTab,
            hideWatched: Boolean,
            alphaColumn: String = "s_name"
        ): String? {
            val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
            val commonAnd = if (base.isEmpty()) "" else " AND $base"
            return when (tab) {
                TvShowViewTab.ALL -> null
                TvShowViewTab.EPISODES_BY_DATE -> """
                    SELECT
                        MAX(e_aired) AS _id,
                        strftime('%Y %m/%d', e_aired / 1000, 'unixepoch', 'localtime', '-6 days', 'weekday 1') || strftime('-%m/%d', e_aired / 1000, 'unixepoch', 'localtime', 'weekday 0') AS name,
                        group_concat(e_id) AS list,
                        count(DISTINCT e_id) AS number
                    FROM (
                        SELECT e_id, e_aired
                        FROM video
                        WHERE e_id IS NOT NULL AND e_aired > 0$commonAnd
                    )
                    GROUP BY name
                    ORDER BY _id DESC
                """.trimIndent()
                TvShowViewTab.BY_GENRE -> """
                    SELECT
                        _id,
                        name_genre AS name,
                        group_concat(s_id) AS list,
                        count(DISTINCT s_id) AS number
                    FROM (
                        SELECT genre._id, genre.name_genre, s_id
                        FROM video
                        JOIN belongs_show ON (s_id = show_belongs)
                        JOIN genre ON (genre._id = genre_belongs)
                        WHERE s_id IS NOT NULL$commonAnd
                    )
                    GROUP BY _id
                    ORDER BY name COLLATE LOCALIZED ASC
                """.trimIndent()
                TvShowViewTab.BY_RATING -> """
                    SELECT
                        CAST(s_rating AS int) AS _id,
                        CAST(s_rating AS int) AS name,
                        group_concat(s_id) AS list,
                        count(DISTINCT s_id) AS number
                    FROM (
                        SELECT s_id, s_rating
                        FROM video
                        WHERE s_id IS NOT NULL AND s_rating > 0$commonAnd
                    )
                    GROUP BY name
                    ORDER BY _id DESC
                """.trimIndent()
                TvShowViewTab.BY_ALPHA -> """
                    SELECT
                        UNICODE(SUBSTR($alphaColumn, 1, 1)) AS _id,
                        UPPER(SUBSTR($alphaColumn, 1, 1)) AS name,
                        group_concat(s_id) AS list,
                        count(DISTINCT s_id) AS number
                    FROM (
                        SELECT s_id, $alphaColumn
                        FROM video
                        WHERE s_id IS NOT NULL AND $alphaColumn IS NOT NULL$commonAnd
                        GROUP BY $alphaColumn COLLATE NOCASE
                    )
                    GROUP BY name
                    ORDER BY name COLLATE LOCALIZED ASC
                """.trimIndent()
            }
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

        internal fun buildAnimeShowsSpec(
            animeSelection: String,
            hideWatched: Boolean,
            sortOrder: String = TvshowSortOrderEntries.DEFAULT_SORT
        ): VideoQuerySpec {
            val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
            val filter = "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} > '0' AND $animeSelection"
            val where = if (base.isEmpty()) filter else "$base AND $filter"
            return VideoQuerySpec(
                projection = TVSHOW_PROJECTION,
                selection = "$where) GROUP BY (${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}",
                sortOrder = sortOrder
            )
        }

        internal fun buildAnimeBucketsRawSql(
            tab: AnimeViewTab,
            animeSelection: String,
            hideWatched: Boolean
        ): String? {
            val base = VideoQuerySpec.baseSelection(hideWatched = hideWatched, hideUserHidden = true)
            val commonAnd = if (base.isEmpty()) "" else " AND $base"
            return when (tab) {
                AnimeViewTab.ALL_MOVIES, AnimeViewTab.ALL_SHOWS -> null
                AnimeViewTab.BY_GENRE -> """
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
                        WHERE m_id IS NOT NULL AND $animeSelection$commonAnd
                    )
                    GROUP BY _id
                    ORDER BY name COLLATE NOCASE ASC
                """.trimIndent()
                AnimeViewTab.BY_YEAR -> """
                    SELECT
                        m_year AS _id,
                        m_year AS name,
                        group_concat(m_id) AS list,
                        count(DISTINCT m_id) AS number
                    FROM (
                        SELECT m_id, m_year
                        FROM video
                        WHERE m_id IS NOT NULL AND m_year > 0 AND $animeSelection$commonAnd
                    )
                    GROUP BY name
                    ORDER BY name COLLATE NOCASE DESC
                """.trimIndent()
                AnimeViewTab.COLLECTIONS -> """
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
                          AND ${VideoStore.Video.VideoColumns.SCRAPER_C_NAME} IS NOT NULL
                          AND $animeSelection$commonAnd
                    )
                    GROUP BY _id
                    ORDER BY name COLLATE LOCALIZED ASC
                """.trimIndent()
            }
        }
    }
}
