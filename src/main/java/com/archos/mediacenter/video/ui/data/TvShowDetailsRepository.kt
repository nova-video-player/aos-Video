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
import android.provider.MediaStore
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.VideoLoader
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

        val cursor = queryEpisodesCursor(showId = showId, seasonNumber = null)
            ?: return@withContext TvShowBaseResult(
                uiState = TvShowDetailsUiState(isLoading = false, isMissing = true, showId = showId),
                episodesBySeason = emptyMap(),
                resumeVideo = null
            )

        var title = ""
        var coverPath: String? = null
        var plot = ""
        var rating = 0f
        var contentRating = ""
        var studios = ""
        var backdropFile: String? = null
        var backdropUrl: String? = null
        val seasonCoverByNumber = HashMap<Int, String>()
        val rawVideos = ArrayList<Video>()

        cursor.use { c ->
            if (!c.moveToFirst()) {
                return@withContext TvShowBaseResult(
                    uiState = TvShowDetailsUiState(isLoading = false, isMissing = true, showId = showId),
                    episodesBySeason = emptyMap(),
                    resumeVideo = null
                )
            }
            val titleCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_TITLE)
            val coverCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_COVER)
            val plotCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PLOT)
            val ratingCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_RATING)
            val contentRatingCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING)
            val studiosCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS)
            val backdropFileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
            val backdropUrlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
            val seasonCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON)
            val seasonCoverCol = c.getColumnIndex(VideoLoader.COLUMN_COVER_PATH)

            title = if (titleCol >= 0) c.getString(titleCol).orEmpty() else ""
            coverPath = if (coverCol >= 0) c.getString(coverCol) else null
            plot = if (plotCol >= 0) c.getString(plotCol).orEmpty() else ""
            rating = if (ratingCol >= 0) c.getFloat(ratingCol) else 0f
            contentRating = if (contentRatingCol >= 0) c.getString(contentRatingCol).orEmpty() else ""
            studios = if (studiosCol >= 0) c.getString(studiosCol).orEmpty() else ""
            backdropFile = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null
            backdropUrl = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null

            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            do {
                if (seasonCol >= 0 && seasonCoverCol >= 0) {
                    val sNum = c.getInt(seasonCol)
                    if (!seasonCoverByNumber.containsKey(sNum)) {
                        val sCover = c.getString(seasonCoverCol)
                        if (!sCover.isNullOrBlank()) {
                            seasonCoverByNumber[sNum] = sCover
                        }
                    }
                }
                val obj = runCatching { mapper.bind(c) }.getOrNull()
                if (obj is Video) {
                    rawVideos.add(obj)
                }
            } while (c.moveToNext())
        }

        if (title.isBlank() && rawVideos.isEmpty()) {
            return@withContext TvShowBaseResult(
                uiState = TvShowDetailsUiState(isLoading = false, isMissing = true, showId = showId),
                episodesBySeason = emptyMap(),
                resumeVideo = null
            )
        }

        val allEpisodesWithVideos = mapEpisodes(rawVideos)
        val episodesBySeason = LinkedHashMap<Int, List<EpisodeRowItem>>()
        allEpisodesWithVideos.groupBy { it.first.seasonNumber }.forEach { (season, list) ->
            episodesBySeason[season] = list.map { it.first }
        }

        val seasons = episodesBySeason.entries
            .sortedBy { it.key }
            .map { (seasonNumber, episodes) ->
                SeasonInfo(
                    seasonNumber = seasonNumber,
                    episodeCount = episodes.size,
                    watchedCount = episodes.count { it.isWatched },
                    posterModel = resolveImageModel(seasonCoverByNumber[seasonNumber], null)
                )
            }

        val seasonCount = seasons.size
        val episodeCount = allEpisodesWithVideos.size
        val watchedCount = allEpisodesWithVideos.count { it.first.isWatched }

        val parts = ArrayList<String>(4)
        if (seasonCount > 0) parts.add("${seasonCount}S")
        if (episodeCount > 0) parts.add("${episodeCount}E")
        if (rating > 0f) parts.add(String.format(Locale.US, "★ %.1f", rating))
        if (contentRating.isNotBlank()) parts.add(contentRating)

        val posterModel = resolveImageModel(coverPath, null)
        val backdropModel = resolveImageModel(backdropFile, backdropUrl) ?: posterModel

        val resumePair = pickResumeEpisode(allEpisodesWithVideos)
        val chosenSeason = preferredSeasonNumber?.takeIf { s -> seasons.any { it.seasonNumber == s } }
            ?: resumePair?.first?.seasonNumber?.takeIf { s -> seasons.any { it.seasonNumber == s } }
            ?: seasons.firstOrNull()?.seasonNumber

        val seasonEpisodes = chosenSeason?.let { episodesBySeason[it] }.orEmpty()

        TvShowBaseResult(
            uiState = TvShowDetailsUiState(
                isLoading = false,
                isMissing = false,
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
                backdropModel = backdropModel,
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

    private fun mapEpisodes(rawVideos: List<Video>): List<Pair<EpisodeRowItem, Video>> {
        // The query is scoped to one show. Different scraper IDs for copies of the same
        // season/episode must not split the count, even if a different file wins on quality.
        fun episodeKey(video: Video): String = if (video is Episode) {
            "${video.seasonNumber},${video.episodeNumber}"
        } else {
            "file_${video.id}"
        }
        val completed = rawVideos.asSequence().filter { it.isWatched || it.resumeMs == PlayerActivity.LAST_POSITION_END }.mapTo(HashSet(), ::episodeKey)
        val selected = VideoBadgeFormatter.selectBestCandidates(
            candidates = rawVideos,
            keySelector = ::episodeKey,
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
            val isWatched = episodeKey(video) in completed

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
                progressFraction = if (isWatched) 0f else progress,
                isWatched = isWatched,
                resolutionBadge = candidate.profile.resolutionBadge,
                technicalBadges = candidate.profile.toTechnicalBadges(candidate.versionCount)
            ) to video
        }
    }

    private fun queryEpisodesCursor(showId: Long, seasonNumber: Int?): android.database.Cursor? {
        val rawSql = buildEpisodesRawSql(seasonNumber != null)
        val rawArgs = if (seasonNumber != null) {
            arrayOf(showId.toString(), seasonNumber.toString())
        } else {
            arrayOf(showId.toString())
        }
        val rawCursor = runCatching {
            appContext.contentResolver.query(
                VideoStore.RAW_QUERY,
                null,
                rawSql,
                rawArgs,
                null
            )
        }.getOrNull()
        if (rawCursor != null) return rawCursor

        val spec = buildEpisodesSpec(showId = showId, seasonNumber = seasonNumber)
        return runCatching {
            appContext.contentResolver.query(
                spec.buildUri(),
                spec.projection,
                spec.selection,
                spec.selectionArgs,
                spec.sortOrder
            )
        }.getOrNull()
    }

    private fun queryRawEpisodeVideos(showId: Long, seasonNumber: Int?): List<Video> {
        val cursor = queryEpisodesCursor(showId = showId, seasonNumber = seasonNumber)
            ?: return emptyList()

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
        internal val SHOW_EPISODES_PROJECTION: Array<String> = VideoLoader.concatTwoStringArrays(
            VideoQuerySpec.BADGE_PROJECTION,
            arrayOf(
                VideoStore.Video.VideoColumns.SCRAPER_S_COVER,
                VideoStore.Video.VideoColumns.SCRAPER_S_PLOT,
                VideoStore.Video.VideoColumns.SCRAPER_S_RATING,
                VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING,
                VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS
            )
        )

        internal fun <T> pickResumeEpisode(
            episodes: List<Pair<EpisodeRowItem, T>>
        ): Pair<EpisodeRowItem, T>? {
            if (episodes.isEmpty()) return null
            // Prefer in-progress episode, else first unwatched episode, else first episode
            return episodes.firstOrNull { it.first.progressFraction > 0f && !it.first.isWatched }
                ?: episodes.firstOrNull { !it.first.isWatched }
                ?: episodes.first()
        }

        /**
         * Indexed raw query starting from `episode` (`EPISODE_show_idx` /
         * `(show_episode, season_episode, number_episode)`) instead of scanning the
         * full 9-way LEFT JOIN `video` view from `files`.
         */
        internal fun buildEpisodesRawSql(filterBySeason: Boolean): String {
            val seasonClause = if (filterBySeason) " AND e.season_episode = ?" else ""
            return """
                SELECT
                    f.${BaseColumns._ID} AS ${BaseColumns._ID},
                    f.${VideoStore.MediaColumns.DATA} AS ${VideoStore.MediaColumns.DATA},
                    COALESCE(s.name_show, f.${VideoStore.MediaColumns.TITLE}) AS ${VideoLoader.COLUMN_NAME},
                    f.${VideoStore.Video.VideoColumns.BOOKMARK} AS ${VideoStore.Video.VideoColumns.BOOKMARK},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK} AS ${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} AS ${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED},
                    COALESCE(ep.s_po_large_file, e.cover_episode, sp.s_po_large_file, s.cover_show, '') AS ${VideoLoader.COLUMN_COVER_PATH},
                    f.${VideoStore.Video.VideoColumns.DURATION} AS ${VideoStore.Video.VideoColumns.DURATION},
                    f.${VideoStore.Video.VideoColumns.SIZE} AS ${VideoStore.Video.VideoColumns.SIZE},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN},
                    f.${VideoStore.Video.VideoColumns.CREDITS_START_MS} AS ${VideoStore.Video.VideoColumns.CREDITS_START_MS},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} AS ${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER},
                    f.${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL} AS ${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL},
                    s.s_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE} AS ${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE},
                    s.s_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_S_ONLINE_ID},
                    s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                    sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                    sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                    COALESCE(e.aired_episode, '') AS ${VideoLoader.COLUMN_DATE},
                    COALESCE(e.rating_episode, '-1') AS ${VideoLoader.COLUMN_RATING},
                    COALESCE(s.s_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
                    COALESCE(e.plot_episode, '') AS ${VideoLoader.COLUMN_PLOT},
                    s._id AS ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID},
                    e._id AS ${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID},
                    e.name_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_NAME},
                    e.season_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON},
                    e.number_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE},
                    e.picture_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE},
                    s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
                    f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
                    f.${MediaStore.Video.VideoColumns.HEIGHT} AS ${MediaStore.Video.VideoColumns.HEIGHT},
                    f.${MediaStore.Video.VideoColumns.WIDTH} AS ${MediaStore.Video.VideoColumns.WIDTH},
                    COALESCE(sp.s_po_large_file, s.cover_show) AS ${VideoStore.Video.VideoColumns.SCRAPER_S_COVER},
                    s.plot_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_PLOT},
                    s.rating_show AS ${VideoStore.Video.VideoColumns.SCRAPER_S_RATING},
                    s.s_content_rating AS ${VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING},
                    s.s_studios AS ${VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS}
                FROM episode AS e
                CROSS JOIN files AS f ON (f._id = e.video_id)
                INNER JOIN show AS s ON (s._id = e.show_episode)
                LEFT JOIN show_posters AS ep ON (e.e_poster_id = ep._id)
                LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
                LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
                WHERE e.show_episode = ?$seasonClause
                  AND f.volume_hidden = 0
                  AND f.media_type = 3
                  AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
                  AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))
                ORDER BY e.season_episode ASC, e.number_episode ASC
            """.trimIndent()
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
                projection = SHOW_EPISODES_PROJECTION,
                selection = selection,
                selectionArgs = args,
                sortOrder = sortOrder
            )
        }
    }
}
