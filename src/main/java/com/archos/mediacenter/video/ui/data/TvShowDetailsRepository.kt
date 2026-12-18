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
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.SeasonsLoader
import com.archos.mediacenter.video.browser.loader.TvshowLoader
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.model.EpisodeRowItem
import com.archos.mediacenter.video.ui.model.SeasonInfo
import com.archos.mediacenter.video.ui.model.TrailerItem
import com.archos.mediacenter.video.ui.model.TvShowDetailsUiState
import com.archos.mediacenter.video.ui.model.WebLinkItem
import com.archos.mediacenter.video.utils.DbUtils
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.Scraper
import com.archos.mediascraper.ScraperImage
import com.archos.mediascraper.ShowTags
import com.archos.mediascraper.TagsFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class TvShowBaseResult(
    val uiState: TvShowDetailsUiState,
    val episodesBySeason: Map<Int, List<EpisodeRowItem>>,
    val resumeVideo: Video?
)

data class TvShowTagsResult(
    val plot: String,
    val genres: String,
    val actors: String,
    val studios: String,
    val backdropModel: Any?,
    val trailers: List<TrailerItem>,
    val posters: List<ArtworkOption>,
    val backdrops: List<ArtworkOption>,
    val webLinks: List<WebLinkItem>,
    val rawPosters: List<ScraperImage>,
    val rawBackdrops: List<ScraperImage>
)

class TvShowDetailsRepository(context: Context) {

    private val appContext = context.applicationContext

    suspend fun loadShowBase(
        showId: Long,
        preferredSeasonNumber: Int?
    ): TvShowBaseResult = withContext(Dispatchers.IO) {
        if (showId <= 0L) {
            return@withContext TvShowBaseResult(
                uiState = TvShowDetailsUiState(isLoading = false, isMissing = true, showId = showId),
                episodesBySeason = emptyMap(),
                resumeVideo = null
            )
        }

        val header = queryShowHeader(showId)
            ?: return@withContext TvShowBaseResult(
                uiState = TvShowDetailsUiState(isLoading = false, isMissing = true, showId = showId),
                episodesBySeason = emptyMap(),
                resumeVideo = null
            )

        val seasons = querySeasons(showId)
        val allEpisodesWithVideos = queryAllEpisodes(showId)
        val episodesBySeason = LinkedHashMap<Int, List<EpisodeRowItem>>()
        allEpisodesWithVideos.groupBy { it.first.seasonNumber }.forEach { (season, list) ->
            episodesBySeason[season] = list.map { it.first }
        }

        val resumePair = pickResumeEpisode(allEpisodesWithVideos)
        val chosenSeason = preferredSeasonNumber?.takeIf { s -> seasons.any { it.seasonNumber == s } }
            ?: resumePair?.first?.seasonNumber?.takeIf { s -> seasons.any { it.seasonNumber == s } }
            ?: seasons.firstOrNull()?.seasonNumber

        val seasonEpisodes = chosenSeason?.let { episodesBySeason[it] }.orEmpty()

        TvShowBaseResult(
            uiState = header.copy(
                isLoading = false,
                isMissing = false,
                seasons = seasons,
                selectedSeasonNumber = chosenSeason,
                isLoadingEpisodes = false,
                episodes = seasonEpisodes,
                resumeEpisode = resumePair?.first
            ),
            episodesBySeason = episodesBySeason,
            resumeVideo = resumePair?.second
        )
    }

