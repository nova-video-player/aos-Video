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

import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.data.VideoQualityProfile
import com.archos.mediacenter.video.ui.data.VideoVersionResolver
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediaprovider.video.VideoStore
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The first page may collapse several files into one poster. Only raw rows indicate a full page. */
internal suspend fun parseVideosCursor(cursor: android.database.Cursor): Pair<List<HomeVideoItem>, Int> {
    val rawRows = ArrayList<Pair<Video, Any?>>()
    var rawRowCount = 0
    LauncherPerfTracer.trace("Nova.bind.videos") {
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList<HomeVideoItem>() to 0
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            val backdropFileCol =
                c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
            val backdropUrlCol =
                c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
            do {
                currentCoroutineContext().ensureActive()
                rawRowCount++
                val obj = runCatching { mapper.bind(c) }.getOrNull()
                if (obj is Video) {
                    val backdropModel = resolveImageModel(
                        filePath = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null,
                        urlOrUri = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
                    )
                    rawRows.add(obj to backdropModel)
                }
            } while (c.moveToNext())
        }
    }
    currentCoroutineContext().ensureActive()
    val selected = LauncherPerfTracer.trace("Nova.select.versions") {
        VideoVersionResolver.resolve(rawRows, videoOf = { it.first })
    }
    val items = selected.map { candidate ->
        currentCoroutineContext().ensureActive()
        mapVideoToItem(
            video = candidate.payload.first,
            backdropModel = candidate.payload.second,
            profile = candidate.profile,
            watched = candidate.isWatched,
            versionCount = candidate.versionCount
        )
    }
    return items to rawRowCount
}

private fun mapVideoToItem(
    video: Video,
    backdropModel: Any?,
    profile: VideoQualityProfile,
    watched: Boolean,
    versionCount: Int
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
            val parts = ArrayList<String>(2)
            if (year > 0) parts.add(year.toString())
            if (rating > 0f) parts.add(String.format(Locale.US, "★ %.1f", rating))
            subtitle = parts.joinToString(" · ")
        }
        else -> {
            title = video.name.orEmpty()
            subtitle = ""
        }
    }

    val duration = video.durationMs
    val resume = video.resumeMs
    val progress = if (!watched && duration > 0 && resume > 0) {
        (resume.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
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
        progressFraction = progress,
        isWatched = watched,
        resolutionBadge = profile.resolutionBadge,
        technicalBadges = profile.toTechnicalBadges(versionCount),
        isTvShow = false,
        scraperId = if (video is Movie) video.movieId else -1L
    )
}
