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
import com.archos.mediacenter.video.ui.data.MovieIndexChanged
import com.archos.mediacenter.video.ui.data.MoviePage
import com.archos.mediacenter.video.ui.data.VideoBadgeFormatter
import com.archos.mediacenter.video.ui.data.VideoQualityProfile
import com.archos.mediacenter.video.ui.data.VideoVersionResolver
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieBadgeInput
import com.archos.mediaprovider.video.VideoStore
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private class VideoRow(val video: Video, val backdrop: Any?) {
    // Reuse a computed profile when an intermediate batch is followed by the full grid.
    val profile by lazy(LazyThreadSafetyMode.NONE) { VideoBadgeFormatter.profileOf(video) }
}

/** Only raw rows indicate a full page. Several files may collapse into one poster. */
internal suspend fun parseVideosCursor(
    cursor: Cursor,
    movieGrid: Boolean = false,
    moviePage: MoviePage? = null,
    onProgress: (suspend (List<HomeVideoItem>) -> Unit)? = null
): Pair<List<HomeVideoItem>, Int> {
    val rows = ArrayList<VideoRow>()
    val ratings = HashMap<Float, String>()
    val context = currentCoroutineContext()
    fun cards(): List<HomeVideoItem> {
        context.ensureActive()
        val selected = LauncherPerfTracer.trace("Nova.select.versions") {
            VideoVersionResolver.selectBestCandidates(
                candidates = rows,
                keySelector = {
                    context.ensureActive()
                    VideoVersionResolver.posterGroupKey(it.video)
                },
                profileSelector = { it.profile },
                videoOf = { it.video }
            )
        }
        return selected.mapIndexed { index, candidate ->
            context.ensureActive()
            val video = candidate.payload.video
            val defer = movieGrid && video is Movie && candidate.versionCount == 1 &&
                index + (moviePage?.start ?: 0) >= VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT
            mapVideoToItem(
                video = video,
                backdropModel = candidate.payload.backdrop,
                profile = if (defer) null else candidate.profile,
                watched = candidate.isWatched,
                versionCount = candidate.versionCount,
                ratings = ratings
            )
        }
    }

    var rawCount = 0
    cursor.use { c ->
        val mapper = VideoCursorMapper()
        mapper.bindColumns(c)
        val fileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
        val urlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
        fun readUntil(limit: Int) = LauncherPerfTracer.trace("Nova.bind.videos") {
            while (rawCount < limit && c.moveToNext()) {
                context.ensureActive()
                rawCount++
                val video = runCatching { mapper.bind(c) }.getOrNull() as? Video ?: continue
                val backdrop = resolveImageModel(
                    filePath = if (fileCol >= 0) c.getString(fileCol) else null,
                    urlOrUri = if (urlCol >= 0) c.getString(urlCol) else null
                )
                rows.add(VideoRow(video, backdrop))
            }
        }

        // Give fast D-pad scrolling more rows while the rest of a large cursor is bound.
        // Reuse the same cursor and publish only complete results to the pane cache.
        val batch = VideoQuerySpec.INITIAL_LIBRARY_BATCH_LIMIT * 3
        if (onProgress != null && c.count > batch * 2) {
            readUntil(batch)
            onProgress(cards())
        }
        readUntil(Int.MAX_VALUE)
    }
    if (moviePage != null) {
        check(rows.size == rawCount && rows.all { it.video is Movie }) { "Invalid movie page" }
        rows.sortBy { moviePage.position(it.video as Movie) }
        if (!moviePage.matches(rows.map { it.video as Movie })) throw MovieIndexChanged()
    }
    return cards() to rawCount
}

private fun mapVideoToItem(
    video: Video,
    backdropModel: Any?,
    profile: VideoQualityProfile?,
    watched: Boolean,
    versionCount: Int,
    ratings: MutableMap<Float, String>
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
            if (rating > 0f) parts.add(ratings.getOrPut(rating) { String.format(Locale.US, "★ %.1f", rating) })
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
    val deferred = if (profile == null) MovieBadgeInput(
        definition = video.normalizedDefinition,
        videoFormat = video.calculatedVideoFormat,
        guessedVideoFormat = video.guessedVideoFormat,
        audioFormat = video.calculatedBestAudioFormat,
        guessedAudioFormat = video.guessedAudioFormat,
        is3d = video.is3D,
        fileName = video.filePath.orEmpty().substringAfterLast('/')
    ) else null
    val resolution = profile?.resolutionBadge ?: deferred?.let { VideoBadgeFormatter.resolutionBadge(it.definition) }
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
        resolutionBadge = resolution,
        technicalBadges = profile?.toTechnicalBadges(versionCount) ?: listOfNotNull(resolution),
        deferredBadges = deferred,
        isTvShow = false,
        scraperId = if (video is Movie) video.movieId else -1L
    )
}
