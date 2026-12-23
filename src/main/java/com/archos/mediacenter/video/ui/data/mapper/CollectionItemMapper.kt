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

import com.archos.mediacenter.video.ui.data.mapper.resolveImageModel
import com.archos.mediacenter.video.ui.data.query.CollectionQueries
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun parseCollectionCursor(
    cursor: android.database.Cursor,
    movieCountLabel: (Int) -> String
): List<HomeVideoItem> {
    val result = ArrayList<HomeVideoItem>()
    cursor.use { c ->
        if (!c.moveToFirst()) return emptyList()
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
            currentCoroutineContext().ensureActive()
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
                    scraperId = id,
                    itemCount = movieCount,
                    lastYear = maxYear
                )
            )
        } while (c.moveToNext())
    }
    return result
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
