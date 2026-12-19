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
import android.text.format.Formatter
import android.util.LruCache
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.FileUtils
import com.archos.filecorelibrary.NetworkInitialization
import com.archos.mediacenter.utils.videodb.XmlDb
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.subtitlesmanager.ISO639codes
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager
import com.archos.mediacenter.video.info.VideoInfoCommonClass
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.model.AudioTrackSpec
import com.archos.mediacenter.video.ui.model.NextEpisodeInfo
import com.archos.mediacenter.video.ui.model.SubtitleTrackSpec
import com.archos.mediacenter.video.ui.model.TrailerItem
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.model.VideoKind
import com.archos.mediacenter.video.ui.model.VideoSubtitlesState
import com.archos.mediacenter.video.ui.model.VideoTechnicalSpecsState
import com.archos.mediacenter.video.ui.model.VideoVersionItem
import com.archos.mediacenter.video.ui.model.WebLinkItem
import com.archos.mediacenter.video.utils.DbUtils
import com.archos.mediacenter.video.utils.VideoMetadata
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediacenter.video.utils.VideoUtils
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.BaseTags
import com.archos.mediascraper.EpisodeTags
import com.archos.mediascraper.MovieTags
import com.archos.mediascraper.Scraper
import com.archos.mediascraper.ScraperImage
import com.archos.mediascraper.ShowTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

internal data class ResumeState(
    val canResumeLocal: Boolean,
    val canResumeRemote: Boolean,
    val localResumeLabel: String?,
    val remoteResumeLabel: String?,
    val hasDistinctResumePositions: Boolean,
    val progressFraction: Float
)

data class VideoDetailsBaseResult(
    val uiState: VideoDetailsUiState,
    val playbackVideo: Video?,
    val versionOrderIds: List<Long>,
    val hasCachedMetadata: Boolean,
    val isTorrent: Boolean
)

data class VideoDetailsTagsResult(
    val plot: String,
    val director: String,
    val actors: String,
    val genres: String,
    val backdropModel: Any?,
    val showId: Long,
    val nextEpisode: NextEpisodeInfo?,
    val trailers: List<TrailerItem> = emptyList(),
    val posters: List<ArtworkOption> = emptyList(),
    val backdrops: List<ArtworkOption> = emptyList(),
    val webLinks: List<WebLinkItem> = emptyList(),
    val rawPosters: List<ScraperImage> = emptyList(),
    val rawBackdrops: List<ScraperImage> = emptyList()
)

data class VideoDetailsProbeResult(
    val technicalSpecs: VideoTechnicalSpecsState,
    val subtitles: VideoSubtitlesState,
    val updatedBadges: List<String>?,
    val remoteResumeMs: Int,
    val savedToDb: Boolean
)

class VideoDetailsRepository(context: Context) {

    private val appContext = context.applicationContext

    suspend fun loadBaseDetails(
        videoId: Long,
        frozenVersionOrderIds: List<Long> = emptyList()
    ): VideoDetailsBaseResult = withContext(Dispatchers.IO) {
        val loaded = reloadVideoById(videoId)
            ?: return@withContext VideoDetailsBaseResult(
                uiState = VideoDetailsUiState(isLoading = false, isMissing = true, videoId = videoId),
                playbackVideo = null,
                versionOrderIds = emptyList(),
                hasCachedMetadata = false,
                isTorrent = false
            )

        val (video, cursorBackdrop, showId) = loaded
        val siblings = querySiblingVersions(videoId, video)
        val orderedSiblings = orderSiblingVersions(siblings, frozenVersionOrderIds)
        val orderIds = orderedSiblings.map { it.id }

        val versionItems = orderedSiblings.map { candidate ->
            val profile = VideoBadgeFormatter.profileOf(candidate)
            VideoVersionItem(
                videoId = candidate.id,
                sourceLabel = formatSourceLabel(candidate.fileUri),
                badges = profile.toTechnicalBadges(),
                fileSizeLabel = formatSize(candidate.size),
                isSelected = candidate.id == video.id
            )
        }

        val nextEpisode = if (video is Episode && showId > 0L) {
            queryNextEpisode(showId, video.seasonNumber, video.episodeNumber)
        } else {
            null
        }

        val cachedMetadata = metadataCache.get(cacheKeyFor(video))
        if (cachedMetadata != null) {
            video.metadata = cachedMetadata
        }
        val torrent = isTorrentFile(video.fileUri)

        val uiState = buildBaseUiState(
            video = video,
            cursorBackdrop = cursorBackdrop,
            showId = showId,
            nextEpisode = nextEpisode,
            versions = versionItems,
            cachedMetadata = cachedMetadata,
            isTorrent = torrent
        )

        VideoDetailsBaseResult(
            uiState = uiState,
            playbackVideo = video,
            versionOrderIds = orderIds,
            hasCachedMetadata = cachedMetadata != null,
            isTorrent = torrent
        )
    }

