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
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.ui.data.mapper.VideoDetailsFormatter
import com.archos.mediacenter.video.ui.data.mapper.mapVideoToItem
import com.archos.mediacenter.video.ui.data.query.DuplicateQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class DuplicateFile(
    val id: Long, val name: String, val folder: String, val size: String,
    val duration: String, val badges: List<String>
)

internal data class DuplicateGroup(
    val key: String, val item: HomeVideoItem, val episode: Boolean, val files: List<DuplicateFile>
)

/** Same identity as Video Details. Matching metadata does not imply byte-identical files. */
internal class DuplicatesRepository(context: Context) {
    private val resolver = context.contentResolver
    private val formatter = VideoDetailsFormatter(context)

    suspend fun count(): Int? = withContext(Dispatchers.IO) {
        queryOrNull {
            resolver.queryRaw(DuplicateQueries.count)?.use { c -> if (c.moveToFirst()) c.getInt(0) else null }
        }
    }

    suspend fun load(): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val ids = linkedSetOf<Long>()
        checkNotNull(resolver.queryRaw(DuplicateQueries.fileIds)).use { c ->
            while (c.moveToNext()) {
                currentCoroutineContext().ensureActive()
                c.getString(0).split(',').mapTo(ids, String::toLong)
            }
        }
        // Only hydrate matching files. Keep each batch below older SQLite bind limits, even
        // when there are thousands of versions. Recheck identity after concurrent library edits.
        val groups = linkedMapOf<String, MutableList<Video>>()
        for (batch in ids.chunked(400)) {
            val spec = VideoQuerySpec(VideoQuerySpec.BADGE_PROJECTION,
                "_id IN (${batch.joinToString { "?" }}) AND " + VideoQuerySpec.baseSelection(false, true),
                batch.map(Long::toString).toTypedArray())
            checkNotNull(resolver.querySpec(spec)).use { c ->
                val mapper = VideoCursorMapper().apply { bindColumns(c) }
                while (c.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val video = mapper.bind(c) as? Video ?: continue
                    when (video) {
                        is Movie -> if (video.onlineId <= 0) continue
                        is Episode -> if (video.onlineId <= 0 || video.seasonNumber < 0 || video.episodeNumber < 0) continue
                        else -> continue
                    }
                    groups.getOrPut(VideoVersionResolver.posterGroupKey(video)) { mutableListOf() }.add(video)
                }
            }
        }
        val ratings = hashMapOf<Float, String>()
        val collator = Collator.getInstance()
        groups.mapNotNull { (key, videos) ->
            currentCoroutineContext().ensureActive()
            val versions = videos.distinctBy { it.id }
            if (versions.size < 2) return@mapNotNull null
            val ordered = VideoVersionResolver.orderSiblingVersions(versions, emptyList())
            val first = ordered.first()
            val item = mapVideoToItem(first, null, VideoBadgeFormatter.profileOf(first),
                first.isWatched, ordered.size, ratings)
            val files = ordered.map { video ->
                DuplicateFile(video.id, video.libraryFileName(), LibraryLocation(video).folder,
                    formatter.formatSize(video.size),
                    if (video.durationMs > 0) VideoDetailsFormatter.formatDuration(video.durationMs) else "",
                    VideoBadgeFormatter.profileOf(video).toTechnicalBadges())
            }
            DuplicateGroup(key, item, first is Episode, files)
        }.sortedWith(compareBy<DuplicateGroup, String>(collator) { it.item.title }
            .thenBy { it.item.subtitle }.thenBy { it.key })
    }
}
