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
import android.util.Log
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.`object`.Collection as MovieCollection
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.data.query.CollectionQueries
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.model.CollectionDetailsUiState
import com.archos.mediacenter.video.ui.model.CollectionMovieItem
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.utils.DbUtils
import com.archos.mediaprovider.video.ScraperStore.MovieCollections
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.ScraperImage
import com.archos.mediascraper.themoviedb3.MovieCollectionImages
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CollectionDetailsResult(
    val uiState: CollectionDetailsUiState,
    val resumeVideo: Video?,
    val poster: ScraperImage? = null,
    val backdrop: ScraperImage? = null
)

internal data class CollectionArtwork(
    val posters: List<ScraperImage>,
    val backdrops: List<ScraperImage>
)

class CollectionDetailsRepository(context: Context) {

    private val appContext = context.applicationContext

    suspend fun loadAllCollections(
        extraMovieWhere: String?,
        hideWatched: Boolean
    ): List<HomeVideoItem> = withContext(Dispatchers.IO) {
        val sql = CollectionQueries.buildCollectionsRawSql(
            extraMovieWhere = extraMovieWhere,
            hideWatched = hideWatched
        )
        val cursor = runCatching {
            appContext.contentResolver.query(VideoStore.RAW_QUERY, null, sql, null, null)
        }.getOrNull() ?: return@withContext emptyList()

        val result = ArrayList<HomeVideoItem>()
        cursor.use { c ->
            if (!c.moveToFirst()) return@withContext emptyList()
            val idCol = c.getColumnIndex(CollectionQueries.COL_ID)
            val nameCol = c.getColumnIndex(CollectionQueries.COL_NAME)
            val descCol = c.getColumnIndex(CollectionQueries.COL_DESC)
            val posterFileCol = c.getColumnIndex(CollectionQueries.COL_POSTER_FILE)
            val posterUrlCol = c.getColumnIndex(CollectionQueries.COL_POSTER_URL)
            val backdropFileCol = c.getColumnIndex(CollectionQueries.COL_BACKDROP_FILE)
            val backdropUrlCol = c.getColumnIndex(CollectionQueries.COL_BACKDROP_URL)
            val fallbackPosterCol = c.getColumnIndex(CollectionQueries.COL_FALLBACK_POSTER)
            val fallbackBackdropCol = c.getColumnIndex(CollectionQueries.COL_FALLBACK_BACKDROP)
            val countCol = c.getColumnIndex(CollectionQueries.COL_MOVIE_COUNT)
            val watchedCol = c.getColumnIndex(CollectionQueries.COL_WATCHED_COUNT)
            val minYearCol = c.getColumnIndex(CollectionQueries.COL_MIN_YEAR)
            val maxYearCol = c.getColumnIndex(CollectionQueries.COL_MAX_YEAR)

            do {
                val id = if (idCol >= 0) c.getLong(idCol) else continue
                val name = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                if (name.isBlank()) continue
                val desc = if (descCol >= 0) c.getString(descCol).orEmpty() else ""
                val posterFile = if (posterFileCol >= 0) c.getString(posterFileCol) else null
                val posterUrl = if (posterUrlCol >= 0) c.getString(posterUrlCol) else null
                val backdropFile = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null
                val backdropUrl = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
                val fallbackPoster = if (fallbackPosterCol >= 0) c.getString(fallbackPosterCol) else null
                val fallbackBackdrop = if (fallbackBackdropCol >= 0) c.getString(fallbackBackdropCol) else null
                val movieCount = if (countCol >= 0) c.getInt(countCol) else 0
                val watchedCount = if (watchedCol >= 0) c.getInt(watchedCol) else 0
                val minYear = if (minYearCol >= 0) c.getInt(minYearCol) else 0
                val maxYear = if (maxYearCol >= 0) c.getInt(maxYearCol) else 0

                val posterModel = resolveImageModel(posterFile, posterUrl)
                    ?: resolveImageModel(fallbackPoster, null)
                val backdropModel = resolveImageModel(backdropFile, backdropUrl)
                    ?: resolveImageModel(fallbackBackdrop, null)
                    ?: posterModel

                val subtitle = formatCollectionSubtitle(
                    movieCountLabel = movieCountLabel(movieCount),
                    minYear = minYear,
                    maxYear = maxYear,
                    avgRating = 0f
                )

                result.add(
                    HomeVideoItem(
                        id = id,
                        title = name,
                        subtitle = subtitle,
                        plot = desc,
                        year = minYear,
                        rating = 0f,
                        posterModel = posterModel,
                        backdropModel = backdropModel,
                        progressFraction = if (movieCount > 0 && watchedCount in 1 until movieCount) {
                            watchedCount.toFloat() / movieCount.toFloat()
                        } else {
                            0f
                        },
                        isWatched = movieCount > 0 && watchedCount >= movieCount,
                        resolutionBadge = null,
                        technicalBadges = emptyList(),
                        isTvShow = false,
                        isCollection = true,
                        scraperId = id
                    )
                )
            } while (c.moveToNext())
        }
        result
    }