    suspend fun loadScraperTags(video: Video, currentShowId: Long): VideoDetailsTagsResult? =
        withContext(Dispatchers.IO) {
            val tags: BaseTags = runCatching {
                if (video.hasScraperData()) video.getFullScraperTags(appContext) else null
            }.getOrNull() ?: return@withContext null

            val director = tags.directorsFormatted.orEmpty()
            var actors = tags.actorsFormatted.orEmpty()
            var genres = ""
            var resolvedShowId = currentShowId

            when (tags) {
                is MovieTags -> {
                    genres = tags.genresFormatted.orEmpty()
                }
                is EpisodeTags -> {
                    resolvedShowId = if (tags.showId > 0L) tags.showId else currentShowId
                    val showTags = tags.showTags
                    if (showTags != null) {
                        if (actors.isBlank()) actors = showTags.actorsFormatted.orEmpty()
                        genres = showTags.genresFormatted.orEmpty()
                    }
                }
                is ShowTags -> {
                    genres = tags.genresFormatted.orEmpty()
                }
            }

            val tagBackdrop = tags.backdrop?.takeIf { it.exists() }
                ?: tags.defaultBackdrop?.largeUrl?.takeIf { it.isNotBlank() }

            val nextEpisode = if (video is Episode && resolvedShowId > 0L) {
                queryNextEpisode(resolvedShowId, video.seasonNumber, video.episodeNumber)
            } else {
                null
            }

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
                            key = "tr_${idx}_${trailer.mVideoKey.orEmpty()}",
                            name = name,
                            site = trailer.mSite.orEmpty(),
                            url = url
                        )
                    }
            } else {
                emptyList()
            }

            val currentPosterPath = video.posterUri?.path
            val rawPosters = runCatching { tags.getAllPostersInDb(appContext) }.getOrNull().orEmpty()
            val posters = rawPosters.mapNotNull { img ->
                val preview: Any = img.thumbUrl?.takeIf { it.isNotBlank() }
                    ?: img.largeUrl?.takeIf { it.isNotBlank() }
                    ?: img.largeFileF?.takeIf { it.exists() }
                    ?: return@mapNotNull null
                val full: Any = img.largeFileF?.takeIf { it.exists() }
                    ?: img.largeUrl?.takeIf { it.isNotBlank() }
                    ?: preview
                val selected = !currentPosterPath.isNullOrBlank() &&
                    img.largeFile == currentPosterPath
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
                val selected = !currentBackdropPath.isNullOrBlank() &&
                    img.largeFile == currentBackdropPath
                ArtworkOption(id = img.id, previewModel = preview, fullModel = full, isSelected = selected)
            }

            val webLinks = buildWebLinks(tags)

            VideoDetailsTagsResult(
                plot = tags.plot.orEmpty(),
                director = director,
                actors = actors,
                genres = genres,
                backdropModel = tagBackdrop,
                showId = resolvedShowId,
                nextEpisode = nextEpisode,
                trailers = trailers,
                posters = posters,
                backdrops = backdrops,
                webLinks = webLinks,
                rawPosters = rawPosters,
                rawBackdrops = rawBackdrops
            )
        }

    suspend fun applyPoster(video: Video, poster: ScraperImage): Any? = withContext(Dispatchers.IO) {
        runCatching {
            val season = when (video) {
                is Movie -> {
                    poster.setOnlineId(video.onlineId)
                    -1
                }
                is Episode -> {
                    poster.setOnlineId(video.onlineId)
                    video.seasonNumber
                }
                else -> -1
            }
            if (poster.download(appContext)) {
                poster.setAsDefault(appContext, season)
                poster.largeFileF?.takeIf { it.exists() } ?: poster.largeUrl
            } else {
                null
            }
        }.getOrNull()
    }

    suspend fun applyBackdrop(backdrop: ScraperImage): Any? = withContext(Dispatchers.IO) {
        runCatching {
            if (backdrop.setAsDefault(appContext)) {
                backdrop.download(appContext)
                backdrop.largeFileF?.takeIf { it.exists() } ?: backdrop.largeUrl
            } else {
                null
            }
        }.getOrNull()
    }

    private fun buildWebLinks(tags: BaseTags): List<WebLinkItem> {
        val links = ArrayList<WebLinkItem>(2)
        val language = Scraper.getLanguage(appContext)
        when (tags) {
            is MovieTags -> {
                if (tags.onlineId > 0L) {
                    val url = String.format(
                        Locale.ROOT,
                        appContext.getString(R.string.tmdb_movie_title_url),
                        tags.onlineId.toString(),
                        language
                    )
                    links.add(WebLinkItem(label = "TMDb", url = url))
                }
            }
            is EpisodeTags -> {
                val showOnlineId = tags.showTags?.onlineId ?: -1L
                if (showOnlineId > 0L) {
                    val url = String.format(
                        Locale.ROOT,
                        appContext.getString(R.string.tmdb_tvshow_title_url),
                        showOnlineId.toString(),
                        language
                    )
                    links.add(WebLinkItem(label = "TMDb", url = url))
                }
            }
        }
        val imdbId = tags.imdbId
        if (!imdbId.isNullOrBlank()) {
            links.add(WebLinkItem(label = "IMDb", url = appContext.getString(R.string.imdb_title_url) + imdbId))
        }
        return links
    }

    suspend fun probeMetadataAndSubtitles(
        video: Video,
        forceReprobe: Boolean = false
    ): VideoDetailsProbeResult = withContext(Dispatchers.IO) {
        val torrent = isTorrentFile(video.fileUri)
        val key = cacheKeyFor(video)

        var metadata: VideoMetadata? = if (!forceReprobe) metadataCache.get(key) else null
        var savedToDb = false
        var isUnreachable = false

        if (metadata == null && !torrent) {
            runCatching {
                video.fileUri?.let { NetworkInitialization.awaitReadyForSmb(it, appContext) }
            }
            val probed = runCatching {
                VideoInfoCommonClass.retrieveMetadata(video, appContext)
            }.getOrNull()

            if (probed == null || isEmptyMetadata(probed)) {
                isUnreachable = true
            } else {
                metadata = probed
                metadataCache.put(key, probed)
                video.metadata = probed
                // Persist measured summary to media.db for indexed videos only; never overwrite with empty data.
                if (video.id >= 0L && !video.filePath.isNullOrBlank()) {
                    runCatching { probed.save(appContext, video.filePath) }
                    savedToDb = true
                }
            }
        }

        val externalSubs = runCatching {
            val uri = video.fileUri ?: return@runCatching emptyList<SubtitleManager.SubtitleFile>()
            NetworkInitialization.awaitReadyForSmb(uri, appContext)
            SubtitleManager(appContext, null).listLocalAndRemotesSubtitles(uri, true)
                ?: emptyList()
        }.getOrDefault(emptyList())

        val remoteResumeMs = runCatching {
            val uri = video.fileUri ?: return@runCatching -1
            val entry = XmlDb.getEntry(uri)
            entry?.resume ?: -1
        }.getOrDefault(-1)

        if (remoteResumeMs > 0) {
            video.remoteResumeMs = remoteResumeMs
        }

        val specs = buildTechnicalSpecs(
            video = video,
            metadata = metadata,
            isLoading = false,
            isUnreachable = isUnreachable
        )
        val subtitles = buildSubtitlesState(
            video = video,
            metadata = metadata,
            externalSubs = externalSubs,
            isLoading = false
        )

        val updatedBadges = if (metadata != null) {
            buildBadgesFromMetadata(video, metadata, specs.hdrBadge)
        } else {
            null
        }

        VideoDetailsProbeResult(
            technicalSpecs = specs,
            subtitles = subtitles,
            updatedBadges = updatedBadges,
            remoteResumeMs = remoteResumeMs,
            savedToDb = savedToDb
        )
    }

    suspend fun refreshSubtitlesOnly(video: Video): VideoSubtitlesState = withContext(Dispatchers.IO) {
        val metadata = video.metadata ?: metadataCache.get(cacheKeyFor(video))
        val externalSubs = runCatching {
            val uri = video.fileUri ?: return@runCatching emptyList<SubtitleManager.SubtitleFile>()
            NetworkInitialization.awaitReadyForSmb(uri, appContext)
            SubtitleManager(appContext, null).listLocalAndRemotesSubtitles(uri, true)
                ?: emptyList()
        }.getOrDefault(emptyList())

        buildSubtitlesState(
            video = video,
            metadata = metadata,
            externalSubs = externalSubs,
            isLoading = false
        )
    }

    suspend fun toggleWatched(video: Video) {
        withContext(Dispatchers.IO) {
            if (video.isWatched || video.resumeMs == PlayerActivity.LAST_POSITION_END) {
                DbUtils.markAsNotRead(appContext, video)
            } else {
                DbUtils.markAsRead(appContext, video)
            }
        }
    }

    suspend fun unscrap(video: Video) = withContext(Dispatchers.IO) {
        DbUtils.deleteScraperInfo(appContext, video)
    }

    suspend fun indexVideo(video: Video) = withContext(Dispatchers.IO) {
        video.fileUri?.let { uri ->
            VideoStore.requestIndexing(uri, appContext)
        }
    }

    suspend fun unindexVideo(video: Video) = withContext(Dispatchers.IO) {
        DbUtils.markAsHiddenByUser(appContext, video)
    }

    suspend fun findVideoIdByUri(uri: Uri): Long? = withContext(Dispatchers.IO) {
        val path = FileUtils.getMediaDbPath(uri) ?: uri.toString()
        val cursor = appContext.contentResolver.query(
            VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(VideoStore.MediaColumns._ID),
            "${VideoStore.MediaColumns.DATA}=?",
            arrayOf(path),
            null
        ) ?: return@withContext null
        cursor.use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }
    }

    private fun reloadVideoById(videoId: Long): Triple<Video, Any?, Long>? {
        if (videoId < 0L) return null
        val spec = VideoQuerySpec.videoById(videoId)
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
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            val bound = runCatching { mapper.bind(c) }.getOrNull()
            if (bound is Video) {
                val fileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
                val urlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
                val showIdCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID)
                val backdrop = resolveImageModel(
                    filePath = if (fileCol >= 0) c.getString(fileCol) else null,
                    urlOrUri = if (urlCol >= 0) c.getString(urlCol) else null
                )
                val showId = if (showIdCol >= 0 && !c.isNull(showIdCol)) c.getLong(showIdCol) else -1L
                return Triple(bound, backdrop, showId)
            }
        }
        return null
    }

    private fun querySiblingVersions(videoId: Long, activeVideo: Video): List<Video> {
        // Unscraped videos have no scraped sibling versions.
        if (activeVideo !is Movie && activeVideo !is Episode) {
            return listOf(activeVideo)
        }
        val rows = ArrayList<Video>()
        val rawCursor = when (activeVideo) {
            is Movie -> {
                val onlineId = activeVideo.onlineId
                if (onlineId <= 0L) return listOf(activeVideo)
                runCatching {
                    appContext.contentResolver.query(
                        VideoStore.RAW_QUERY,
                        null,
                        buildMovieSiblingsRawSql(),
                        arrayOf(onlineId.toString()),
                        null
                    )
                }.getOrNull()
            }
            is Episode -> {
                val onlineId = activeVideo.onlineId
                if (onlineId <= 0L) return listOf(activeVideo)
                runCatching {
                    appContext.contentResolver.query(
                        VideoStore.RAW_QUERY,
                        null,
                        buildEpisodeSiblingsRawSql(),
                        arrayOf(activeVideo.seasonNumber.toString(), activeVideo.episodeNumber.toString(), onlineId.toString()),
                        null
                    )
                }.getOrNull()
            }
            else -> null
        }

        val cursor = rawCursor ?: run {
            val spec = buildSiblingVersionsSpec(videoId)
            runCatching {
                appContext.contentResolver.query(
                    spec.buildUri(),
                    spec.projection,
                    spec.selection,
                    spec.selectionArgs,
                    spec.sortOrder
                )
            }.getOrNull()
        }

        cursor?.use { c ->
            if (c.moveToFirst()) {
                val mapper = VideoCursorMapper()
                mapper.bindColumns(c)
                do {
                    val bound = runCatching { mapper.bind(c) }.getOrNull()
                    if (bound is Video) {
                        rows.add(bound)
                    }
                } while (c.moveToNext())
            }
        }

        if (rows.none { it.id == activeVideo.id }) {
            rows.add(0, activeVideo)
        }
        return rows
    }

    private fun queryNextEpisode(showId: Long, season: Int, episode: Int): NextEpisodeInfo? {
        if (showId <= 0L) return null
        val rawCursor = runCatching {
            appContext.contentResolver.query(
                VideoStore.RAW_QUERY,
                null,
                buildNextEpisodeRawSql(),
                arrayOf(
                    showId.toString(),
                    season.toString(),
                    (episode + 1).toString(),
                    (season + 1).toString()
                ),
                null
            )
        }.getOrNull()

        if (rawCursor != null) {
            rawCursor.use { c ->
                if (!c.moveToFirst()) return null
                val id = c.getLong(0)
                val nextSeason = c.getInt(1)
                val nextEp = c.getInt(2)
                val epName = c.getString(3).orEmpty()
                val code = String.format(Locale.US, "S%02dE%02d", nextSeason, nextEp)
                return NextEpisodeInfo(videoId = id, codeLabel = code, title = epName)
            }
        }

        val spec = buildNextEpisodeSpec(showId = showId, season = season, episode = episode)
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
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            val bound = runCatching { mapper.bind(c) }.getOrNull() as? Episode ?: return null
            val code = String.format(Locale.US, "S%02dE%02d", bound.seasonNumber, bound.episodeNumber)
            return NextEpisodeInfo(
                videoId = bound.id,
                codeLabel = code,
                title = bound.episodeName.orEmpty()
            )
        }
    }

    private fun buildBaseUiState(
        video: Video,
        cursorBackdrop: Any?,
        showId: Long,
        nextEpisode: NextEpisodeInfo?,
        versions: List<VideoVersionItem>,
        cachedMetadata: VideoMetadata?,
        isTorrent: Boolean
    ): VideoDetailsUiState {
        val kind: VideoKind
        val title: String
        var episodeCode: String? = null
        var episodeTitle: String? = null
        val subtitleParts = ArrayList<String>()
        val plot = video.descriptionBody.orEmpty()

        when (video) {
            is Episode -> {
                kind = VideoKind.EPISODE
                title = video.showName?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
                episodeCode = String.format(Locale.US, "S%02dE%02d", video.seasonNumber, video.episodeNumber)
                episodeTitle = video.episodeName?.takeIf { it.isNotBlank() }
                video.episodeDateFormatted?.takeIf { it.isNotBlank() }?.let { subtitleParts.add(it) }
                if (video.episodeRating > 0f) {
                    subtitleParts.add(String.format(Locale.US, "★ %.1f", video.episodeRating))
                }
                video.contentRating?.takeIf { it.isNotBlank() }?.let { subtitleParts.add(it) }
            }
            is Movie -> {
                kind = VideoKind.MOVIE
                title = video.name.orEmpty()
                if (video.year > 0) subtitleParts.add(video.year.toString())
                if (video.rating > 0f) {
                    subtitleParts.add(String.format(Locale.US, "★ %.1f", video.rating))
                }
                video.contentRating?.takeIf { it.isNotBlank() }?.let { subtitleParts.add(it) }
            }
            else -> {
                kind = VideoKind.UNSCRAPED
                title = video.filenameNonCryptic?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
            }
        }

        val durationMs = video.durationMs
        val durationLabel = if (durationMs > 0) formatDuration(durationMs) else ""
        if (durationLabel.isNotBlank()) subtitleParts.add(durationLabel)

        val resume = resolveResumeState(
            localResumeMs = video.resumeMs,
            remoteResumeMs = video.remoteResumeMs,
            durationMs = durationMs
        )

        val specs = buildTechnicalSpecs(
            video = video,
            metadata = cachedMetadata,
            isLoading = cachedMetadata == null && !isTorrent,
            isUnreachable = false
        )
        val subtitles = buildSubtitlesState(
            video = video,
            metadata = cachedMetadata,
            externalSubs = emptyList(),
            isLoading = !isTorrent
        )

        val badges = if (cachedMetadata != null) {
            buildBadgesFromMetadata(video, cachedMetadata, specs.hdrBadge)
        } else {
            VideoBadgeFormatter.profileOf(video).toTechnicalBadges(versions.size)
        }

        val posterModel = resolveUriModel(video.posterUri)
        val backdropModel = cursorBackdrop ?: posterModel

        return VideoDetailsUiState(
            isLoading = false,
            isMissing = false,
            videoId = video.id,
            kind = kind,
            title = title,
            episodeCode = episodeCode,
            episodeTitle = episodeTitle,
            subtitle = subtitleParts.joinToString(" · "),
            plot = plot,
            durationLabel = durationLabel,
            localResumeLabel = resume.localResumeLabel,
            remoteResumeLabel = resume.remoteResumeLabel,
            hasDistinctResumePositions = resume.hasDistinctResumePositions,
            progressFraction = resume.progressFraction,
            canResumeLocal = resume.canResumeLocal,
            canResumeRemote = resume.canResumeRemote,
            isWatched = video.isWatched || video.resumeMs == PlayerActivity.LAST_POSITION_END,
            posterModel = posterModel,
            backdropModel = backdropModel,
            badges = badges,
            showId = showId,
            nextEpisode = nextEpisode,
            focusNextEpisodeByDefault = nextEpisode != null && video is Episode && video.reachedWatchBoundary(),
            versions = versions,
            technicalSpecs = specs,
            subtitles = subtitles,
            filePath = video.filePath.orEmpty(),
            fileSizeLabel = formatSize(video.size),
            isIndexed = video.isIndexed,
            hasScraperData = video.hasScraperData(),
            canDelete = video.locationSupportsDelete()
        )
    }

    private fun buildTechnicalSpecs(
        video: Video,
        metadata: VideoMetadata?,
        isLoading: Boolean,
        isUnreachable: Boolean
    ): VideoTechnicalSpecsState {
        val fileName = video.filenameNonCryptic?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
        val parentPath = runCatching { VideoInfoCommonClass.getParentPath(video) }.getOrNull().orEmpty()
        val sizeBytes = metadata?.fileSize?.takeIf { it > 0L } ?: video.size
        val sizeLabel = formatSize(sizeBytes)

        if (metadata == null) {
            return VideoTechnicalSpecsState(
                isLoading = isLoading,
                isUnreachable = isUnreachable,
                fileName = fileName,
                parentPath = parentPath,
                fileSizeLabel = sizeLabel
            )
        }

        val videoSummary = if (metadata.videoTrack != null) {
            runCatching { VideoInfoCommonClass.getVideoTrackString(metadata, appContext.resources) }
                .getOrNull()
                .orEmpty()
                .trim()
        } else {
            ""
        }

        val hdrBadge = measuredHdrBadge(metadata.videoTrack?.colorTrc ?: 0)
        val audioTracks = buildAudioTrackSpecs(metadata)

        return VideoTechnicalSpecsState(
            isLoading = false,
            isUnreachable = isUnreachable,
            fileName = fileName,
            parentPath = parentPath,
            fileSizeLabel = sizeLabel,
            videoTrackSummary = videoSummary,
            hdrBadge = hdrBadge,
            audioTracks = audioTracks
        )
    }

    private fun buildAudioTrackSpecs(metadata: VideoMetadata): List<AudioTrackSpec> {
        val count = metadata.audioTrackNb
        if (count <= 0) return emptyList()
        val res = appContext.resources
        val result = ArrayList<AudioTrackSpec>(count)
        for (i in 0 until count) {
            val audio = metadata.getAudioTrack(i) ?: continue
            val parts = ArrayList<String>(7)
            val prefix = if (count > 1) "${i + 1}." else ""
            val trackName = ISO639codes.generateTrackName(
                appContext,
                audio.name,
                audio.language,
                null,
                audio.disposition,
                true
            )
            if (prefix.isNotEmpty()) parts.add(prefix)
            if (!trackName.isNullOrBlank()) parts.add(trackName)
            if (!audio.format.isNullOrBlank()) parts.add(audio.format)
            if (!audio.channels.isNullOrBlank()) parts.add(audio.channels)
            if (audio.bitRate > 0) parts.add("${audio.bitRate} kb/s")
            if (audio.sampleRate > 0) parts.add("${audio.sampleRate} Hz")
            if (audio.vbr) parts.add(res.getString(R.string.info_audio_vbr))
            val label = parts.joinToString(" · ")
            if (label.isNotBlank()) {
                result.add(AudioTrackSpec(key = "aud_$i", label = label))
            }
        }
        return result
    }

    private fun buildSubtitlesState(
        video: Video,
        metadata: VideoMetadata?,
        externalSubs: List<SubtitleManager.SubtitleFile>,
        isLoading: Boolean
    ): VideoSubtitlesState {
        val embedded = ArrayList<SubtitleTrackSpec>()
        if (metadata != null) {
            var idx = 0
            for (n in 0 until metadata.subtitleTrackNb) {
                val sub = metadata.getSubtitleTrack(n) ?: continue
                // Exclude external tracks from embedded list (matches SubtitlesDetailsRowPresenter)
                if (sub.isExternal) continue
                idx += 1
                val trackName = ISO639codes.generateTrackName(
                    appContext,
                    sub.name,
                    sub.language,
                    VideoUtils.getSubtitleFormatLabel(appContext, sub.format),
                    sub.disposition,
                    true
                )
                val label = if (!trackName.isNullOrBlank()) "$idx. $trackName" else "$idx."
                embedded.add(SubtitleTrackSpec(key = "emb_$n", label = label))
            }
        }

        val external = externalSubs.mapIndexedNotNull { index, subFile ->
            val rawName = subFile.mName?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val displayName = rawName.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
            }
            SubtitleTrackSpec(key = "ext_${index}_$rawName", label = "${index + 1}. $displayName")
        }

        val scheme = video.fileUri?.scheme
        val canChoose = scheme == "file" || scheme == "smb"

        return VideoSubtitlesState(
            isLoading = isLoading,
            embeddedTracks = embedded,
            externalTracks = external,
            canChooseLocal = canChoose
        )
    }

    private fun buildBadgesFromMetadata(
        video: Video,
        metadata: VideoMetadata,
        hdrBadge: String?
    ): List<String> {
        val videoTrack = metadata.videoTrack
        val width = metadata.videoWidth
        val height = metadata.videoHeight
        val def = when {
            width >= 3800 || height >= 2000 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K
            width >= 1800 || height >= 1000 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P
            width >= 1200 || height >= 700 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P
            width > 0 || height > 0 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_SD
            else -> video.normalizedDefinition
        }
        val audioTracks = (0 until metadata.audioTrackNb).mapNotNull { i ->
            val a = metadata.getAudioTrack(i) ?: return@mapNotNull null
            val (codec, tier) = VideoBadgeFormatter.normalizeAudioCodec(a.format)
            val (ch, chRank) = VideoBadgeFormatter.normalizeChannels(a.channels)
            if (codec != null || ch != null) AudioTrackInfo(codec, tier, ch, chRank) else null
        }
        val bestAudio = audioTracks.maxWithOrNull(
            compareBy<AudioTrackInfo> { it.channelsRank }.thenBy { it.codecTier }
        )

        val badges = ArrayList<String>(5)
        VideoBadgeFormatter.resolutionBadge(def)?.let { badges.add(it) }
        VideoBadgeFormatter.normalizeVideoCodec(videoTrack?.format).first?.let { badges.add(it) }
        hdrBadge?.let { badges.add(it) }
        bestAudio?.badgeLabel?.let { badges.add(it) }
        if (video.is3D || (videoTrack?.s3dMode ?: 0) > 0) badges.add("3D")
        return badges
    }

    private fun formatSize(sizeBytes: Long): String =
        if (sizeBytes > 0L) Formatter.formatShortFileSize(appContext, sizeBytes) else ""

    private fun formatSourceLabel(uri: Uri?): String {
        if (uri == null) return "Local"
        if (FileUtils.isLocal(uri)) return "Local"
        return uri.scheme?.uppercase(Locale.US) ?: "Network"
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
        if (!urlOrUri.isNullOrBlank()) return urlOrUri
        return null
    }

    companion object {
        // Bounded in-memory cache of complete probe results (tracks, languages, embedded subs)
        private val metadataCache = LruCache<String, VideoMetadata>(64)

        internal fun cacheKeyFor(video: Video): String =
            "${video.filePath.orEmpty()}|${video.size}"

        internal fun isTorrentFile(uri: Uri?): Boolean =
            uri?.lastPathSegment?.endsWith(".torrent", ignoreCase = true) == true

        internal fun isEmptyMetadata(metadata: VideoMetadata): Boolean =
            metadata.fileSize == 0L && metadata.videoTrack == null && metadata.audioTrackNb == 0

        /**
         * Measured HDR transfer characteristic (AVCOL_TRC_* from FFmpeg/avos):
         * 16 = SMPTE ST 2084 (PQ), 18 = ARIB STD-B67 (HLG).
         * Returns null when unmeasured (e.g. background retriever leaves colorTrc == 0).
         */
        internal fun measuredHdrBadge(colorTrc: Int): String? = when (colorTrc) {
            16 -> "PQ"
            18 -> "HLG"
            else -> null
        }

        internal fun resolveResumeState(
            localResumeMs: Int,
            remoteResumeMs: Int,
            durationMs: Int
        ): ResumeState {
            val validLocal = localResumeMs > 0 &&
                localResumeMs != PlayerActivity.LAST_POSITION_END &&
                (durationMs <= 0 || localResumeMs < durationMs)
            val validRemote = remoteResumeMs > 0 &&
                remoteResumeMs != PlayerActivity.LAST_POSITION_END &&
                (durationMs <= 0 || remoteResumeMs < durationMs)

            // Treat positions within 2 seconds of each other as equal
            val distinct = validLocal && validRemote && kotlin.math.abs(localResumeMs - remoteResumeMs) > 2_000

            val localLabel = if (validLocal) formatDuration(localResumeMs) else null
            val remoteLabel = if (validRemote) formatDuration(remoteResumeMs) else null

            val bestResume = when {
                validLocal && validRemote -> maxOf(localResumeMs, remoteResumeMs)
                validLocal -> localResumeMs
                validRemote -> remoteResumeMs
                else -> 0
            }
            val progress = if (durationMs > 0 && bestResume > 0) {
                (bestResume.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            return ResumeState(
                canResumeLocal = validLocal,
                canResumeRemote = validRemote,
                localResumeLabel = localLabel,
                remoteResumeLabel = remoteLabel,
                hasDistinctResumePositions = distinct,
                progressFraction = progress
            )
        }

        internal fun formatDuration(durationMs: Int): String {
            val totalMinutes = (durationMs / 60_000).coerceAtLeast(1)
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            return if (hours > 0) {
                String.format(Locale.US, "%dh %02dm", hours, minutes)
            } else {
                String.format(Locale.US, "%dm", minutes)
            }
        }

        /**
         * Preserves [frozenOrderIds] while navigating versions so sorting never
         * silently reorders cards under the user's cursor; otherwise sorts by quality.
         */
        internal fun orderSiblingVersions(
            siblings: List<Video>,
            frozenOrderIds: List<Long>
        ): List<Video> {
            if (siblings.size <= 1) return siblings
            if (frozenOrderIds.isNotEmpty()) {
                val orderMap = frozenOrderIds.withIndex().associate { it.value to it.index }
                return siblings.sortedWith(
                    compareBy<Video> { orderMap[it.id] ?: Int.MAX_VALUE }
                        .thenByDescending { VideoBadgeFormatter.profileOf(it).resolutionRank }
                )
            }
            return siblings.sortedWith { a, b ->
                VideoBadgeFormatter.compareQuality(
                    VideoBadgeFormatter.profileOf(b),
                    VideoBadgeFormatter.profileOf(a)
                )
            }
        }

        internal fun buildNextEpisodeRawSql(): String = """
            SELECT
                f.${android.provider.BaseColumns._ID},
                e.season_episode,
                e.number_episode,
                e.name_episode
            FROM episode AS e
            CROSS JOIN files AS f ON (f._id = e.video_id)
            WHERE e.show_episode = ?
              AND ((e.season_episode = ? AND e.number_episode = ?) OR (e.season_episode = ? AND e.number_episode = 1))
              AND f.volume_hidden = 0
              AND f.media_type = 3
              AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
              AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))
            ORDER BY e.season_episode ASC, e.number_episode ASC
            LIMIT 1
        """.trimIndent()

        internal fun buildMovieSiblingsRawSql(): String = """
            SELECT
                f.${android.provider.BaseColumns._ID} AS ${android.provider.BaseColumns._ID},
                f.${VideoStore.MediaColumns.DATA} AS ${VideoStore.MediaColumns.DATA},
                COALESCE(m.name_movie, f.${VideoStore.MediaColumns.TITLE}) AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_NAME},
                f.${VideoStore.Video.VideoColumns.BOOKMARK} AS ${VideoStore.Video.VideoColumns.BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK} AS ${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} AS ${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED},
                COALESCE(mp.m_po_large_file, m.cover_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_COVER_PATH},
                f.${VideoStore.Video.VideoColumns.DURATION} AS ${VideoStore.Video.VideoColumns.DURATION},
                f.${VideoStore.Video.VideoColumns.SIZE} AS ${VideoStore.Video.VideoColumns.SIZE},
                f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN},
                f.${VideoStore.Video.VideoColumns.CREDITS_START_MS} AS ${VideoStore.Video.VideoColumns.CREDITS_START_MS},
                f.${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY} AS ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY},
                f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_STEREO},
                f.${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION} AS ${VideoStore.Video.VideoColumns.ARCHOS_VIDEO_DEFINITION},
                f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} AS ${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER},
                f.${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL} AS ${VideoStore.Video.VideoColumns.SUBTITLE_COUNT_EXTERNAL},
                m.m_online_id AS ${VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID},
                f.${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE} AS ${VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE},
                m._id AS ${VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID},
                m.m_coll_id AS ${VideoStore.Video.VideoColumns.SCRAPER_C_ID},
                m.name_movie AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                mb.m_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                mb.m_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                COALESCE(m.year_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_DATE},
                COALESCE(m.rating_movie, '-1') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_RATING},
                COALESCE(m.m_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
                COALESCE(m.plot_movie, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_PLOT},
                m.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
                f.${android.provider.MediaStore.Video.VideoColumns.HEIGHT} AS ${android.provider.MediaStore.Video.VideoColumns.HEIGHT},
                f.${android.provider.MediaStore.Video.VideoColumns.WIDTH} AS ${android.provider.MediaStore.Video.VideoColumns.WIDTH}
            FROM movie AS m
            CROSS JOIN files AS f ON (f._id = m.video_id)
            LEFT JOIN movie_posters AS mp ON (m.m_poster_id = mp._id)
            LEFT JOIN movie_backdrops AS mb ON (m.m_backdrop_id = mb._id)
            WHERE m.m_online_id = ?
              AND f.volume_hidden = 0
              AND f.media_type = 3
              AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
              AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))
        """.trimIndent()

        internal fun buildEpisodeSiblingsRawSql(): String = """
            SELECT
                f.${android.provider.BaseColumns._ID} AS ${android.provider.BaseColumns._ID},
                f.${VideoStore.MediaColumns.DATA} AS ${VideoStore.MediaColumns.DATA},
                COALESCE(s.name_show, f.${VideoStore.MediaColumns.TITLE}) AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_NAME},
                f.${VideoStore.Video.VideoColumns.BOOKMARK} AS ${VideoStore.Video.VideoColumns.BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK} AS ${VideoStore.Video.VideoColumns.ARCHOS_BOOKMARK},
                f.${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED} AS ${VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED},
                COALESCE(ep.s_po_large_file, e.cover_episode, sp.s_po_large_file, s.cover_show, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_COVER_PATH},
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
                s._id AS ${VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID},
                e._id AS ${VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID},
                e.name_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_NAME},
                e.season_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_SEASON},
                e.number_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE},
                e.picture_episode AS ${VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE},
                s.name_show AS ${VideoStore.Video.VideoColumns.SCRAPER_TITLE},
                sb.s_bd_large_url AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL},
                sb.s_bd_large_file AS ${VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE},
                COALESCE(e.aired_episode, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_DATE},
                COALESCE(e.rating_episode, '-1') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_RATING},
                COALESCE(s.s_content_rating, '') AS ${VideoStore.Video.VideoColumns.SCRAPER_CONTENT_RATING},
                COALESCE(e.plot_episode, '') AS ${com.archos.mediacenter.video.browser.loader.VideoLoader.COLUMN_PLOT},
                s.${VideoStore.Video.VideoColumns.NOVA_PINNED} AS ${VideoStore.Video.VideoColumns.NOVA_PINNED},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT},
                f.${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT} AS ${VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT},
                f.${android.provider.MediaStore.Video.VideoColumns.HEIGHT} AS ${android.provider.MediaStore.Video.VideoColumns.HEIGHT},
                f.${android.provider.MediaStore.Video.VideoColumns.WIDTH} AS ${android.provider.MediaStore.Video.VideoColumns.WIDTH}
            FROM episode AS e
            CROSS JOIN files AS f ON (f._id = e.video_id)
            INNER JOIN show AS s ON (s._id = e.show_episode)
            LEFT JOIN show_posters AS ep ON (e.e_poster_id = ep._id)
            LEFT JOIN show_posters AS sp ON (s.s_poster_id = sp._id)
            LEFT JOIN show_backdrops AS sb ON (s.s_backdrop_id = sb._id)
            WHERE e.season_episode = ?
              AND e.number_episode = ?
              AND s.s_online_id = ?
              AND f.volume_hidden = 0
              AND f.media_type = 3
              AND f.${VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER} = 0
              AND (f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))
        """.trimIndent()

        /**
         * Matches Classic [MultipleVideoLoader] semantics: groups by `video_online_id > 0`,
         * keeps movie and episode types separate, and always includes the requested `_id`.
         */
        internal fun buildSiblingVersionsSpec(videoId: Long): VideoQuerySpec {
            val idCol = VideoStore.Video.VideoColumns._ID
            val onlineCol = VideoStore.Video.VideoColumns.SCRAPER_VIDEO_ONLINE_ID
            val movieCol = VideoStore.Video.VideoColumns.SCRAPER_MOVIE_ID
            val epCol = VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID
            val hideFilter = LoaderUtils.HIDE_USER_HIDDEN_FILTER

            val selection = "$hideFilter AND (" +
                "($onlineCol = (SELECT $onlineCol FROM video WHERE $idCol = ? AND $hideFilter) " +
                "AND $onlineCol > 0 AND (" +
                "($movieCol IS NOT NULL AND (SELECT $movieCol FROM video WHERE $idCol = ?) IS NOT NULL) OR " +
                "($epCol IS NOT NULL AND (SELECT $epCol FROM video WHERE $idCol = ?) IS NOT NULL)" +
                ")) OR $idCol = ?)"
            val arg = videoId.toString()
            return VideoQuerySpec(
                projection = VideoQuerySpec.BADGE_PROJECTION,
                selection = selection,
                selectionArgs = arrayOf(arg, arg, arg, arg)
            )
        }

        /**
         * Matches Classic [NextEpisodeLoader] lookup rules: next episode in current season
         * or S+1 E01, ordered by season, episode LIMIT 1.
         */
        internal fun buildNextEpisodeSpec(
            showId: Long,
            season: Int,
            episode: Int
        ): VideoQuerySpec {
            val base = VideoQuerySpec.baseSelection(hideWatched = false, hideUserHidden = true)
            val showCol = VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID
            val seasonCol = VideoStore.Video.VideoColumns.SCRAPER_E_SEASON
            val epCol = VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE
            val filter = "$showCol=? AND (($seasonCol=? AND $epCol=?) OR ($seasonCol=? AND $epCol=?))"
            val selection = if (base.isEmpty()) filter else "$base AND $filter"
            return VideoQuerySpec(
                projection = VideoQuerySpec.BADGE_PROJECTION,
                selection = selection,
                selectionArgs = arrayOf(
                    showId.toString(),
                    season.toString(),
                    (episode + 1).toString(),
                    (season + 1).toString(),
                    "1"
                ),
                sortOrder = "$seasonCol, $epCol LIMIT 1"
            )
        }
    }
}
