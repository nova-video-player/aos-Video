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
import com.archos.mediacenter.video.ui.data.mapper.parseVideosCursor
import com.archos.mediacenter.video.ui.data.mapper.readBuckets
import com.archos.mediacenter.video.ui.data.query.HomeCardQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryBucket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal suspend fun ContentResolver.queryVideos(spec: VideoQuerySpec): List<HomeVideoItem> =
    queryVideosWithRowCount(spec).first

internal suspend fun ContentResolver.queryLastAdded(hideWatched: Boolean, smartRows: Boolean): List<HomeVideoItem> {
    if (smartRows) {
        // A season import can fill the window with one show. Count before mapping
        // cards or collapsing versions.
        queryHomeCards(VideoQuerySpec.recentSmartAddedSql(hideWatched), VideoQuerySpec.LAST_ADDED_LIMIT)
            ?.let { return it }
    }
    return queryHomeCards(VideoQuerySpec.lastAddedRawSql(hideWatched, smartRows))
        ?: queryVideos(VideoQuerySpec.lastAdded(hideWatched, smartRows))
}

internal suspend fun ContentResolver.queryLastPlayed(hideWatched: Boolean, smartRows: Boolean): List<HomeVideoItem> {
    val spec = VideoQuerySpec.lastPlayed(hideWatched, smartRows)
    return queryHomeCards(HomeCardQueries.played(hideWatched, spec)) ?: queryVideos(spec)
}

internal suspend fun ContentResolver.queryNonScrapedCount(hideWatched: Boolean): Int {
    val spec = VideoQuerySpec.nonScrapedCount(hideWatched)
    fun Cursor.readCount() = use { if (it.moveToFirst()) it.getInt(0) else 0 }
    // Keep the same scraper-ID predicate on older libraries without the index.
    suspend fun count(indexed: Boolean) = queryOrNull {
        queryRaw(VideoQuerySpec.nonScrapedCountSql(hideWatched, indexed), spec.selectionArgs)?.readCount()
    }
    return count(indexed = true) ?: count(indexed = false) ?: querySpec(spec)?.readCount() ?: 0
}

private suspend fun ContentResolver.queryHomeCards(sql: String, requiredRows: Int? = null): List<HomeVideoItem>? {
    val cursor = queryFirstWindow(sql, requiredRows) ?: return null
    return parseVideosCursor(cursor).first
}

// INDEXED BY is mandatory in SQLite. Retry the original SQL if an index is
// missing or the device planner cannot use it. A null SQL builder result
// indicates a direct tab with no buckets.
internal suspend fun ContentResolver.queryGrid(sql: (indexed: Boolean) -> String?): Cursor? {
    val indexed = sql(true) ?: return null
    return queryFirstWindow(indexed) ?: checkNotNull(queryRaw(checkNotNull(sql(false)))) {
        "No cursor for library grid"
    }
}

internal suspend fun ContentResolver.queryFirstWindow(
    sql: String, requiredRows: Int? = null, args: Array<String>? = null
): Cursor? {
    // Some providers defer SQLite errors (including an unusable partial index)
    // until the first window is read. Keep that read inside the optional query.
    return queryOrNull {
        val result = queryRaw(sql, args) ?: return@queryOrNull null
        var complete = false
        try {
            val count = result.count
            complete = requiredRows == null || count == requiredRows
            result.takeIf { complete }
        } finally {
            if (!complete) result.close()
        }
    }
}

internal suspend fun ContentResolver.queryVideosRawWithRowCount(rawSql: String): Pair<List<HomeVideoItem>, Int>? {
    val cursor = queryOrNull { queryRaw(rawSql) } ?: return null
    return parseVideosCursor(cursor)
}

internal suspend fun ContentResolver.queryVideosWithRowCount(spec: VideoQuerySpec): Pair<List<HomeVideoItem>, Int> {
    val cursor = querySpec(spec) ?: error("No cursor for video query")
    return parseVideosCursor(cursor)
}

internal suspend fun ContentResolver.queryBuckets(
    isRatingTab: Boolean,
    sql: (indexed: Boolean) -> String?
): List<LibraryBucket> = queryGrid(sql)?.readBuckets(isRatingTab).orEmpty()

internal suspend fun publishPreview(items: List<HomeVideoItem>, publish: (List<HomeVideoItem>) -> Unit) {
    withContext(Dispatchers.Main.immediate) { publish(items) }
    currentCoroutineContext().ensureActive()
}