    suspend fun loadCollectionDetails(collectionId: Long): CollectionDetailsResult =
        withContext(Dispatchers.IO) {
            if (collectionId <= 0L) {
                return@withContext CollectionDetailsResult(
                    uiState = CollectionDetailsUiState(
                        isLoading = false,
                        isMissing = true,
                        collectionId = collectionId
                    ),
                    resumeVideo = null
                )
            }

            val cursor = runCatching {
                appContext.contentResolver.query(
                    VideoStore.RAW_QUERY,
                    null,
                    CollectionQueries.buildCollectionMoviesRawSql(),
                    arrayOf(collectionId.toString()),
                    null
                )
            }.getOrNull()
                ?: return@withContext CollectionDetailsResult(
                    uiState = CollectionDetailsUiState(
                        isLoading = false,
                        isMissing = true,
                        collectionId = collectionId
                    ),
                    resumeVideo = null
                )

            var name = ""
            var description = ""
            val poster: ScraperImage
            val backdrop: ScraperImage
            val rawVideos = ArrayList<Video>()
            val castsByMovie = linkedMapOf<String, String>()

            cursor.use { c ->
                if (!c.moveToFirst()) {
                    return@withContext CollectionDetailsResult(
                        uiState = CollectionDetailsUiState(
                            isLoading = false,
                            isMissing = true,
                            collectionId = collectionId
                        ),
                        resumeVideo = null
                    )
                }
                val nameCol = c.getColumnIndex(CollectionQueries.COL_NAME)
                val descCol = c.getColumnIndex(CollectionQueries.COL_DESC)
                name = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                description = if (descCol >= 0) c.getString(descCol).orEmpty() else ""
                poster = ScraperImage.fromCursor(c, ScraperImage.Type.COLLECTION_POSTER)
                backdrop = ScraperImage.fromCursor(c, ScraperImage.Type.COLLECTION_BACKDROP)
                // The joined cursor's _id belongs to the video, not the selected image.
                poster.id = c.getLong(c.getColumnIndexOrThrow(MovieCollections.POSTER_ID))
                backdrop.id = c.getLong(c.getColumnIndexOrThrow(MovieCollections.BACKDROP_ID))
                // A cache cleanup can leave stale paths. Prefer the URL in that case.
                if (poster.largeFileF?.isFile != true) poster.largeFile = null
                if (backdrop.largeFileF?.isFile != true) backdrop.largeFile = null

                val actorsCol = c.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_M_ACTORS)
                val mapper = VideoCursorMapper()
                mapper.bindColumns(c)
                do {
                    val bound = runCatching { mapper.bind(c) }.getOrNull()
                    if (bound is Video) {
                        rawVideos.add(bound)
                        val actors = c.getString(actorsCol)
                        if (!actors.isNullOrBlank()) {
                            // Keep one billing list per movie, even when the library holds several files.
                            val key = VideoBadgeFormatter.posterGroupKey(bound)
                            if (key !in castsByMovie) castsByMovie[key] = actors
                        }
                    }
                } while (c.moveToNext())
            }

            val versions = rawVideos.groupBy(VideoBadgeFormatter::posterGroupKey)
            val selected = VideoBadgeFormatter.selectBestCandidates(
                candidates = rawVideos,
                keySelector = { VideoBadgeFormatter.posterGroupKey(it) },
                profileSelector = { VideoBadgeFormatter.profileOf(it) }
            )

