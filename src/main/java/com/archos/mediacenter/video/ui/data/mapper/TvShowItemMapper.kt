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

import android.provider.BaseColumns
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader
import com.archos.mediacenter.video.ui.data.mapper.resolveImageModel
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediaprovider.video.VideoStore
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun parseTvShowCursor(cursor: android.database.Cursor): List<HomeVideoItem> {
    val result = ArrayList<HomeVideoItem>()
    cursor.use { c ->
        if (!c.moveToFirst()) return emptyList()
        val idCol = c.getColumnIndex(BaseColumns._ID)
        val titleCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_TITLE)
        val coverCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_COVER)
        val backdropFileCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_FILE)
        val backdropUrlCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
        val plotCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PLOT)
        val ratingCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_RATING)
        val premiereCol = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED)
        val addedCol = c.getColumnIndex(AllTvshowsLoader.SORT_COUMN_LAST_ADDED)
        val seasonCountCol = c.getColumnIndex(AllTvshowsLoader.COLUMN_SEASON_COUNT)
        val episodeCountCol = c.getColumnIndex(AllTvshowsLoader.COLUMN_EPISODE_COUNT)
        val watchedCountCol = c.getColumnIndex(AllTvshowsLoader.COLUMN_EPISODE_WATCHED_COUNT)
        do {
            currentCoroutineContext().ensureActive()
            val id = if (idCol >= 0) c.getLong(idCol) else continue
            val title = if (titleCol >= 0) c.getString(titleCol).orEmpty() else ""
            val coverPath = if (coverCol >= 0) c.getString(coverCol) else null
            val backdropFile = if (backdropFileCol >= 0) c.getString(backdropFileCol) else null
            val backdropUrl = if (backdropUrlCol >= 0) c.getString(backdropUrlCol) else null
            val plot = if (plotCol >= 0) c.getString(plotCol).orEmpty() else ""
            val rating = if (ratingCol >= 0) c.getFloat(ratingCol) else 0f
            val seasons = if (seasonCountCol >= 0) c.getInt(seasonCountCol) else 0
            val episodes = if (episodeCountCol >= 0) c.getInt(episodeCountCol) else 0
            val watched = if (watchedCountCol >= 0) c.getInt(watchedCountCol) else 0

            val parts = ArrayList<String>(2)
            if (seasons > 0 && episodes > 0) {
                parts.add("${seasons}S · ${episodes}E")
            } else if (episodes > 0) {
                parts.add("${episodes}E")
            }
            if (rating > 0f) {
                parts.add(String.format(Locale.US, "★ %.1f", rating))
            }
            val posterModel = resolveImageModel(coverPath, null)
            val backdropModel = resolveImageModel(backdropFile, backdropUrl) ?: posterModel
            val progress = if (episodes > 0 && watched > 0 && watched < episodes) {
                (watched.toFloat() / episodes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            result.add(
                HomeVideoItem(
                    id = id,
                    title = title,
                    subtitle = parts.joinToString(" · "),
                    plot = plot,
                    year = 0,
                    rating = rating,
                    posterModel = posterModel,
                    backdropModel = backdropModel,
                    progressFraction = progress,
                    isWatched = episodes > 0 && watched >= episodes,
                    resolutionBadge = null,
                    isTvShow = true,
                    scraperId = id,
                    dateAdded = if (addedCol >= 0) c.getLong(addedCol) else 0L,
                    premiereMs = if (premiereCol >= 0 && !c.isNull(premiereCol)) c.getLong(premiereCol) else null,
                    itemCount = episodes
                )
            )
        } while (c.moveToNext())
    }
    return result
}
