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
import android.provider.BaseColumns
import android.util.Log
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries
import com.archos.mediacenter.video.ui.data.mapper.resolveImageModel
import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.TvShowQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.GenreUtils
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TvShowsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    /** The EXISTS preview has no episode counts. Never cache it as a complete series grid. */
    suspend fun loadAllTvShows(
        animeOnly: Boolean = false,
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: ((List<HomeVideoItem>) -> Unit)? = null
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sort = SortUtils.resolveSortOrder(appContext, SortUtils.SortScope.SHOW, TvshowSortOrderEntries.DEFAULT_SORT)
        val hide = hideWatched()
        val filter = if (animeOnly) GenreUtils.getAnimeSelection(appContext, true, true) else null
        // Date order depends on MAX(date_added), which the preview deliberately skips.
        val preview = if (onInitialBatch != null && !sort.contains("date_added", ignoreCase = true)) {
            queryTvShowsRaw(TvShowQueries.buildTvShowsFastRawSql(filter, hide, sort), "preview")
                ?.takeIf { it.isNotEmpty() }?.also { publishPreview(it, onInitialBatch) }
        } else null

        queryTvShowsRaw(TvShowQueries.buildTvShowsRawSql(filter, hide, sort), "full")
            ?.let { return@withContext it }
        val spec = if (filter == null) TvShowQueries.buildAllTvShowsSpec(hide, sort)
            else TvShowQueries.buildAnimeShowsSpec(filter, hide, sort)
        if (preview == null && onInitialBatch != null) {
            val first = queryTvShows(VideoQuerySpec.withLimit(spec, initialLimit))
            if (first.size < initialLimit) return@withContext first
            publishPreview(first, onInitialBatch)
        }
        queryTvShows(spec)
    }

    suspend fun loadTvShowBuckets(tab: TvShowViewTab): List<LibraryBucket> = withContext(Dispatchers.IO) {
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
        appContext.contentResolver.queryBuckets(sql, isRatingTab = tab == TvShowViewTab.BY_RATING)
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
        appContext.contentResolver.queryVideos(spec)
    }

    // --- Cursor execution ---

    private fun queryTvShowsRaw(rawSql: String, label: String = "tvShows"): List<HomeVideoItem>? {
        val cursor = runCatching {
            appContext.contentResolver.query(VideoStore.RAW_QUERY, null, rawSql, null, null)
        }.onFailure { err ->
            if (err is CancellationException) throw err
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
        ) ?: error("No cursor for TV shows")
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
}
