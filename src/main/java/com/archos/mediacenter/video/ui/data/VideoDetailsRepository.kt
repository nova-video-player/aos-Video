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
import android.net.Uri
import android.provider.BaseColumns
import android.text.format.Formatter
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.LastAddedLoader
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.utils.DbUtils
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.BaseTags
import com.archos.mediascraper.MovieTags
import com.archos.mediascraper.ShowTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class VideoDetailsRepository(context: Context) {

    private val appContext = context.applicationContext

    suspend fun loadDetails(initialVideo: Video): VideoDetailsUiState {
        val projection = withContext(Dispatchers.Main.immediate) {
            LastAddedLoader(appContext).projection
        }
        val freshVideoAndBackdrop = withContext(Dispatchers.IO) {
            reloadVideoById(initialVideo.id, projection) ?: Pair(initialVideo, null)
        }
        val video = freshVideoAndBackdrop.first
        val cursorBackdrop = freshVideoAndBackdrop.second

        return withContext(Dispatchers.IO) {
            val tags: BaseTags? = runCatching {
                if (video.hasScraperData()) video.getFullScraperTags(appContext) else null
            }.getOrNull()

            buildUiState(video, cursorBackdrop, tags)
        }
    }

    suspend fun toggleWatched(video: Video): VideoDetailsUiState {
        withContext(Dispatchers.IO) {
            if (video.isWatched) {
                DbUtils.markAsNotRead(appContext, video)
            } else {
                DbUtils.markAsRead(appContext, video)
            }
        }
        return loadDetails(video)
    }

    private fun reloadVideoById(videoId: Long, projection: Array<String>?): Pair<Video, Any?>? {
        if (videoId < 0) return null
        val cursor = runCatching {
            appContext.contentResolver.query(
                VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${BaseColumns._ID}=?",
                arrayOf(videoId.toString()),
                null
            )
        }.getOrNull() ?: return null

        cursor.use { c ->
            if (!c.moveToFirst()) return null
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            val bound = runCatching { mapper.bind(c) }.getOrNull()
            if (bound is Video) {
                val fileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
                val urlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
                val backdrop = resolveImageModel(
                    filePath = if (fileCol >= 0) c.getString(fileCol) else null,
                    urlOrUri = if (urlCol >= 0) c.getString(urlCol) else null
                )
                return Pair(bound, backdrop)
            }
        }
        return null
    }

    private fun buildUiState(
        video: Video,
        cursorBackdrop: Any?,
        tags: BaseTags?
    ): VideoDetailsUiState {
        val title: String
        val subtitleParts = ArrayList<String>()
        var plot = video.descriptionBody.orEmpty()

        when (video) {
            is Episode -> {
                title = video.showName?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
                val epCode = String.format(
                    Locale.US,
                    "S%02dE%02d",
                    video.seasonNumber,
                    video.episodeNumber
                )
                subtitleParts.add(epCode)
                video.episodeName?.takeIf { it.isNotBlank() }?.let { subtitleParts.add(it) }
                video.episodeDateFormatted?.takeIf { it.isNotBlank() }?.let { subtitleParts.add(it) }
            }
            is Movie -> {
                title = video.name.orEmpty()
                if (video.year > 0) subtitleParts.add(video.year.toString())
                if (video.rating > 0f) {
                    subtitleParts.add(String.format(Locale.US, "★ %.1f", video.rating))
                }
                video.contentRating?.takeIf { it.isNotBlank() }?.let { subtitleParts.add(it) }
            }
            else -> {
                title = video.name.orEmpty()
            }
        }

        if (plot.isBlank() && tags != null) {
            plot = tags.plot.orEmpty()
        }

        val durationMs = video.durationMs
        val resumeMs = video.resumeMs
        val durationLabel = if (durationMs > 0) formatDuration(durationMs) else ""
        if (durationLabel.isNotBlank()) subtitleParts.add(durationLabel)

        val canResume = resumeMs > 0 && (durationMs <= 0 || resumeMs < durationMs)
        val resumeLabel = if (canResume) formatDuration(resumeMs) else null
        val progress = if (durationMs > 0 && resumeMs > 0) {
            (resumeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val badges = ArrayList<String>()
        when (video.normalizedDefinition) {
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K -> badges.add("4K")
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P -> badges.add("1080p")
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P -> badges.add("720p")
        }
        if (video.is3D) badges.add("3D")

        val director = tags?.directorsFormatted.orEmpty()
        val actors = tags?.actorsFormatted.orEmpty()
        val genres = when (tags) {
            is MovieTags -> tags.genresFormatted.orEmpty()
            is ShowTags -> tags.genresFormatted.orEmpty()
            else -> ""
        }

        val posterModel = resolveUriModel(video.posterUri)
        val tagBackdrop = tags?.backdrop?.takeIf { it.exists() }
            ?: tags?.defaultBackdrop?.largeUrl?.takeIf { it.isNotBlank() }
        val backdropModel = cursorBackdrop ?: tagBackdrop ?: posterModel

        val sizeLabel = if (video.size > 0) {
            Formatter.formatShortFileSize(appContext, video.size)
        } else {
            ""
        }

        return VideoDetailsUiState(
            isLoading = false,
            video = video,
            title = title,
            subtitle = subtitleParts.joinToString(" · "),
            plot = plot,
            durationLabel = durationLabel,
            resumeLabel = resumeLabel,
            progressFraction = progress,
            canResume = canResume,
            isWatched = video.isWatched,
            posterModel = posterModel,
            backdropModel = backdropModel,
            badges = badges,
            director = director,
            actors = actors,
            genres = genres,
            filePath = video.filePath.orEmpty(),
            fileSizeLabel = sizeLabel
        )
    }

    private fun formatDuration(durationMs: Int): String {
        val totalMinutes = (durationMs / 60_000).coerceAtLeast(1)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) {
            String.format(Locale.US, "%dh %02dm", hours, minutes)
        } else {
            String.format(Locale.US, "%dm", minutes)
        }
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
}
