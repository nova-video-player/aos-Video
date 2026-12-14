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
import android.content.SharedPreferences
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.LastAddedLoader
import com.archos.mediacenter.video.browser.loader.LastPlayedLoader
import com.archos.mediacenter.video.browser.loader.NonScrapedVideosCountLoader
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediacenter.video.browser.loader.WatchingUpNextLoader
import com.archos.mediacenter.video.player.PrivateMode
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class HomeRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(appContext)

    @Suppress("OPT_IN_USAGE")
    fun observeHomeState(refreshTriggers: Flow<Unit>): Flow<HomeUiState> {
        val changeEvents = callbackFlow {
            trySend(Unit)
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == PREF_SHOW_LAST_ADDED ||
                    key == PREF_SHOW_LAST_PLAYED ||
                    key == PREF_SHOW_WATCHING_UP_NEXT ||
                    key == PREF_SEPARATE_ANIME ||
                    key == VideoPreferencesCommon.KEY_HIDE_WATCHED ||
                    key == PREF_SMART_RECENTLY_ROWS
                ) {
                    trySend(Unit)
                }
            }
            appContext.contentResolver.registerContentObserver(
                VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            prefs.registerOnSharedPreferenceChangeListener(prefListener)

            awaitClose {
                appContext.contentResolver.unregisterContentObserver(observer)
                prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
            }
        }

        val isInitialEmission = AtomicBoolean(true)
        return kotlinx.coroutines.flow.merge(changeEvents, refreshTriggers)
            .conflate()
            .debounce { if (isInitialEmission.getAndSet(false)) 0L else 250L }
            .mapLatest { loadHomeState() }
    }

    private data class QuerySpec(
        val uri: Uri,
        val projection: Array<String>?,
        val selection: String?,
        val selectionArgs: Array<String>?,
        val sortOrder: String?
    )

    suspend fun loadHomeState(): HomeUiState {
        // Match Classic MainFragment: Watching Up Next stays disabled by default until
        // validated on large watched libraries.
        val showWatchingUpNext = prefs.getBoolean(PREF_SHOW_WATCHING_UP_NEXT, false)
        val showLastAdded = prefs.getBoolean(PREF_SHOW_LAST_ADDED, true)
        val showLastPlayed = prefs.getBoolean(PREF_SHOW_LAST_PLAYED, true)
        val isSmartRecentlyRows = prefs.getBoolean(PREF_SMART_RECENTLY_ROWS, false)
        val showAnimesRow = prefs.getBoolean(PREF_SEPARATE_ANIME, true)
        val isPrivateMode = PrivateMode.isActive()

        // CursorLoader's constructor creates a ForceLoadContentObserver Handler on the calling
        // thread, so build the loader specs on Main, then run the ContentResolver queries on IO.
        val specs = withContext(Dispatchers.Main.immediate) {
            syncLoaderPreferences()
            HomeQuerySpecs(
                watchingUpNext = if (showWatchingUpNext) WatchingUpNextLoader(appContext).toQuerySpec() else null,
                lastAdded = if (showLastAdded) LastAddedLoader(appContext).toQuerySpec() else null,
                lastPlayed = if (showLastPlayed) LastPlayedLoader(appContext).toQuerySpec() else null,
                nonScraped = NonScrapedVideosCountLoader(appContext).toQuerySpec()
            )
        }

        return withContext(Dispatchers.IO) {
            coroutineScope {
                val watchingUpNextDeferred = async {
                    specs.watchingUpNext?.let { runCatching { queryVideos(it) }.getOrDefault(emptyList()) } ?: emptyList()
                }
                val lastAddedDeferred = async {
                    specs.lastAdded?.let { runCatching { queryVideos(it) }.getOrDefault(emptyList()) } ?: emptyList()
                }
                val lastPlayedDeferred = async {
                    specs.lastPlayed?.let { runCatching { queryVideos(it) }.getOrDefault(emptyList()) } ?: emptyList()
                }
                val nonScrapedDeferred = async {
                    runCatching { queryNonScrapedCount(specs.nonScraped) }.getOrDefault(0)
                }

                HomeUiState(
                    isLoading = false,
                    watchingUpNext = watchingUpNextDeferred.await(),
                    lastAdded = lastAddedDeferred.await(),
                    lastPlayed = lastPlayedDeferred.await(),
                    nonScrapedCount = nonScrapedDeferred.await(),
                    showWatchingUpNext = showWatchingUpNext,
                    showLastAdded = showLastAdded,
                    showLastPlayed = showLastPlayed,
                    isSmartRecentlyRows = isSmartRecentlyRows,
                    showAnimesRow = showAnimesRow,
                    isPrivateMode = isPrivateMode
                )
            }
        }
    }

    private data class HomeQuerySpecs(
        val watchingUpNext: QuerySpec?,
        val lastAdded: QuerySpec?,
        val lastPlayed: QuerySpec?,
        val nonScraped: QuerySpec
    )

    private fun VideoLoader.toQuerySpec(): QuerySpec = QuerySpec(
        uri = uri,
        projection = projection,
        selection = selection,
        selectionArgs = selectionArgs,
        sortOrder = sortOrder
    )

    private fun NonScrapedVideosCountLoader.toQuerySpec(): QuerySpec = QuerySpec(
        uri = uri,
        projection = projection,
        selection = selection,
        selectionArgs = selectionArgs,
        sortOrder = sortOrder
    )

    private fun syncLoaderPreferences() {
        LoaderUtils.mMustHideWatchedVideo =
            prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)
        LoaderUtils.mSmartRecentlyRows =
            prefs.getBoolean(PREF_SMART_RECENTLY_ROWS, false)
    }

    private fun queryVideos(spec: QuerySpec): List<HomeVideoItem> {
        val result = ArrayList<HomeVideoItem>()
        val cursor = runCatching {
            appContext.contentResolver.query(
                spec.uri,
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull() ?: return emptyList()

        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList()
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            val backdropFileCol =
                c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
            val backdropUrlCol =
                c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
            do {
                val obj = runCatching { mapper.bind(c) }.getOrNull()
                if (obj is Video) {
                    val backdropModel = resolveImageModel(
                        filePath = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null,
                        urlOrUri = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
                    )
                    result.add(mapVideoToHomeItem(obj, backdropModel))
                }
            } while (c.moveToNext())
        }
        return result
    }

    private fun queryNonScrapedCount(spec: QuerySpec): Int {
        val cursor: Cursor = runCatching {
            appContext.contentResolver.query(
                spec.uri,
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull() ?: return 0

        cursor.use { c ->
            if (c.moveToFirst()) {
                return c.getInt(0)
            }
        }
        return 0
    }

    private fun mapVideoToHomeItem(video: Video, backdropModel: Any?): HomeVideoItem {
        val title: String
        val subtitle: String
        val plot: String
        val year: Int
        val rating: Float

        when (video) {
            is Episode -> {
                title = video.showName?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
                val epCode = String.format(
                    Locale.US,
                    "S%02dE%02d",
                    video.seasonNumber,
                    video.episodeNumber
                )
                val epName = video.episodeName?.takeIf { it.isNotBlank() }
                subtitle = if (epName != null) "$epCode · $epName" else epCode
                plot = video.descriptionBody.orEmpty()
                year = 0
                rating = 0f
            }
            is Movie -> {
                title = video.name.orEmpty()
                val parts = ArrayList<String>(2)
                if (video.year > 0) parts.add(video.year.toString())
                if (video.rating > 0f) {
                    parts.add(String.format(Locale.US, "★ %.1f", video.rating))
                }
                subtitle = parts.joinToString(" · ")
                plot = video.descriptionBody.orEmpty()
                year = video.year
                rating = video.rating
            }
            else -> {
                title = video.name.orEmpty()
                subtitle = ""
                plot = video.descriptionBody.orEmpty()
                year = 0
                rating = 0f
            }
        }

        val duration = video.durationMs
        val resume = video.resumeMs
        val progress = if (duration > 0 && resume > 0) {
            (resume.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val posterModel = resolveUriModel(video.posterUri)
        val resolutionBadge = when (video.normalizedDefinition) {
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K -> "4K"
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P -> "1080p"
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P -> "720p"
            else -> null
        }

        return HomeVideoItem(
            id = video.id,
            title = title,
            subtitle = subtitle,
            plot = plot,
            year = year,
            rating = rating,
            posterModel = posterModel,
            backdropModel = backdropModel ?: posterModel,
            progressFraction = progress,
            isWatched = video.isWatched,
            resolutionBadge = resolutionBadge,
            video = video
        )
    }

    private fun resolveUriModel(uri: Uri?): Any? {
        if (uri == null) return null
        val path = uri.path
        if ((uri.scheme == null || uri.scheme == "file") && !path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists()) return file
        }
        return uri
    }

    private fun resolveImageModel(filePath: String?, urlOrUri: String?): Any? {
        if (!filePath.isNullOrBlank()) {
            val file = File(filePath)
            if (file.exists()) return file
        }
        if (!urlOrUri.isNullOrBlank()) {
            return urlOrUri
        }
        return null
    }

    companion object {
        private const val PREF_SHOW_LAST_ADDED = "show_last_added_row"
        private const val PREF_SHOW_LAST_PLAYED = "show_last_played_row"
        private const val PREF_SHOW_WATCHING_UP_NEXT = "show_watching_up_next_row"
        private const val PREF_SEPARATE_ANIME = "separate_anime_movie_show"
        private const val PREF_SMART_RECENTLY_ROWS = "smart_recently_rows"
    }
}
