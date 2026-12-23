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
package com.archos.mediacenter.video.ui.data.mapper

import android.database.Cursor
import android.net.Uri
import android.provider.BaseColumns
import android.provider.MediaStore
import com.archos.mediacenter.utils.trakt.Trakt
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.data.VideoBadgeFormatter
import com.archos.mediacenter.video.ui.data.VideoVersionResolver
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieBadgeInput
import com.archos.mediacenter.video.utils.VideoUtils
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Only for MovieQueries' grid projection. Read each cursor window once and keep
 * playback objects, decoded network filenames and artwork URIs out of the scan.
 */
internal suspend fun parseMovieGridCursor(cursor: Cursor): List<HomeVideoItem> {
    val context = currentCoroutineContext()
    val rows = cursor.use { c ->
        val columns = MovieGridColumns(c)
        LauncherPerfTracer.trace("Nova.bind.videos") {
            val result = ArrayList<GridMovie>(c.count)
            while (c.moveToNext()) {
                context.ensureActive()
                result.add(columns.read(c))
            }
            result
        }
    }
    val selected = LauncherPerfTracer.trace("Nova.select.versions") {
        VideoVersionResolver.selectVersions(
            candidates = rows,
            keySelector = {
                context.ensureActive()
                // Match BucketQueries.MOVIE_KEY. Online and local IDs occupy
                // opposite halves of the key space, preserving first-seen order.
                if (it.onlineId > 0) it.onlineId else -it.movieId
            },
            profileSelector = { it.profile() },
            seen = { it.seen },
            resume = { it.resume },
            lastPlayed = { it.lastPlayed },
            resolutionRank = { VideoBadgeFormatter.resolutionRank(it.badges.definition) }
        )
    }
    return LauncherPerfTracer.trace("Nova.build.items") {
        val ratings = HashMap<Float, String>()
        selected.map { candidate ->
            context.ensureActive()
            val row = candidate.payload
            // Only tied resolutions require codec parsing during selection. Leave
            // the rest to the settled hero, including the first visible posters.
            val profile = candidate.cachedProfile
            val count = candidate.versionCount
            val resolution = VideoBadgeFormatter.resolutionBadge(row.badges.definition)
            val poster = posterModel(row.cover)
            HomeVideoItem(
                id = row.id,
                title = row.title,
                subtitle = movieSubtitle(row.year, row.rating, ratings),
                plot = "",
                year = row.year,
                rating = row.rating,
                posterModel = poster,
                backdropModel = poster,
                progressFraction = progressFraction(row.duration, row.resume, candidate.isWatched),
                isWatched = candidate.isWatched,
                resolutionBadge = resolution,
                technicalBadges = profile?.toTechnicalBadges(count)
                    ?: VideoBadgeFormatter.previewBadges(resolution, count),
                deferredBadges = when {
                    profile != null -> null
                    count == 1 -> row.badges
                    else -> row.badges.copy(versionCount = count)
                },
                deferredMovieHero = true,
                scraperId = row.movieId,
                durationMs = row.duration,
                dateAdded = row.dateAdded
            )
        }
    }
}

// Preserve VideoCursorMapper's file URI semantics for escaped or unusual paths.
private fun posterModel(path: String?): Any? = when {
    path.isNullOrEmpty() -> null
    path.startsWith('/') && '%' !in path && '#' !in path && '?' !in path -> File(path)
    else -> resolveUriModel(Uri.parse("file://$path"))
}

private class GridMovie(
    val id: Long, val movieId: Long, val onlineId: Long,
    val title: String, val year: Int, val rating: Float, val cover: String?,
    val duration: Int, val resume: Int, val seen: Boolean, val lastPlayed: Long, val dateAdded: Long,
    val badges: MovieBadgeInput, val size: Long, val path: String?
) {
    fun profile() = VideoBadgeFormatter.profileOf(
        badges, size, VideoBadgeFormatter.localityRank(VideoUtils.getFileUriFromMediaLibPath(path))
    )
}

private class MovieGridColumns(c: Cursor) {
    private val id = c.getColumnIndexOrThrow(BaseColumns._ID)
    private val movieId = c.getColumnIndexOrThrow(VideoColumns.SCRAPER_MOVIE_ID)
    private val onlineId = c.getColumnIndexOrThrow(VideoColumns.SCRAPER_ONLINE_ID)
    private val title = c.getColumnIndexOrThrow(VideoLoader.COLUMN_NAME)
    private val year = c.getColumnIndexOrThrow(VideoLoader.COLUMN_DATE)
    private val rating = c.getColumnIndexOrThrow(VideoLoader.COLUMN_RATING)
    private val cover = c.getColumnIndexOrThrow(VideoLoader.COLUMN_COVER_PATH)
    private val duration = c.getColumnIndexOrThrow(VideoColumns.DURATION)
    private val resume = c.getColumnIndexOrThrow(VideoColumns.BOOKMARK)
    private val seen = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_TRAKT_SEEN)
    private val dateAdded = c.getColumnIndexOrThrow(VideoStore.MediaColumns.DATE_ADDED)
    private val lastPlayed = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_LAST_TIME_PLAYED)
    private val size = c.getColumnIndexOrThrow(VideoColumns.SIZE)
    private val path = c.getColumnIndexOrThrow(VideoStore.MediaColumns.DATA)
    private val width = c.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.WIDTH)
    private val height = c.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.HEIGHT)
    private val definition = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_VIDEO_DEFINITION)
    private val video = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT)
    private val guessedVideo = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT)
    private val audio = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT)
    private val guessedAudio = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT)
    private val stereo = c.getColumnIndexOrThrow(VideoColumns.ARCHOS_VIDEO_STEREO)

    fun read(c: Cursor): GridMovie {
        val filePath = c.getString(path)
        val badges = MovieBadgeInput(
            definition = Video.normalizeDefinition(c.getInt(width), c.getInt(height), c.getInt(definition)),
            videoFormat = c.getString(video),
            guessedVideoFormat = c.getString(guessedVideo),
            audioFormat = c.getString(audio),
            guessedAudioFormat = c.getString(guessedAudio),
            is3d = c.getInt(stereo) > VideoColumns.ARCHOS_STEREO_2D,
            fileName = filePath.orEmpty().substringAfterLast('/')
        )
        return GridMovie(
            c.getLong(id), c.getLong(movieId), c.getLong(onlineId),
            c.getString(title).orEmpty(), c.getInt(year), c.getFloat(rating), c.getString(cover),
            c.getInt(duration), c.getInt(resume), c.getInt(seen) == Trakt.TRAKT_DB_MARKED,
            c.getLong(lastPlayed), c.getLong(dateAdded), badges, c.getLong(size), filePath
        )
    }
}
