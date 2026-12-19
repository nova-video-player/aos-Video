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
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.model.CollectionDetailsUiState
import com.archos.mediacenter.video.ui.model.CollectionMovieItem
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.utils.DbUtils
import com.archos.mediaprovider.video.ScraperStore.MovieCollections
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.ScraperImage
import com.archos.mediascraper.themoviedb3.MovieCollectionImages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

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
        val sql = buildCollectionsRawSql(
            extraMovieWhere = extraMovieWhere,
            hideWatched = hideWatched
        )
        val cursor = runCatching {
            appContext.contentResolver.query(VideoStore.RAW_QUERY, null, sql, null, null)
        }.getOrNull() ?: return@withContext emptyList()

        val result = ArrayList<HomeVideoItem>()
        cursor.use { c ->
            if (!c.moveToFirst()) return@withContext emptyList()
            val idCol = c.getColumnIndex(COL_ID)
            val nameCol = c.getColumnIndex(COL_NAME)
            val descCol = c.getColumnIndex(COL_DESC)
            val posterFileCol = c.getColumnIndex(COL_POSTER_FILE)
            val posterUrlCol = c.getColumnIndex(COL_POSTER_URL)
            val backdropFileCol = c.getColumnIndex(COL_BACKDROP_FILE)
            val backdropUrlCol = c.getColumnIndex(COL_BACKDROP_URL)
            val fallbackPosterCol = c.getColumnIndex(COL_FALLBACK_POSTER)
            val fallbackBackdropCol = c.getColumnIndex(COL_FALLBACK_BACKDROP)
            val countCol = c.getColumnIndex(COL_MOVIE_COUNT)
            val watchedCol = c.getColumnIndex(COL_WATCHED_COUNT)
            val minYearCol = c.getColumnIndex(COL_MIN_YEAR)
            val maxYearCol = c.getColumnIndex(COL_MAX_YEAR)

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
                    buildCollectionMoviesRawSql(),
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
                val nameCol = c.getColumnIndex(COL_NAME)
                val descCol = c.getColumnIndex(COL_DESC)
                name = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                description = if (descCol >= 0) c.getString(descCol).orEmpty() else ""
                poster = ScraperImage.fromCursor(c, ScraperImage.Type.COLLECTION_POSTER)
                backdrop = ScraperImage.fromCursor(c, ScraperImage.Type.COLLECTION_BACKDROP)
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
            val originalLarge = image.largeFile
            val originalThumb = image.thumbFile
            try {
                image.generateFileNames(appContext)
                if (!image.download(appContext)) return@withContext null
                val file = image.largeFileF?.takeIf { it.isFile } ?: return@withContext null
                // A collection stores the selected artwork directly, without a poster/backdrop ID.
                val values = image.toContentValues(collectionId).apply { remove(MovieCollections.ID) }
                val updated = appContext.contentResolver.update(
                    MovieCollections.URI.BASE, values, "${MovieCollections.ID} = ?",
                    arrayOf(collectionId.toString())
                )
                file.takeIf { updated == 1 }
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
        private const val COL_ID = "m_coll_id"
        private const val COL_NAME = "m_coll_name"
        private const val COL_DESC = "m_coll_description"
        private const val COL_POSTER_FILE = "m_coll_po_large_file"
        private const val COL_POSTER_URL = "m_coll_po_large_url"
        private const val COL_BACKDROP_FILE = "m_coll_bd_large_file"
        private const val COL_BACKDROP_URL = "m_coll_bd_large_url"
        private const val COL_FALLBACK_POSTER = "fallback_poster"
        private const val COL_FALLBACK_BACKDROP = "fallback_backdrop"
        private const val COL_MOVIE_COUNT = "movie_count"
        private const val COL_WATCHED_COUNT = "watched_count"
        private const val COL_MIN_YEAR = "min_year"
        private const val COL_MAX_YEAR = "max_year"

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
        ): List<ArtworkOption> = choices.mapIndexed { index, image ->
            val selected = artworkKey(image) == artworkKey(current)
            val full = image.largeFileF ?: image.largeUrl
            ArtworkOption(
                id = index.toLong(),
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

        /**
         * Indexed raw SQL starting from `movie CROSS JOIN files` grouped by `m.m_coll_id`,
         * joined once per saga to `movie_collection`. Reused for both Movies -> Sagas and
         * Animations -> Sagas (with `extraMovieWhere = GenreUtils.getAnimeSelection(...)`).
         */
        internal fun buildCollectionsRawSql(
            extraMovieWhere: String?,
            hideWatched: Boolean
        ): String {
            // Match sagas by genre, but count the same visible movies shown in details.
            val genreFilter = if (extraMovieWhere.isNullOrBlank()) "" else
                " HAVING MAX(CASE WHEN ($extraMovieWhere) THEN 1 ELSE 0 END) = 1"
            val watchedFilter = if (hideWatched) " AND agg.watched_count < agg.movie_count" else ""
            val movieKey = "CASE WHEN m.m_online_id > 0 THEN m.m_online_id ELSE -m._id END"
            val watched = "(f.${VideoStore.Video.VideoColumns.BOOKMARK} = ${PlayerActivity.LAST_POSITION_END}" +
                " OR f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} = 1)"
            return """
                SELECT
                    c.m_coll_id AS $COL_ID,
                    c.m_coll_name AS $COL_NAME,
                    c.m_coll_description AS $COL_DESC,
                    c.m_coll_po_large_file AS $COL_POSTER_FILE,
                    c.m_coll_po_large_url AS $COL_POSTER_URL,
                    c.m_coll_bd_large_file AS $COL_BACKDROP_FILE,
                    c.m_coll_bd_large_url AS $COL_BACKDROP_URL,
                    agg.fallback_poster AS $COL_FALLBACK_POSTER,
                    agg.fallback_backdrop AS $COL_FALLBACK_BACKDROP,
                    agg.movie_count AS $COL_MOVIE_COUNT,
                    agg.watched_count AS $COL_WATCHED_COUNT,
                    agg.min_year AS $COL_MIN_YEAR,
                    agg.max_year AS $COL_MAX_YEAR
                FROM (
                    SELECT
                        m.m_coll_id AS coll_id,
                        COUNT(DISTINCT $movieKey) AS movie_count,
                        COUNT(DISTINCT CASE WHEN $watched THEN $movieKey END) AS watched_count,
                        MIN(CASE WHEN m.year_movie > 0 THEN m.year_movie ELSE NULL END) AS min_year,
                        MAX(CASE WHEN m.year_movie > 0 THEN m.year_movie ELSE NULL END) AS max_year,
                        MIN(COALESCE(mp.m_po_large_file, m.cover_movie)) AS fallback_poster,
                        MIN(COALESCE(mb.m_bd_large_file, m.backdrop_movie)) AS fallback_backdrop
                    FROM movie AS m
                    CROSS JOIN files AS f ON (f._id = m.video_id)
                    LEFT JOIN movie_posters AS mp ON (m.m_poster_id = mp._id)
                    LEFT JOIN movie_backdrops AS mb ON (m.m_backdrop_id = mb._id)
                    WHERE m.m_coll_id > 0
                      AND f.volume_hidden = 0
                      AND f.media_type = 3
                      AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
                      AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))
                    GROUP BY m.m_coll_id$genreFilter
                ) AS agg
                INNER JOIN movie_collection AS c ON (c.m_coll_id = agg.coll_id)
                WHERE c.m_coll_name IS NOT NULL AND c.m_coll_name != ''$watchedFilter
                ORDER BY COALESCE(NULLIF(c.m_coll_sort_name, ''), c.m_coll_name) COLLATE LOCALIZED ASC
            """.trimIndent()
        }

        internal fun buildCollectionMoviesRawSql(): String = MoviesRepository.buildMoviesRawSql(
            extraWhere = "m.m_coll_id = ?",
            hideWatched = false,
            includeCollection = true,
            sortOrder = "CASE WHEN m.year_movie > 0 THEN 0 ELSE 1 END, m.year_movie, " +
                "m.release_date_movie, m.sort_name_movie COLLATE LOCALIZED, f._id"
        )
    }
}
