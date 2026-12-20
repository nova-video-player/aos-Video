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

import android.content.ContentResolver
import android.database.Cursor
import android.database.MergeCursor
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.ui.data.mapper.parseVideosCursor
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val MOVIE_PAGE_SIZE = 24
internal data class MoviePageKey(val position: Int, val group: String? = null)
internal data class PagedMovie(val key: MoviePageKey, val total: Int, val item: HomeVideoItem)

internal class MovieGroup(val key: String) {
    val members = ArrayList<Member>(1)
    data class Member(val movieId: Long, val fileId: Long)
}

/** The index owns ordering. IN queries can return files in any order, even within a group. */
internal class MoviePage(val start: Int, val groups: List<MovieGroup>) {
    val members = groups.flatMap { it.members }
    private val order = members.withIndex().associate { it.value.movieId to it.index }

    fun position(movie: Movie): Int = order.getValue(movie.movieId)

    fun matches(movies: List<Movie>): Boolean {
        if (movies.size != members.size) return false
        var i = 0
        for (group in groups) for (member in group.members) {
            val movie = movies[i++]
            if (movie.movieId != member.movieId || movie.id != member.fileId ||
                VideoVersionResolver.posterGroupKey(movie) != group.key) return false
        }
        return true
    }
}

internal class MovieIndexChanged : Exception()

/**
 * One index per provider generation. Page boundaries count posters, never files.
 * Prepend keys are exclusive ends, append keys are inclusive starts. Refresh
 * carries a group identity so a different winning file does not move focus.
 */
internal class MoviePagingSource(
    private val resolver: ContentResolver,
    private val hideWatched: Boolean,
    private val sortOrder: String,
    private val focusedMovie: () -> MoviePageKey? = { null }
) : PagingSource<MoviePageKey, PagedMovie>() {
    private var index: List<MovieGroup>? = null

    override fun getRefreshKey(state: PagingState<MoviePageKey, PagedMovie>): MoviePageKey? =
        focusedMovie() ?: state.anchorPosition?.let { state.closestItemToPosition(it)?.key }

    override suspend fun load(params: LoadParams<MoviePageKey>): LoadResult<MoviePageKey, PagedMovie> =
        withContext(Dispatchers.IO) {
            try {
                val groups = index ?: readIndex().also { index = it }
                val key = params.key
                val boundary = key?.position ?: 0
                val start = when (params) {
                    is LoadParams.Append -> boundary
                    is LoadParams.Prepend -> (boundary - params.loadSize).coerceAtLeast(0)
                    is LoadParams.Refresh -> {
                        val target = key?.group?.let { id -> groups.indexOfFirst { it.key == id } }
                            ?.takeIf { it >= 0 } ?: boundary.coerceAtMost(groups.lastIndex)
                        // Keep the first visible column stable across refreshes and page eviction.
                        (target - params.loadSize / 2).coerceAtLeast(0) / MOVIE_PAGE_SIZE * MOVIE_PAGE_SIZE
                    }
                }
                val end = if (params is LoadParams.Prepend) boundary else minOf(start + params.loadSize, groups.size)
                val page = MoviePage(start, groups.subList(start, end))
                val cards = if (page.groups.isEmpty()) emptyList() else readCards(page)
                if (invalid) return@withContext LoadResult.Invalid()
                LoadResult.Page(
                    data = cards.mapIndexed { i, item ->
                        PagedMovie(MoviePageKey(start + i, page.groups[i].key), groups.size, item)
                    },
                    prevKey = if (start > 0) MoviePageKey(start) else null,
                    nextKey = if (end < groups.size) MoviePageKey(end) else null,
                    itemsBefore = start,
                    itemsAfter = groups.size - end
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: MovieIndexChanged) {
                // A scan changed membership between the narrow and full reads.
                LoadResult.Invalid()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                LoadResult.Error(e)
            }
        }

    internal suspend fun readIndex(): List<MovieGroup> {
        val cursor = queryOrNull { resolver.queryRaw(MovieQueries.movieIndexSql(hideWatched, sortOrder)) }
            ?: resolver.querySpec(MovieQueries.buildAllMoviesSpec(hideWatched, sortOrder))
            ?: error("No cursor for movie index")
        val context = currentCoroutineContext()
        val groups = LinkedHashMap<String, MovieGroup>()
        cursor.use { c ->
            val movieCol = c.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID)
            val fileCol = c.getColumnIndexOrThrow("_id")
            val onlineCol = c.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID)
            while (c.moveToNext()) {
                context.ensureActive()
                val movieId = c.getLong(movieCol)
                val fileId = c.getLong(fileCol)
                val key = VideoVersionResolver.movieGroupKey(c.getLong(onlineCol), movieId, fileId)
                groups.getOrPut(key) { MovieGroup(key) }.members.add(MovieGroup.Member(movieId, fileId))
            }
        }
        return groups.values.toList()
    }

    private suspend fun readCards(page: MoviePage): List<HomeVideoItem> {
        // Keep each query bounded even for a single movie with hundreds of copies.
        // Merge before selecting winners. Never mix raw and view projections.
        val batches = page.members.chunked(400).map { batch -> batch.joinToString(",") { it.movieId.toString() } }
        suspend fun query(view: Boolean): Cursor {
            val cursors = mutableListOf<Cursor>()
            try {
                for (ids in batches) {
                    val cursor = if (view) {
                        resolver.querySpec(MovieQueries.buildMoviesByIdsSpec(ids, hideWatched, sortOrder))
                    } else {
                        resolver.queryRaw(MovieQueries.buildMoviesRawSql("m._id IN ($ids)", hideWatched, "m._id"))
                    }
                    cursors.add(cursor ?: error("No cursor for movie page"))
                }
                return cursors.singleOrNull() ?: MergeCursor(cursors.toTypedArray())
            } catch (e: Throwable) {
                cursors.forEach { it.close() }
                throw e
            }
        }
        val cursor = queryOrNull { query(view = false) } ?: query(view = true)
        return parseVideosCursor(cursor, movieGrid = true, moviePage = page).first
    }
}