            val moviesWithVideos = selected.map { candidate ->
                val copies = versions.getValue(VideoBadgeFormatter.posterGroupKey(candidate.payload))
                val isWatched = copies.any { it.isWatched || it.resumeMs == PlayerActivity.LAST_POSITION_END }
                val video = if (isWatched) candidate.payload else {
                    copies.filter { it.resumeMs > 0 }.maxByOrNull { it.lastPlayed } ?: candidate.payload
                }
                val profile = if (video === candidate.payload) candidate.profile else VideoBadgeFormatter.profileOf(video)
                val year = if (video is Movie) video.year else 0
                val rating = if (video is Movie) video.rating else 0f
                val durationMs = video.durationMs
                val resumeMs = video.resumeMs
                val progress = if (!isWatched && durationMs > 0 && resumeMs > 0 && resumeMs != PlayerActivity.LAST_POSITION_END) {
                    (resumeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val durationLabel = if (durationMs > 0) VideoDetailsRepository.formatDuration(durationMs) else ""

                CollectionMovieItem(
                    videoId = video.id,
                    title = video.name.orEmpty(),
                    year = year,
                    rating = rating,
                    durationLabel = durationLabel,
                    plot = video.descriptionBody.orEmpty(),
                    posterModel = resolveUriModel(video.posterUri),
                    progressFraction = progress,
                    isWatched = isWatched,
                    resolutionBadge = profile.resolutionBadge,
                    technicalBadges = profile.toTechnicalBadges(candidate.versionCount)
                ) to video
            }

            val movies = moviesWithVideos.map { it.first }
            val years = movies.mapNotNull { it.year.takeIf { y -> y > 0 } }
            val ratings = movies.mapNotNull { it.rating.takeIf { r -> r > 0f } }
            val avgRating = if (ratings.isNotEmpty()) ratings.average().toFloat() else 0f
            val watchedCount = movies.count { it.isWatched }
            val movieCount = movies.size
            val resumePair = pickResumeMovie(moviesWithVideos)

            val firstMoviePoster = movies.firstOrNull()?.posterModel
            val posterModel = resolveImageModel(poster.largeFile, poster.largeUrl) ?: firstMoviePoster
            val backdropModel = resolveImageModel(backdrop.largeFile, backdrop.largeUrl) ?: posterModel

            CollectionDetailsResult(
                uiState = CollectionDetailsUiState(
                    isLoading = false,
                    isMissing = false,
                    isLoadingMovies = false,
                    collectionId = collectionId,
                    title = name,
                    subtitle = formatCollectionSubtitle(
                        movieCountLabel = movieCountLabel(movieCount),
                        minYear = years.minOrNull() ?: 0,
                        maxYear = years.maxOrNull() ?: 0,
                        avgRating = avgRating
                    ),
                    plot = description,
                    actors = collectionCast(castsByMovie.values),
                    movieCount = movieCount,
                    watchedCount = watchedCount,
                    isWatched = movieCount > 0 && watchedCount >= movieCount,
                    posterModel = posterModel,
                    backdropModel = backdropModel,
                    movies = movies,
                    resumeMovie = resumePair?.first
                ),
                resumeVideo = resumePair?.second,
                poster = poster,
                backdrop = backdrop
            )
        }

    internal suspend fun loadArtwork(details: CollectionDetailsResult): CollectionArtwork? =
        withContext(Dispatchers.IO) {
            try {
                val images = MovieCollectionImages.load(appContext, details.uiState.collectionId)
                CollectionArtwork(
                    artworkChoices(details.poster, images.posters),
                    artworkChoices(details.backdrop, images.backdrops)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Optional network metadata. Keep the local details usable offline.
                Log.w("CollectionDetails", "Artwork lookup failed (${e.javaClass.simpleName})")
                null
            }
        }

    internal suspend fun applyArtwork(collectionId: Long, image: ScraperImage): File? =
        withContext(Dispatchers.IO) {
            if (image.remoteId != collectionId || image.id <= 0) return@withContext null
            val originalLarge = image.largeFile
            val originalThumb = image.thumbFile
            try {
                image.generateFileNames(appContext)
                if (!image.download(appContext)) return@withContext null
                val file = image.largeFileF?.takeIf { it.isFile } ?: return@withContext null
                file.takeIf { image.setAsDefault(appContext) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CollectionDetails", "Artwork save failed (${e.javaClass.simpleName})")
                null
            } finally {
                // A failed download must not replace the remote preview with a missing file.
                if (image.largeFileF?.isFile != true) {
                    image.largeFile = originalLarge
                    image.thumbFile = originalThumb
                }
            }
        }

    suspend fun setWatchedForCollection(state: CollectionDetailsUiState, watched: Boolean) =
        withContext(Dispatchers.IO) {
            val collection = MovieCollection(
                state.collectionId, state.title, null, null, 1, state.movieCount, state.watchedCount
            )
            if (watched) DbUtils.markAsRead(appContext, collection)
            else DbUtils.markAsNotRead(appContext, collection)
        }

    private fun movieCountLabel(count: Int) =
        appContext.resources.getQuantityString(R.plurals.Nmovies, count, count)

    private fun resolveUriModel(uri: Uri?): Any? {
        if (uri == null) return null
        val path = uri.path
        if ((uri.scheme == null || uri.scheme == "file") && !path.isNullOrBlank()) {
            return File(path)
        }
        return uri
    }

    private fun resolveImageModel(filePath: String?, urlOrUri: String?): Any? {
        if (!filePath.isNullOrBlank()) return File(filePath)
        if (!urlOrUri.isNullOrBlank()) return urlOrUri
        return null
    }

    companion object {
        private fun artworkKey(image: ScraperImage?): String? =
            image?.largeUrl?.takeIf { it.isNotBlank() }?.substringAfterLast('/')
                ?: image?.largeFile?.takeIf { it.isNotBlank() }

        internal fun artworkChoices(
            current: ScraperImage?,
            alternatives: List<ScraperImage>
        ): List<ScraperImage> {
            // Keep the original available for undo even if TMDb no longer lists it.
            val original = current?.takeIf { artworkKey(it) != null }
            val choices = (listOfNotNull(original) + alternatives).distinctBy(::artworkKey)
            return if (original != null && choices.size == 1) emptyList() else choices
        }

        internal fun artworkOptions(
            choices: List<ScraperImage>,
            current: ScraperImage?
        ): List<ArtworkOption> = choices.map { image ->
            val selected = artworkKey(image) == artworkKey(current)
            val full = image.largeFileF ?: image.largeUrl
            ArtworkOption(
                id = image.id,
                previewModel = image.largeFileF ?: image.thumbUrl ?: full,
                fullModel = full,
                isSelected = selected
            )
        }

        /** Rank recurring actors first, then billing position and chronological first appearance. */
        internal fun collectionCast(movieCasts: Iterable<String>): String {
            class Credit(val name: String, var billing: Int) {
                var appearances = 0
                val roles = linkedSetOf<String>()
            }

            val credits = linkedMapOf<String, Credit>()
            for (cast in movieCasts) {
                val seen = hashSetOf<String>()
                splitCredits(cast).forEachIndexed { index, entry ->
                    val name = entry.substringBefore(" (").trim()
                    if (name.isEmpty()) return@forEachIndexed
                    val key = name.lowercase()
                    val credit = credits.getOrPut(key) { Credit(name, index) }
                    if (seen.add(key)) credit.appearances++
                    credit.billing = minOf(credit.billing, index)
                    val role = entry.substringAfter(" (", "").removeSuffix(")").trim()
                    if (role.isNotEmpty()) credit.roles.add(role)
                }
            }
            return credits.values
                .sortedWith(compareByDescending<Credit> { it.appearances }.thenBy { it.billing })
                .joinToString(", ") { credit ->
                    if (credit.roles.isEmpty()) credit.name
                    else "${credit.name} (${credit.roles.joinToString(" / ")})"
                }
        }

        // BaseTags formats credits as "Actor (Role), Actor". A role may itself contain commas.
        private fun splitCredits(cast: String): List<String> = buildList {
            var start = 0
            var depth = 0
            cast.forEachIndexed { index, ch ->
                when (ch) {
                    '(' -> depth++
                    ')' -> if (depth > 0) depth--
                    ',' -> if (depth == 0) {
                        add(cast.substring(start, index).trim())
                        start = index + 1
                    }
                }
            }
            add(cast.substring(start).trim())
        }

        internal fun <T> pickResumeMovie(
            movies: List<Pair<CollectionMovieItem, T>>
        ): Pair<CollectionMovieItem, T>? {
            if (movies.isEmpty()) return null
            return movies.firstOrNull { it.first.progressFraction > 0f && !it.first.isWatched }
                ?: movies.firstOrNull { !it.first.isWatched }
                ?: movies.first()
        }

        internal fun formatCollectionSubtitle(
            movieCountLabel: String,
            minYear: Int,
            maxYear: Int,
            avgRating: Float
        ): String {
            val parts = ArrayList<String>(3)
            parts.add(movieCountLabel)
            if (minYear > 0 && maxYear > minYear) {
                parts.add("$minYear–$maxYear")
            } else if (minYear > 0) {
                parts.add(minYear.toString())
            }
            if (avgRating > 0f) {
                parts.add(String.format(Locale.US, "★ %.1f", avgRating))
            }
            return parts.joinToString(" · ")
        }
    }
}
