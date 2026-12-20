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
import android.util.Log
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries
import com.archos.mediacenter.video.ui.data.mapper.parseTvShowCursor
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
        val hide = hideWatched()
        val resolver = appContext.contentResolver
        resolver.queryVideosRawWithRowCount(EpisodeQueries.buildEpisodesByIdsRawSql(sanitized, hide))?.first
            ?: resolver.queryVideos(EpisodeQueries.buildEpisodesByIdsSpec(sanitized, hide))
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
}