    suspend fun loadShowTags(showId: Long, currentPosterPath: String?): TvShowTagsResult? =
        withContext(Dispatchers.IO) {
            if (showId <= 0L) return@withContext null
            val tags: ShowTags = runCatching {
                TagsFactory.buildShowTags(appContext, showId)
            }.getOrNull() ?: return@withContext null

            val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
            val hideTrailers = prefs.getBoolean(
                VideoPreferencesCommon.KEY_HIDE_TRAILER_ROW,
                VideoPreferencesCommon.HIDE_TRAILER_ROW_DEFAULT
            )
            val trailers = if (!hideTrailers) {
                runCatching { tags.getAllTrailersInDb(appContext) }.getOrNull()
                    .orEmpty()
                    .mapIndexedNotNull { idx, trailer ->
                        val url = trailer.url?.toString()?.takeIf { it.isNotBlank() }
                            ?: return@mapIndexedNotNull null
                        val name = trailer.mName?.takeIf { it.isNotBlank() }
                            ?: appContext.getString(R.string.scrap_trailer)
                        TrailerItem(
                            key = "show_tr_${idx}_${trailer.mVideoKey.orEmpty()}",
                            name = name,
                            site = trailer.mSite.orEmpty(),
                            url = url
                        )
                    }
            } else {
                emptyList()
            }

            val rawPosters = runCatching { tags.getAllPostersInDb(appContext) }.getOrNull().orEmpty()
            val posters = rawPosters.mapNotNull { img ->
                val preview: Any = img.thumbUrl?.takeIf { it.isNotBlank() }
                    ?: img.largeUrl?.takeIf { it.isNotBlank() }
                    ?: img.largeFileF?.takeIf { it.exists() }
                    ?: return@mapNotNull null
                val full: Any = img.largeFileF?.takeIf { it.exists() }
                    ?: img.largeUrl?.takeIf { it.isNotBlank() }
                    ?: preview
                val selected = !currentPosterPath.isNullOrBlank() && img.largeFile == currentPosterPath
                ArtworkOption(id = img.id, previewModel = preview, fullModel = full, isSelected = selected)
            }

            val currentBackdropPath = tags.defaultBackdrop?.largeFile
            val rawBackdrops = runCatching { tags.getAllBackdropsInDb(appContext) }.getOrNull().orEmpty()
            val backdrops = rawBackdrops.mapNotNull { img ->
                val preview: Any = img.thumbUrl?.takeIf { it.isNotBlank() }
                    ?: img.largeUrl?.takeIf { it.isNotBlank() }
                    ?: img.largeFileF?.takeIf { it.exists() }
                    ?: return@mapNotNull null
                val full: Any = img.largeFileF?.takeIf { it.exists() }
                    ?: img.largeUrl?.takeIf { it.isNotBlank() }
                    ?: preview
                val selected = !currentBackdropPath.isNullOrBlank() && img.largeFile == currentBackdropPath
                ArtworkOption(id = img.id, previewModel = preview, fullModel = full, isSelected = selected)
            }

            val webLinks = buildShowWebLinks(tags)
            val tagBackdrop = tags.backdrop?.takeIf { it.exists() }
                ?: tags.defaultBackdrop?.largeUrl?.takeIf { it.isNotBlank() }

            TvShowTagsResult(
                plot = tags.plot.orEmpty(),
                genres = tags.genresFormatted.orEmpty(),
                actors = tags.actorsFormatted.orEmpty(),
                studios = tags.studiosFormatted.orEmpty(),
                backdropModel = tagBackdrop,
                trailers = trailers,
                posters = posters,
                backdrops = backdrops,
                webLinks = webLinks,
                rawPosters = rawPosters,
                rawBackdrops = rawBackdrops
            )
        }

    suspend fun setWatchedForShow(showId: Long, watched: Boolean) = withContext(Dispatchers.IO) {
        val videos = queryRawEpisodeVideos(showId = showId, seasonNumber = null)
        videos.forEach { video ->
            if (watched) DbUtils.markAsRead(appContext, video) else DbUtils.markAsNotRead(appContext, video)
        }
    }

    suspend fun setWatchedForSeason(showId: Long, seasonNumber: Int, watched: Boolean) =
        withContext(Dispatchers.IO) {
            val videos = queryRawEpisodeVideos(showId = showId, seasonNumber = seasonNumber)
            videos.forEach { video ->
                if (watched) DbUtils.markAsRead(appContext, video) else DbUtils.markAsNotRead(appContext, video)
            }
        }

    suspend fun applyShowPoster(poster: ScraperImage): Any? = withContext(Dispatchers.IO) {
        runCatching {
            if (poster.download(appContext)) {
                poster.setAsDefault(appContext)
                poster.largeFileF?.takeIf { it.exists() } ?: poster.largeUrl
            } else {
                null
            }
        }.getOrNull()
    }

