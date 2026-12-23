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
package com.archos.mediacenter.video.ui.model

import androidx.compose.runtime.Immutable

enum class LibrarySort {
    DEFAULT, TITLE_ASC, TITLE_DESC, ADDED, RELEASE_DESC, RELEASE_ASC, RATING, DURATION,
    PREMIERE_DESC, PREMIERE_ASC, EPISODE_COUNT, LAST_YEAR, FIRST_YEAR, MOVIE_COUNT
}

enum class EpisodePeriod { WEEK, MONTH, YEAR }

@Immutable
enum class TvShowViewTab {
    ALL,
    BY_GENRE,
    BY_RATING,
    BY_ALPHA,
    EPISODES_BY_DATE
}

@Immutable
enum class AnimeViewTab {
    ALL_MOVIES,
    ALL_SHOWS,
    BY_GENRE,
    BY_YEAR,
    COLLECTIONS
}

/** Local scraper row IDs. The active tab determines whether they identify movies, shows or episodes. */
@Immutable
data class LibraryBucket(
    val id: Long,
    val label: String,
    val idsCsv: String,
    val count: Int
)

@Immutable
data class LibraryPaneUiState<T>(
    val activeTab: T,
    val buckets: List<LibraryBucket> = emptyList(),
    val selectedBucketId: Long? = null,
    val items: List<HomeVideoItem> = emptyList(),
    val isLoadingBuckets: Boolean = false,
    /** Stays true while a preview or the previous grid is visible during a load. */
    val isLoadingItems: Boolean = true,
    /** Last complete total for this direct tab. Null until its first successful load. */
    val confirmedItemCount: Int? = null,
    val appliedSort: LibrarySort? = null,
    val episodePeriod: EpisodePeriod = EpisodePeriod.WEEK,
    val hasError: Boolean = false
) {
    val selectedBucket: LibraryBucket?
        get() = selectedBucketId?.let { id -> buckets.firstOrNull { it.id == id } }
            ?: buckets.firstOrNull()
}
