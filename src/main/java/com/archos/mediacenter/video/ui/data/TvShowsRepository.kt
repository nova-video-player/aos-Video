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
import android.text.format.DateFormat
import androidx.core.os.ConfigurationCompat
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.data.mapper.parseTvShowCursor
import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.TvShowQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.EpisodePeriod
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediascraper.GenreUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TvShowsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    private fun showFilter(animeOnly: Boolean = false): String? {
        val separate = prefs.getBoolean(
            VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW,
            VideoPreferencesCommon.SEPARATE_ANIME_MOVIE_SHOW_DEFAULT
        )
        return if (animeOnly || separate) GenreUtils.getAnimeSelection(appContext, true, animeOnly) else null
    }

    /** The EXISTS preview has no episode counts. Never cache it as a complete series grid. */
    suspend fun loadAllTvShows(
        animeOnly: Boolean = false,
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: ((List<HomeVideoItem>) -> Unit)? = null
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        queryShows(showFilter(animeOnly), initialLimit, onInitialBatch)
    }

    // Search spans both the TV Shows and Animations sections.
    internal suspend fun loadShowsForSearch(): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        queryShows(filter = null)
    }

    private suspend fun queryShows(
        filter: String?,
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: ((List<HomeVideoItem>) -> Unit)? = null
    ): List<HomeVideoItem> {
        val sort = SortUtils.resolveSortOrder(appContext, SortUtils.SortScope.SHOW, TvshowSortOrderEntries.DEFAULT_SORT)
        val hide = hideWatched()
        // Date order depends on MAX(date_added), which the preview deliberately skips.
        val preview = if (onInitialBatch != null && !sort.contains("date_added", ignoreCase = true)) {
            queryTvShowsRaw { TvShowQueries.buildTvShowsFastRawSql(filter, hide, sort, indexed = it) }
                ?.takeIf { it.isNotEmpty() }?.also { publishPreview(it, onInitialBatch) }
        } else null

        queryTvShowsRaw { TvShowQueries.buildTvShowsRawSql(filter, hide, sort, indexed = it) }
            ?.let { return it }
        val spec = if (filter == null) TvShowQueries.buildAllTvShowsSpec(hide, sort)
            else TvShowQueries.buildAnimeShowsSpec(filter, hide, sort)
        if (preview == null && onInitialBatch != null) {
            val first = queryTvShows(VideoQuerySpec.withLimit(spec, initialLimit))
            if (first.size < initialLimit) return first
            publishPreview(first, onInitialBatch)
        }
        return queryTvShows(spec)
    }

    suspend fun loadTvShowBuckets(
        tab: TvShowViewTab,
        period: EpisodePeriod = EpisodePeriod.WEEK
    ): List<LibraryBucket> = withContext(Dispatchers.IO) {
        val alphaCol = if (tab == TvShowViewTab.BY_ALPHA) {
            SortUtils.getAlphaBucketColumn(appContext, SortUtils.SortScope.SHOW)
        } else {
            "s_name"
        }
        val hide = hideWatched()
        val episodes = tab == TvShowViewTab.EPISODES_BY_DATE
        val filter = showFilter()
        val groups = appContext.contentResolver.queryBuckets(isRatingTab = tab == TvShowViewTab.BY_RATING) { indexed ->
            BucketQueries.buildTvShowBucketsRawSql(tab, hide, alphaCol, indexed, period, filter)
        }
        if (!episodes || period != EpisodePeriod.MONTH || groups.isEmpty()) return@withContext groups
        val locale = ConfigurationCompat.getLocales(appContext.resources.configuration)[0] ?: Locale.getDefault()
        val formatter = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale)
        groups.map { it.copy(label = formatter.format(Date(it.id))) }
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
        queryTvShowsRaw { indexed ->
            TvShowQueries.buildTvShowsRawSql(
                extraWhere = null,
                showIdsCsv = sanitized,
                hideWatched = hide,
                sortOrder = sortOrder,
                indexed = indexed
            )
        } ?: queryTvShows(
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

    private suspend fun queryTvShowsRaw(sql: (Boolean) -> String): List<HomeVideoItem>? {
        val cursor = queryOrNull { appContext.contentResolver.queryGrid(sql) } ?: return null
        return LauncherPerfTracer.trace("Nova.bind.shows") { parseTvShowCursor(cursor) }
    }

    private suspend fun queryTvShows(spec: VideoQuerySpec): List<HomeVideoItem> {
        val cursor = appContext.contentResolver.querySpec(spec) ?: error("No cursor for TV shows")
        return LauncherPerfTracer.trace("Nova.bind.shows") { parseTvShowCursor(cursor) }
    }
}
