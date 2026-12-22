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
import com.archos.mediacenter.video.ui.data.mapper.parseVideosCursor
import com.archos.mediacenter.video.ui.data.mapper.readBuckets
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
        // A season import can fill the window with one show. Check before mapping
        // cards or collapsing versions. Some providers defer SQLite errors (including
        // a missing or unusable partial index) until the first cursor window is read.
        val recent = queryOrNull {
            val cursor = queryRaw(VideoQuerySpec.recentSmartAddedSql(hideWatched)) ?: return@queryOrNull null
            var complete = false
            try {
                complete = cursor.count == VideoQuerySpec.LAST_ADDED_LIMIT
                cursor.takeIf { complete }
            } finally {
                if (!complete) cursor.close()
            }
        }
        if (recent != null) return parseVideosCursor(recent).first
    }
    return queryVideosRawWithRowCount(VideoQuerySpec.lastAddedRawSql(hideWatched, smartRows))?.first
        ?: queryVideos(VideoQuerySpec.lastAdded(hideWatched, smartRows))
}

internal suspend fun ContentResolver.queryVideosRawWithRowCount(rawSql: String): Pair<List<HomeVideoItem>, Int>? {
    val cursor = queryOrNull { queryRaw(rawSql) } ?: return null
    return parseVideosCursor(cursor)
}

internal suspend fun ContentResolver.queryVideosWithRowCount(spec: VideoQuerySpec): Pair<List<HomeVideoItem>, Int> {
    val cursor = querySpec(spec) ?: error("No cursor for video query")
    return parseVideosCursor(cursor)
}

internal suspend fun ContentResolver.queryBuckets(sql: String, isRatingTab: Boolean): List<LibraryBucket> =
    checkNotNull(queryRaw(sql)) {
        "No cursor for library buckets"
    }.readBuckets(isRatingTab)

internal suspend fun publishPreview(items: List<HomeVideoItem>, publish: (List<HomeVideoItem>) -> Unit) {
    withContext(Dispatchers.Main.immediate) { publish(items) }
    currentCoroutineContext().ensureActive()
}
