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
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.leanback.DisplayMode
import com.archos.mediacenter.video.leanback.nonscraped.NonScrapedVideosFragment
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.data.mapper.progressFraction
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.utils.SortOrder
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class MissingSort(val label: Int) {
    NAME(R.string.explorer_sort_name_asc), REVERSE(R.string.explorer_sort_name_desc),
    ADDED(R.string.recently_added), DURATION(R.string.library_sort_duration),
    SIZE(R.string.explorer_sort_size_desc), FOLDER(R.string.pref_play_mode_entry_folder)
}

internal enum class MissingGroup(val label: Int) {
    ALL(R.string.unmatched_all), FOLDER(R.string.pref_play_mode_entry_folder),
    SOURCE(R.string.unmatched_source), STATUS(R.string.unmatched_status)
}

/** Network URIs may carry a query or credentials. Only the decoded file segment is displayable. */
internal fun Video.libraryFileName(): String =
    if (filePath.startsWith("/")) fileNameWithExtension.ifBlank { name.orEmpty() }
    else fileUri.let { it?.lastPathSegment.orEmpty().ifBlank { it?.host.orEmpty() } }

/** One library file per row. Never resolve a network file or expose URI credentials. */
internal class UnmatchedVideo(val video: Video, val added: Long, val scraperId: Long) {
    val id = video.id
    val name = video.libraryFileName()
    val watched = video.isWatched || video.resumeMs == PlayerActivity.LAST_POSITION_END
    val progress = progressFraction(video.durationMs, video.resumeMs, watched)
    val resolution = VideoBadgeFormatter.resolutionBadge(video.normalizedDefinition)
    // -1 predates the distinct retryable miss (-2), so it cannot imply deliberate removal.
    val statusLabel get() = when (scraperId) {
        -2L -> R.string.unmatched_not_found
        -1L -> R.string.unmatched_removed
        else -> R.string.unmatched_pending
    }
    val source: String
    val folder: String

    init {
        val uri = video.fileUri
        val local = video.filePath.startsWith("/")
        val path = if (local) video.filePath else uri?.path.orEmpty()
        val parent = path.substringBeforeLast('/', "")
        source = if (local) {
            when {
                path.startsWith("/storage/emulated/") -> path.split('/', limit = 5).take(4).joinToString("/")
                path.startsWith("/storage/") -> path.split('/', limit = 4).take(3).joinToString("/")
                else -> "/"
            }
        } else listOfNotNull(uri?.scheme, uri?.host).joinToString("://")
        folder = if (local) parent.ifEmpty { "/" } else source + parent
    }
}

internal class NonScrapedRepository(private val app: Context) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val details = VideoDetailsRepository(app)

    // Import explicit Classic choices on first use. Never write back to the old UI.
    var sort: MissingSort
        get() {
            val value = prefs.getString("tv_unmatched_sort", null)
            MissingSort.entries.firstOrNull { it.name == value }?.let { return it }
            return when (prefs.getString(NonScrapedVideosFragment::class.java.name + "_SORT", null)) {
                VideoStore.MediaColumns.DATE_ADDED + " DESC" -> MissingSort.ADDED
                SortOrder.DURATION.asc -> MissingSort.DURATION
                else -> MissingSort.NAME
            }
        }
        set(value) { prefs.edit { putString("tv_unmatched_sort", value.name) } }

    var grid: Boolean
        get() = prefs.getBoolean("tv_unmatched_grid",
            prefs.getInt("PREF_NON_SCRAPED_VIDEOS_DISPLAY_MODE", -1) == DisplayMode.GRID.ordinal)
        set(value) { prefs.edit { putBoolean("tv_unmatched_grid", value) } }

    suspend fun load(): List<UnmatchedVideo> = withContext(Dispatchers.IO) {
        val hide = prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)
        val spec = VideoQuerySpec.nonScrapedCount(hide)
        val resolver = app.contentResolver
        suspend fun raw(indexed: Boolean) = resolver.queryFirstWindow(
            VideoQuerySpec.nonScrapedVideosSql(hide, indexed), args = spec.selectionArgs
        )
        val cursor = raw(true) ?: raw(false) ?: resolver.querySpec(spec.copy(
            projection = VideoQuerySpec.BADGE_PROJECTION + VideoStore.MediaColumns.DATE_ADDED,
            sortOrder = "name COLLATE LOCALIZED, _id"
        ))
        checkNotNull(cursor).use { c ->
            val context = currentCoroutineContext()
            val mapper = VideoCursorMapper().apply { bindColumns(c) }
            val added = c.getColumnIndexOrThrow(VideoStore.MediaColumns.DATE_ADDED)
            val scraper = c.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_ID)
            val rows = ArrayList<UnmatchedVideo>(c.count)
            while (c.moveToNext()) {
                context.ensureActive()
                val video = mapper.bind(c) as Video
                rows.add(UnmatchedVideo(video, c.getLong(added), c.getLong(scraper)))
            }
            rows
        }
    }

    suspend fun change(rows: List<UnmatchedVideo>, action: FileAction) {
        for (row in rows) {
            currentCoroutineContext().ensureActive()
            when (action) {
                FileAction.WATCH, FileAction.UNWATCH ->
                    if (row.watched != (action == FileAction.WATCH)) details.toggleWatched(row.video)
                FileAction.UNINDEX -> details.unindexVideo(row.video)
                else -> error("Unsupported command")
            }
        }
    }
}
