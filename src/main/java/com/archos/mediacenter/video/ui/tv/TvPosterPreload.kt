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
package com.archos.mediacenter.video.ui.tv

import android.content.Context
import coil3.imageLoader
import coil3.request.CachePolicy
import com.archos.mediacenter.video.ui.common.ESTIMATED_POSTER_BYTES
import com.archos.mediacenter.video.ui.common.posterRequest
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val MIB = 1024L * 1024
internal const val PRELOAD_IDLE_MS = 180L
private const val PRELOAD_WORKERS = 2

/** Rows on each side. Use Coil's live limit so normal LRU occupancy never stops preloading. */
internal fun posterPreloadRows(cacheBytes: Long): Int {
    if (cacheBytes <= 0) return 0
    val rows = when {
        cacheBytes <= 24 * MIB -> 2
        cacheBytes < 48 * MIB -> 3
        cacheBytes <= 96 * MIB -> 4
        else -> 6
    }
    return minOf(rows, posterCapacity(cacheBytes) / (2 * LIBRARY_GRID_COLUMNS))
}

/** Skip partly visible rows. Warm nearest rows in the travel direction, then the reverse path. */
internal fun posterPreloadPositions(visible: IntRange, count: Int, rows: Int, down: Boolean): List<Int> {
    if (rows <= 0 || visible.isEmpty() || visible.first < 0 || visible.last >= count) return emptyList()
    val first = visible.first / LIBRARY_GRID_COLUMNS * LIBRARY_GRID_COLUMNS
    val next = (visible.last / LIBRARY_GRID_COLUMNS + 1) * LIBRARY_GRID_COLUMNS
    return adjacentPosters(first, next, count, rows * LIBRARY_GRID_COLUMNS, down)
}

/** Reserve at least half the cache for on-screen artwork and backdrops. */
private fun posterCapacity(cacheBytes: Long): Int =
    (cacheBytes.coerceAtLeast(0L) / 2 / ESTIMATED_POSTER_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

/** Only the active Home row uses this budget. A small row can fit even at either end. */
internal fun homePosterPositions(visible: IntRange, count: Int, cacheBytes: Long, forward: Boolean): List<Int> {
    if (visible.isEmpty() || visible.first < 0 || visible.last >= count) return emptyList()
    val capacity = posterCapacity(cacheBytes)
    val perSide = if (count <= capacity) count else capacity / 2
    return adjacentPosters(visible.first, visible.last + 1, count, perSide, forward)
}

private fun adjacentPosters(first: Int, next: Int, count: Int, perSide: Int, forward: Boolean): List<Int> {
    val before = first - 1 downTo maxOf(first - perSide, 0)
    val after = next until minOf(next + perSide, count)
    return if (forward) after + before else before + after
}

internal suspend fun preloadPosters(
    context: Context,
    items: List<HomeVideoItem>,
    positions: List<Int>
) = coroutineScope {
    val loader = context.imageLoader
    val models = positions.mapNotNull { items[it].posterModel }.distinct()
    // Limit speculative decoding to two images at a time, nearest first.
    repeat(minOf(PRELOAD_WORKERS, models.size)) { worker ->
        launch(Dispatchers.IO) {
            for (i in worker until models.size step PRELOAD_WORKERS) {
                ensureActive()
                val request = posterRequest(context, models[i], clipCorners = true)
                    .networkCachePolicy(CachePolicy.DISABLED)
                    .build()
                loader.execute(request)
            }
        }
    }
}
