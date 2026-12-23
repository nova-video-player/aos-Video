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

/** Inputs for a single movie's hero badges. No cursor, media object or I/O is needed on focus. */
@Immutable
data class MovieBadgeInput(
    val definition: Int,
    val videoFormat: String?,
    val guessedVideoFormat: String?,
    val audioFormat: String?,
    val guessedAudioFormat: String?,
    val is3d: Boolean,
    val fileName: String,
    val versionCount: Int = 1
)

@Immutable
data class HomeVideoItem(
    val id: Long,
    val title: String,
    val subtitle: String,
    val plot: String,
    val year: Int,
    val rating: Float,
    val posterModel: Any?,
    val backdropModel: Any?,
    val progressFraction: Float,
    val isWatched: Boolean,
    val resolutionBadge: String?,
    val technicalBadges: List<String> = emptyList(),
    val isTvShow: Boolean = false,
    val isCollection: Boolean = false,
    val scraperId: Long = -1L,
    val deferredBadges: MovieBadgeInput? = null,
    val deferredMovieHero: Boolean = false,
    val dateAdded: Long = 0,
    val durationMs: Int = 0,
    val premiereMs: Long? = null,
    val itemCount: Int = 0,
    val lastYear: Int = 0
) {
    val posterKey: String
        get() = when {
            isCollection -> "collection_$id"
            isTvShow -> "tvshow_$id"
            else -> "video_$id"
        }
}

@Immutable
enum class RowLoadStatus {
    LOADING,
    CONTENT,
    EMPTY,
    ERROR
}

@Immutable
data class HomeRowState(
    val items: List<HomeVideoItem> = emptyList(),
    val status: RowLoadStatus = RowLoadStatus.LOADING
)

@Immutable
data class HomeUiState(
    val watchingUpNextState: HomeRowState = HomeRowState(status = RowLoadStatus.EMPTY),
    val lastAddedState: HomeRowState = HomeRowState(),
    val lastPlayedState: HomeRowState = HomeRowState(),
    val nonScrapedCount: Int = 0,
    val nonScrapedStatus: RowLoadStatus = RowLoadStatus.LOADING,
    val showWatchingUpNext: Boolean = false,
    val showLastAdded: Boolean = true,
    val showLastPlayed: Boolean = true,
    val isSmartRecentlyRows: Boolean = false,
    val showAnimesRow: Boolean = true,
    val isPrivateMode: Boolean = false
) {
    val watchingUpNext: List<HomeVideoItem>
        get() = watchingUpNextState.items

    val lastAdded: List<HomeVideoItem>
        get() = lastAddedState.items

    val lastPlayed: List<HomeVideoItem>
        get() = lastPlayedState.items

    val isLoading: Boolean
        get() = !hasAnyVideos && (
            (showWatchingUpNext && watchingUpNextState.status == RowLoadStatus.LOADING) ||
                (showLastAdded && lastAddedState.status == RowLoadStatus.LOADING) ||
                (showLastPlayed && lastPlayedState.status == RowLoadStatus.LOADING)
            )

    val hasAnyVideos: Boolean
        get() = watchingUpNext.isNotEmpty() || lastAdded.isNotEmpty() || lastPlayed.isNotEmpty()

    val firstAvailableItem: HomeVideoItem?
        get() = watchingUpNext.firstOrNull()
            ?: lastAdded.firstOrNull()
            ?: lastPlayed.firstOrNull()
}