    suspend fun applyShowBackdrop(backdrop: ScraperImage): Any? = withContext(Dispatchers.IO) {
        runCatching {
            if (backdrop.setAsDefault(appContext)) {
                backdrop.download(appContext)
                backdrop.largeFileF?.takeIf { it.exists() } ?: backdrop.largeUrl
            } else {
                null
            }
        }.getOrNull()
    }

    private fun queryShowHeader(showId: Long): TvShowDetailsUiState? {
        val spec = buildShowHeaderSpec(showId)
        val cursor = runCatching {
            appContext.contentResolver.query(
                spec.buildUri(),
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull() ?: return null

        cursor.use { c ->
            if (!c.moveToFirst()) return null
            val titleCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_TITLE)
            val coverCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_COVER)
            val plotCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PLOT)
            val ratingCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_RATING)
            val contentRatingCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING)
            val studiosCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS)
            val backdropFileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
            val backdropUrlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
            val seasonCountCol = c.getColumnIndex(TvshowLoader.COLUMN_SEASON_COUNT)
            val episodeCountCol = c.getColumnIndex(TvshowLoader.COLUMN_EPISODE_COUNT)
            val watchedCountCol = c.getColumnIndex(TvshowLoader.COLUMN_EPISODE_WATCHED_COUNT)

            val title = if (titleCol >= 0) c.getString(titleCol).orEmpty() else ""
            if (title.isBlank() && (episodeCountCol < 0 || c.getInt(episodeCountCol) <= 0)) {
                return null
            }
            val coverPath = if (coverCol >= 0) c.getString(coverCol) else null
            val plot = if (plotCol >= 0) c.getString(plotCol).orEmpty() else ""
            val rating = if (ratingCol >= 0) c.getFloat(ratingCol) else 0f
            val contentRating = if (contentRatingCol >= 0) c.getString(contentRatingCol).orEmpty() else ""
            val studios = if (studiosCol >= 0) c.getString(studiosCol).orEmpty() else ""
            val backdropFile = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null
            val backdropUrl = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
            val seasonCount = if (seasonCountCol >= 0) c.getInt(seasonCountCol) else 0
            val episodeCount = if (episodeCountCol >= 0) c.getInt(episodeCountCol) else 0
            val watchedCount = if (watchedCountCol >= 0) c.getInt(watchedCountCol) else 0

            val parts = ArrayList<String>(4)
            if (seasonCount > 0) parts.add("${seasonCount}S")
            if (episodeCount > 0) parts.add("${episodeCount}E")
            if (rating > 0f) parts.add(String.format(Locale.US, "★ %.1f", rating))
            if (contentRating.isNotBlank()) parts.add(contentRating)

            val posterModel = resolveImageModel(coverPath, null)
            val backdropModel = resolveImageModel(backdropFile, backdropUrl) ?: posterModel

            return TvShowDetailsUiState(
                showId = showId,
                title = title,
                subtitle = parts.joinToString(" · "),
                plot = plot,
                studios = studios,
                seasonCount = seasonCount,
                episodeCount = episodeCount,
                watchedCount = watchedCount,
                isWatched = episodeCount > 0 && watchedCount >= episodeCount,
                posterModel = posterModel,
                backdropModel = backdropModel
            )
        }
    }

    private fun querySeasons(showId: Long): List<SeasonInfo> {
        val spec = buildSeasonsSpec(showId)
        val cursor = runCatching {
            appContext.contentResolver.query(
                spec.buildUri(),
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull() ?: return emptyList()

        val result = ArrayList<SeasonInfo>()
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList()
            val seasonCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON)
            val coverCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_COVER)
            val totalCol = c.getColumnIndex(SeasonsLoader.COLUMN_EPISODE_TOTAL_COUNT)
            val watchedCol = c.getColumnIndex(SeasonsLoader.COLUMN_EPISODE_WATCHED_COUNT)
            do {
                val seasonNumber = if (seasonCol >= 0) c.getInt(seasonCol) else continue
                val coverPath = if (coverCol >= 0) c.getString(coverCol) else null
                val total = if (totalCol >= 0) c.getInt(totalCol) else 0
                val watched = if (watchedCol >= 0) c.getInt(watchedCol) else 0
                result.add(
                    SeasonInfo(
                        seasonNumber = seasonNumber,
                        episodeCount = total,
                        watchedCount = watched,
                        posterModel = resolveImageModel(coverPath, null)
                    )
                )
            } while (c.moveToNext())
        }
        return result.sortedBy { it.seasonNumber }
    }

    private fun queryAllEpisodes(showId: Long): List<Pair<EpisodeRowItem, Video>> {
        val spec = buildEpisodesSpec(showId = showId, seasonNumber = null)
        val cursor = runCatching {
            appContext.contentResolver.query(
                spec.buildUri(),
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull() ?: return emptyList()

        val rawVideos = ArrayList<Video>()
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList()
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            do {
                val obj = runCatching { mapper.bind(c) }.getOrNull()
                if (obj is Video) {
                    rawVideos.add(obj)
                }
            } while (c.moveToNext())
        }

        val selected = VideoBadgeFormatter.selectBestCandidates(
            candidates = rawVideos,
            keySelector = { VideoBadgeFormatter.posterGroupKey(it) },
            profileSelector = { VideoBadgeFormatter.profileOf(it) }
        )

        return selected.map { candidate ->
            val video = candidate.payload
            val seasonNum = if (video is Episode) video.seasonNumber else 0
            val epNum = if (video is Episode) video.episodeNumber else 0
            val code = String.format(Locale.US, "S%02dE%02d", seasonNum, epNum)
            val title = if (video is Episode) {
                video.episodeName?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
            } else {
                video.name.orEmpty()
            }
            val durationMs = video.durationMs
            val resumeMs = video.resumeMs
            val progress = if (durationMs > 0 && resumeMs > 0 && resumeMs != PlayerActivity.LAST_POSITION_END) {
                (resumeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val durationLabel = if (durationMs > 0) VideoDetailsRepository.formatDuration(durationMs) else ""
            val isWatched = video.isWatched || resumeMs == PlayerActivity.LAST_POSITION_END

            val pictureUri = (video as? Episode)?.pictureUri
            val previewModel = resolveUriModel(pictureUri) ?: resolveUriModel(video.posterUri)

            EpisodeRowItem(
                videoId = video.id,
                seasonNumber = seasonNum,
                episodeNumber = epNum,
                codeLabel = code,
                title = title,
                plot = video.descriptionBody.orEmpty(),
                durationLabel = durationLabel,
                posterModel = previewModel,
                progressFraction = progress,
                isWatched = isWatched,
                resolutionBadge = candidate.profile.resolutionBadge,
                technicalBadges = candidate.profile.toTechnicalBadges(candidate.versionCount)
            ) to video
        }
    }

    private fun queryRawEpisodeVideos(showId: Long, seasonNumber: Int?): List<Video> {
        val spec = buildEpisodesSpec(showId = showId, seasonNumber = seasonNumber)
        val cursor = runCatching {
            appContext.contentResolver.query(
                spec.buildUri(),
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull() ?: return emptyList()

        val result = ArrayList<Video>()
        cursor.use { c ->
            if (!c.moveToFirst()) return emptyList()
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            do {
                val obj = runCatching { mapper.bind(c) }.getOrNull()
                if (obj is Video) result.add(obj)
            } while (c.moveToNext())
        }
        return result
    }

    private fun buildShowWebLinks(tags: ShowTags): List<WebLinkItem> {
        val links = ArrayList<WebLinkItem>(2)
        if (tags.onlineId > 0L) {
            val language = Scraper.getLanguage(appContext)
            val url = String.format(
                Locale.ROOT,
                appContext.getString(R.string.tmdb_tvshow_title_url),
                tags.onlineId.toString(),
                language
            )
            links.add(WebLinkItem(label = "TMDb", url = url))
        }
        val imdbId = tags.imdbId
        if (!imdbId.isNullOrBlank()) {
            links.add(WebLinkItem(label = "IMDb", url = appContext.getString(R.string.imdb_title_url) + imdbId))
        }
        return links
    }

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
        internal fun <T> pickResumeEpisode(
            episodes: List<Pair<EpisodeRowItem, T>>
        ): Pair<EpisodeRowItem, T>? {
            if (episodes.isEmpty()) return null
            // Prefer in-progress episode, else first unwatched episode, else first episode
            return episodes.firstOrNull { it.first.progressFraction > 0f && !it.first.isWatched }
                ?: episodes.firstOrNull { !it.first.isWatched }
                ?: episodes.first()
        }

        internal fun buildShowHeaderSpec(showId: Long): VideoQuerySpec {
            val projection = arrayOf(
                VideoStore.MediaColumns.DATA,
                "${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID} AS ${BaseColumns._ID}",
                VideoStore.Video.VideoColumns.SCRAPER_TITLE,
                VideoStore.Video.VideoColumns.SCRAPER_S_COVER,
                VideoStore.Video.VideoColumns.SCRAPER_S_PLOT,
                VideoStore.Video.VideoColumns.SCRAPER_S_RATING,
                VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING,
                VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS,
                VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE,
                VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL,
                "COUNT(DISTINCT ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON}) AS ${TvshowLoader.COLUMN_SEASON_COUNT}",
                "COUNT(DISTINCT ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} || ',' || ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE}) AS ${TvshowLoader.COLUMN_EPISODE_COUNT}",
                "COUNT(CASE ${VideoStore.Video.VideoColumns.BOOKMARK} WHEN ${PlayerActivity.LAST_POSITION_END} THEN 1 ELSE NULL END) AS ${TvshowLoader.COLUMN_EPISODE_WATCHED_COUNT}"
            )
            val selection = "${LoaderUtils.HIDE_USER_HIDDEN_FILTER} AND ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}=?"
            return VideoQuerySpec(
                projection = projection,
                selection = selection,
                selectionArgs = arrayOf(showId.toString()),
                sortOrder = null
            )
        }

        internal fun buildSeasonsSpec(showId: Long): VideoQuerySpec {
            val projection = arrayOf(
                VideoStore.MediaColumns.DATA,
                VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID,
                "${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} AS ${BaseColumns._ID}",
                VideoStore.Video.VideoColumns.SCRAPER_COVER,
                VideoStore.Video.VideoColumns.SCRAPER_E_SEASON,
                "COUNT(DISTINCT ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE}) AS ${SeasonsLoader.COLUMN_EPISODE_TOTAL_COUNT}",
                "COUNT(CASE ${VideoStore.Video.VideoColumns.BOOKMARK} WHEN ${PlayerActivity.LAST_POSITION_END} THEN 1 ELSE NULL END) AS ${SeasonsLoader.COLUMN_EPISODE_WATCHED_COUNT}"
            )
            val selection = "${LoaderUtils.HIDE_USER_HIDDEN_FILTER} AND ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}=?"
            return VideoQuerySpec(
                projection = projection,
                selection = selection,
                selectionArgs = arrayOf(showId.toString()),
                sortOrder = "${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} ASC",
                groupBy = VideoStore.Video.VideoColumns.SCRAPER_E_SEASON
            )
        }

        internal fun buildEpisodesSpec(showId: Long, seasonNumber: Int?): VideoQuerySpec {
            val selection = if (seasonNumber != null) {
                "${LoaderUtils.HIDE_USER_HIDDEN_FILTER} AND ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}=? AND ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON}=?"
            } else {
                "${LoaderUtils.HIDE_USER_HIDDEN_FILTER} AND ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID}=?"
            }
            val args = if (seasonNumber != null) {
                arrayOf(showId.toString(), seasonNumber.toString())
            } else {
                arrayOf(showId.toString())
            }
            val sortOrder = "${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON} ASC, ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE} ASC"
            return VideoQuerySpec(
                projection = VideoQuerySpec.BADGE_PROJECTION,
                selection = selection,
                selectionArgs = args,
                sortOrder = sortOrder
            )
        }
    }
}
