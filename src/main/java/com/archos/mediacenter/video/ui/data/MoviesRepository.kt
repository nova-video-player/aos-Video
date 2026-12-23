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
import com.archos.mediacenter.video.ui.data.mapper.parseMovieGridCursor
import com.archos.mediacenter.video.ui.data.mapper.parseVideosCursor
import com.archos.mediacenter.video.ui.data.mapper.resolveImageModel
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class MoviesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    internal suspend fun releaseDates(): Map<Long, Int> = withContext(Dispatchers.IO) {
        queryOrNull {
            appContext.contentResolver.queryRaw(MovieQueries.RELEASE_DATES)?.use { c ->
                val result = HashMap<Long, Int>(c.count)
                val context = currentCoroutineContext()
                while (c.moveToNext()) {
                    context.ensureActive()
                    val date = c.getString(1)?.take(10)?.replace("-", "")?.toIntOrNull() ?: continue
                    if (date in 10000101..99991231) result[c.getLong(0)] = date
                }
                result
            }
        }.orEmpty()
    }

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

    /** Publish one complete version-resolved grid. Its size is the tab count. */
    suspend fun loadAllMovies(animeOnly: Boolean = false): List<HomeVideoItem> = withContext(Dispatchers.IO) {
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
        queryMovieGrid(filter, hide, sort) ?: run {
            val resolver = appContext.contentResolver
            val spec = if (filter == null) MovieQueries.buildAllMoviesSpec(hide, sort)
                else MovieQueries.buildAnimeMoviesSpec(filter, hide, sort)
            val cursor = resolver.querySpec(spec) ?: error("No cursor for movie grid")
            parseVideosCursor(cursor).first
        }
    }

    private suspend fun queryMovieGrid(filter: String?, hide: Boolean, sort: String) = queryOrNull {
        appContext.contentResolver.queryGrid { indexed ->
            MovieQueries.buildMoviesRawSql(filter, hide, sort, gridOnly = true, indexed = indexed)
        }?.let { parseMovieGridCursor(it) }
    }

    internal suspend fun loadMovieHero(item: HomeVideoItem): HomeVideoItem = withContext(Dispatchers.IO) {
        queryOrNull {
            val ids = arrayOf(item.scraperId.toString(), item.id.toString())
            appContext.contentResolver.queryRaw(MovieQueries.MOVIE_HERO, ids)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                item.copy(
                    plot = cursor.getString(0).orEmpty(),
                    backdropModel = resolveImageModel(cursor.getString(1), cursor.getString(2)) ?: item.posterModel,
                    deferredMovieHero = false
                )
            }
        } ?: item
    }

    suspend fun loadBuckets(tab: MovieViewTab): List<LibraryBucket> = withContext(Dispatchers.IO) {
        if (tab == MovieViewTab.ALL) return@withContext emptyList()
        val alphaCol = if (tab == MovieViewTab.BY_ALPHA) {
            SortUtils.getAlphaBucketColumn(appContext, SortUtils.SortScope.MOVIE)
        } else {
            "m_name"
        }
        val hide = hideWatched()
        appContext.contentResolver.queryBuckets(isRatingTab = tab == MovieViewTab.BY_RATING) { indexed ->
            BucketQueries.buildBucketsRawSql(tab, hide, alphaCol, indexed = indexed)
        }
    }

    suspend fun loadAnimeBuckets(tab: AnimeViewTab): List<LibraryBucket> = withContext(Dispatchers.IO) {
        val animeSelection = animeFilter()
        val hide = hideWatched()
        appContext.contentResolver.queryBuckets(isRatingTab = false) { indexed ->
            BucketQueries.buildAnimeBucketsRawSql(tab, animeSelection, hide, indexed)
        }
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
        queryMovieGrid("m._id IN ($sanitizedIds)", hide, sortOrder) ?: appContext.contentResolver.queryVideos(
            MovieQueries.buildMoviesByIdsSpec(
                movieIdsCsv = sanitizedIds,
                hideWatched = hide,
                sortOrder = sortOrder
            )
        )
    }
}
