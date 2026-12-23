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
import android.os.Bundle
import android.util.Log
import com.archos.mediacenter.utils.trakt.TraktService
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediascraper.*
import com.archos.mediascraper.preprocess.SearchPreprocessor
import com.archos.mediascraper.themoviedb3.ImageConfiguration
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only the chosen online match needs full metadata. A sidecar already contains its tags. */
internal class VideoMatch private constructor(
    val title: String, val subtitle: String, val poster: Any?,
    val search: SearchResult?, val sidecar: BaseTags?
) {
    companion object {
        fun online(result: SearchResult): VideoMatch {
            val episode = if (result.isTvShow) String.format(Locale.ROOT, "S%02dE%02d",
                result.originSearchSeason, result.originSearchEpisode) else null
            val subtitle = listOfNotNull(episode, result.year?.takeIf { it.isNotBlank() },
                result.originalTitle?.takeUnless { it.isBlank() || it == result.title }).joinToString(" · ")
            val poster = result.posterPath?.takeIf { it.startsWith("/") }?.let {
                ImageConfiguration.getUrl(it, ImageConfiguration.PosterSize.W342)
            }
            return VideoMatch(result.title.orEmpty(), subtitle, poster, result, null)
        }

        fun local(tags: BaseTags): VideoMatch {
            val episode = tags as? EpisodeTags
            val poster = tags.defaultPoster ?: episode?.showTags?.defaultPoster
            return VideoMatch(episode?.showTitle ?: tags.title.orEmpty(), "NFO",
                poster?.largeFile?.takeIf { it.isNotBlank() } ?: poster?.largeUrl, null, tags)
        }
    }
}

internal class VideoIdentificationRepository(private val app: Context) {
    private val details = VideoDetailsRepository(app)

    suspend fun source(id: Long): Pair<Video, String> = withContext(Dispatchers.IO) {
        val video = checkNotNull(details.indexedVideo(id))
        val info = SearchPreprocessor.instance().parseFileBasedWithTitleFallback(video.uri, video.name)
        video to info.searchSuggestion.orEmpty().ifBlank { video.filenameNonCryptic }
    }

    suspend fun sidecar(video: Video): VideoMatch? = withContext(Dispatchers.IO) {
        if (!NfoParser.isNetworkNfoParseEnabled(app)) return@withContext null
        val tags = NfoParser.getTagForFile(video.fileUri, app)
        if (tags is MovieTags || tags is EpisodeTags) VideoMatch.local(tags) else null
    }

    suspend fun find(video: Video, query: String): List<VideoMatch> = withContext(Dispatchers.IO) {
        val info = SearchPreprocessor.instance().parseFileBasedWithTitleFallback(video.uri, video.name)
        info.setUserInput(query)
        val results = Scraper(app).getAllMatches(info)
        check(results.isOkay || results.status == ScrapeStatus.NOT_FOUND)
        results.results.take(10).map(VideoMatch::online)
    }

    suspend fun apply(video: Video, match: VideoMatch) = withContext(Dispatchers.IO) {
        val tags = match.sidecar ?: fetch(checkNotNull(match.search))
        currentCoroutineContext().ensureActive()
        // The automatic scraper or a library refresh may have changed this file during search.
        val current = checkNotNull(details.indexedVideo(video.id))
        check(current.filePath == video.filePath && !current.hasScraperData())
        check(tags.save(app, current.id) >= 0)
        if (NfoWriter.isNfoAutoExportEnabled(app) && match.sidecar == null) {
            try {
                NfoWriter.export(current.fileUri, tags, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The library change has committed. Do not retry the save or log the source URI.
                Log.w("VideoIdentification", "NFO export failed (${e.javaClass.simpleName})")
            }
        }
        try {
            TraktService.onNewVideo(app)
        } catch (e: IllegalStateException) {
            Log.w("VideoIdentification", "Trakt sync unavailable after saving metadata")
        }
    }

    private fun fetch(result: SearchResult): BaseTags {
        val request = Bundle().apply {
            putBoolean(Scraper.ITEM_REQUEST_REFRESH_SHOW_METADATA, true)
            if (result.isTvShow) {
                putInt(Scraper.ITEM_REQUEST_SEASON, result.originSearchSeason)
                putInt(Scraper.ITEM_REQUEST_EPISODE, result.originSearchEpisode)
            }
        }
        val detail = Scraper.getDetails(result, request)
        check(detail.isOkay)
        val tag = detail.tag
        check(if (result.isTvShow) tag is EpisodeTags else tag is MovieTags)
        return tag
    }
}
