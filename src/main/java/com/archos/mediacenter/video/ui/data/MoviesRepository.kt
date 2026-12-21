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
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.browser.loader.AnimesLoader
import com.archos.mediacenter.video.browser.loader.MoviesLoader
import com.archos.mediacenter.video.ui.data.mapper.parseVideosCursor
import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.utils.SortUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediascraper.GenreUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MoviesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    private val collectionsRepository = CollectionDetailsRepository(appContext)

    private fun hideWatched(): Boolean =
        prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)

    private fun animeFilter() = GenreUtils.getAnimeSelection(appContext, false, true)

    private fun sortOrder(animeOnly: Boolean) = SortUtils.resolveSortOrder(
        appContext,
        SortUtils.SortScope.MOVIE,
        if (animeOnly) AnimesLoader.DEFAULT_SORT else MoviesLoader.DEFAULT_SORT
    )

    suspend fun loadAllCollections(animeOnly: Boolean = false): List<HomeVideoItem> =
        collectionsRepository.loadAllCollections(
            extraMovieWhere = if (animeOnly) animeFilter() else null,
            hideWatched = hideWatched()
        )

    /** With a preview callback the first page is published before reading the rest of the library. */
    suspend fun loadAllMovies(
        animeOnly: Boolean = false,
        initialLimit: Int = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT,
        onInitialBatch: ((List<HomeVideoItem>) -> Unit)? = null
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sort = sortOrder(animeOnly)
        val hide = hideWatched()
        val filter = when {
            animeOnly -> animeFilter()
            prefs.getBoolean(
                VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW,
                VideoPreferencesCommon.SEPARATE_ANIME_MOVIE_SHOW_DEFAULT
            ) -> GenreUtils.getAnimeSelection(appContext, false, false)
            else -> null
        }
        suspend fun query(limit: Int?): Pair<List<HomeVideoItem>, Int> {
            val sql = MovieQueries.buildMoviesRawSql(filter, hide, sort, limit)
            val resolver = appContext.contentResolver
            val cursor = queryOrNull { resolver.queryRaw(sql) } ?: run {
                val spec = if (filter == null) MovieQueries.buildAllMoviesSpec(hide, sort)
                    else MovieQueries.buildAnimeMoviesSpec(filter, hide, sort)
                resolver.querySpec(if (limit == null) spec else VideoQuerySpec.withLimit(spec, limit))
                    ?: error("No cursor for movie grid")
            }
            val progress: (suspend (List<HomeVideoItem>) -> Unit)? =
                if (limit == null && initialLimit == VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT && onInitialBatch != null) {
                    { items -> publishPreview(items, onInitialBatch) }
                } else null
            return parseVideosCursor(cursor, movieGrid = true, onProgress = progress)
        }

        if (onInitialBatch != null) {
            val (items, rawCount) = query(initialLimit)
            if (rawCount < initialLimit) return@withContext items
            publishPreview(items, onInitialBatch)
        }
        query(null).first
    }

    suspend fun loadBuckets(tab: MovieViewTab): List<LibraryBucket> = withContext(Dispatchers.IO) {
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

        appContext.contentResolver.queryBuckets(sql, isRatingTab = tab == MovieViewTab.BY_RATING)
    }

    suspend fun loadAnimeBuckets(tab: AnimeViewTab): List<LibraryBucket> = withContext(Dispatchers.IO) {
        val animeSelection = animeFilter()
        val sql = BucketQueries.buildAnimeBucketsRawSql(
            tab = tab,
            animeSelection = animeSelection,
            hideWatched = hideWatched()
        ) ?: return@withContext emptyList()
        appContext.contentResolver.queryBuckets(sql, isRatingTab = false)
    }

    suspend fun loadMoviesForBucket(
        movieIdsCsv: String,
        animeOnly: Boolean = false
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        // Anime buckets already contain only matching movie IDs. Keep their distinct sort preference.
        val sanitizedIds = VideoQuerySpec.sanitizeCsvIds(movieIdsCsv)
        if (sanitizedIds.isEmpty()) return@withContext emptyList()
        val sortOrder = sortOrder(animeOnly)
        val hide = hideWatched()
        appContext.contentResolver.queryVideosRawWithRowCount(
            MovieQueries.buildMoviesRawSql("m._id IN ($sanitizedIds)", hide, sortOrder)
        )?.first ?: appContext.contentResolver.queryVideos(
            MovieQueries.buildMoviesByIdsSpec(
                movieIdsCsv = sanitizedIds,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }
}
