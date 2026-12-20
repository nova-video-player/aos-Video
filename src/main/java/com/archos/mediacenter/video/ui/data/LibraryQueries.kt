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
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun ContentResolver.queryVideos(spec: VideoQuerySpec): List<HomeVideoItem> =
    queryVideosWithRowCount(spec).first

internal fun ContentResolver.queryVideosRawWithRowCount(rawSql: String): Pair<List<HomeVideoItem>, Int>? {
    val cursor = runCatching {
        query(VideoStore.RAW_QUERY, null, rawSql, null, null)
    }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null
    return parseVideosCursor(cursor)
}

internal fun ContentResolver.queryVideosWithRowCount(spec: VideoQuerySpec): Pair<List<HomeVideoItem>, Int> {
    val cursor = query(
        spec.buildUri(),
        spec.projection,
        spec.selection,
        spec.selectionArgs,
        spec.sortOrder
    ) ?: error("No cursor for video query")
    return parseVideosCursor(cursor)
}

internal fun ContentResolver.queryBuckets(sql: String, isRatingTab: Boolean): List<LibraryBucket> =
    checkNotNull(query(VideoStore.RAW_QUERY, null, sql, null, null)) {
        "No cursor for library buckets"
    }.readBuckets(isRatingTab)

internal suspend fun publishPreview(items: List<HomeVideoItem>, publish: (List<HomeVideoItem>) -> Unit) {
    withContext(Dispatchers.Main.immediate) { publish(items) }
    currentCoroutineContext().ensureActive()
}
