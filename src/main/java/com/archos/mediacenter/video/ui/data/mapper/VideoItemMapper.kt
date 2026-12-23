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
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.data.VideoBadgeFormatter
import com.archos.mediacenter.video.ui.data.VideoQualityProfile
import com.archos.mediacenter.video.ui.data.VideoVersionResolver
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediaprovider.video.VideoStore
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private class VideoRow(val video: Video, val backdrop: Any?, val dateAdded: Long)

/** Only raw rows indicate a full page. Several files may collapse into one poster. */
internal suspend fun parseVideosCursor(
    cursor: Cursor
): Pair<List<HomeVideoItem>, Int> {
    val rows = ArrayList<VideoRow>()
    val ratings = HashMap<Float, String>()
    val context = currentCoroutineContext()
    var rawCount = 0
    cursor.use { c ->
        val mapper = VideoCursorMapper()
        mapper.bindColumns(c)
        val added = c.getColumnIndex(VideoStore.MediaColumns.DATE_ADDED)
        val fileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
        val urlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
        LauncherPerfTracer.trace("Nova.bind.videos") {
            while (c.moveToNext()) {
                context.ensureActive()
                rawCount++
                val video = runCatching { mapper.bind(c) }.getOrNull() as? Video ?: continue
                val backdrop = resolveImageModel(
                    filePath = if (fileCol >= 0) c.getString(fileCol) else null,
                    urlOrUri = if (urlCol >= 0) c.getString(urlCol) else null
                )
                rows.add(VideoRow(video, backdrop, if (added >= 0 && video is Movie) c.getLong(added) else 0L))
            }
        }
    }
    context.ensureActive()
    val selected = LauncherPerfTracer.trace("Nova.select.versions") {
        VideoVersionResolver.selectBestCandidates(
            candidates = rows,
            keySelector = {
                context.ensureActive()
                VideoVersionResolver.posterGroupKey(it.video)
            },
            profileSelector = { VideoBadgeFormatter.profileOf(it.video) },
            videoOf = { it.video }
        )
    }
    return LauncherPerfTracer.trace("Nova.build.items") {
        selected.map { candidate ->
            context.ensureActive()
            val video = candidate.payload.video
            mapVideoToItem(
                video = video,
                backdropModel = candidate.payload.backdrop,
                profile = candidate.profile,
                watched = candidate.isWatched,
                versionCount = candidate.versionCount,
                ratings = ratings,
                dateAdded = candidate.payload.dateAdded
            )
        }
    } to rawCount
}

internal fun mapVideoToItem(
    video: Video,
    backdropModel: Any?,
    profile: VideoQualityProfile,
    watched: Boolean,
    versionCount: Int,
    ratings: MutableMap<Float, String>,
    dateAdded: Long = 0
): HomeVideoItem {
    val title: String
    val subtitle: String
    var year = 0
    var rating = 0f

    when (video) {
        is Episode -> {
            title = video.showName?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
            val epCode = String.format(Locale.US, "S%02dE%02d", video.seasonNumber, video.episodeNumber)
            val epName = video.episodeName?.takeIf { it.isNotBlank() }
            subtitle = if (epName != null) "$epCode · $epName" else epCode
        }
        is Movie -> {
            title = video.name.orEmpty()
            year = video.year
            rating = video.rating
            subtitle = movieSubtitle(year, rating, ratings)
        }
        else -> {
            title = video.name.orEmpty()
            subtitle = ""
        }
    }

    val posterModel = resolveUriModel(video.posterUri)
    return HomeVideoItem(
        id = video.id,
        title = title,
        subtitle = subtitle,
        plot = video.descriptionBody.orEmpty(),
        year = year,
        rating = rating,
        posterModel = posterModel,
        backdropModel = backdropModel ?: posterModel,
        progressFraction = progressFraction(video.durationMs, video.resumeMs, watched),
        isWatched = watched,
        resolutionBadge = profile.resolutionBadge,
        technicalBadges = profile.toTechnicalBadges(versionCount),
        isTvShow = false,
        scraperId = if (video is Movie) video.movieId else -1L,
        dateAdded = dateAdded,
        durationMs = if (video is Movie) video.durationMs else 0
    )
}

internal fun movieSubtitle(year: Int, rating: Float, ratings: MutableMap<Float, String>): String {
    val date = if (year > 0) year.toString() else ""
    if (!(rating > 0f)) return date
    val score = ratings.getOrPut(rating) { String.format(Locale.US, "★ %.1f", rating) }
    return if (date.isEmpty()) score else "$date · $score"
}

internal fun progressFraction(duration: Int, resume: Int, watched: Boolean): Float =
    if (!watched && duration > 0 && resume > 0) (resume.toFloat() / duration).coerceIn(0f, 1f) else 0f
