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

@Immutable
data class TvShowPreviewSeed(
    val showId: Long,
    val title: String,
    val subtitle: String,
    val plot: String,
    val posterModel: Any?,
    val backdropModel: Any?
)

@Immutable
data class SeasonInfo(
    val seasonNumber: Int,
    val episodeCount: Int,
    val watchedCount: Int,
    val posterModel: Any? = null,
    val downloadCount: Int = 0
) {
    val isWatched: Boolean
        get() = episodeCount > 0 && watchedCount >= episodeCount
}

@Immutable
data class EpisodeRowItem(
    val videoId: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val codeLabel: String,
    val title: String,
    val plot: String,
    val durationLabel: String,
    val posterModel: Any? = null,
    val progressFraction: Float = 0f,
    val isWatched: Boolean = false,
    val resolutionBadge: String? = null,
    val technicalBadges: List<String> = emptyList()
)

@Immutable
data class TvShowDetailsUiState(
    val isLoading: Boolean = true,
    val isMissing: Boolean = false,
    val showId: Long = -1L,
    val title: String = "",
    val subtitle: String = "",
    val plot: String = "",
    val genres: String = "",
    val actors: String = "",
    val studios: String = "",
    val seasonCount: Int = 0,
    val episodeCount: Int = 0,
    val watchedCount: Int = 0,
    val isWatched: Boolean = false,
    val posterModel: Any? = null,
    val backdropModel: Any? = null,
    val seasons: List<SeasonInfo> = emptyList(),
    val selectedSeasonNumber: Int? = null,
    val isLoadingEpisodes: Boolean = false,
    val episodes: List<EpisodeRowItem> = emptyList(),
    val resumeEpisode: EpisodeRowItem? = null,
    val trailers: List<TrailerItem> = emptyList(),
    val posters: List<ArtworkOption> = emptyList(),
    val backdrops: List<ArtworkOption> = emptyList(),
    val webLinks: List<WebLinkItem> = emptyList()
) {
    val selectedSeason: SeasonInfo?
        get() = seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }

    val activePosterModel: Any?
        get() = posterModel ?: selectedSeason?.posterModel
}
