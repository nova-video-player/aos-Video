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
data class CollectionPreviewSeed(
    val collectionId: Long,
    val title: String,
    val subtitle: String,
    val plot: String,
    val posterModel: Any?,
    val backdropModel: Any?
)

@Immutable
data class CollectionMovieItem(
    val videoId: Long,
    val title: String,
    val year: Int,
    val rating: Float,
    val durationLabel: String,
    val plot: String,
    val posterModel: Any? = null,
    val progressFraction: Float = 0f,
    val isWatched: Boolean = false,
    val resolutionBadge: String? = null,
    val technicalBadges: List<String> = emptyList()
)

@Immutable
data class CollectionDetailsUiState(
    val isLoading: Boolean = true,
    val isMissing: Boolean = false,
    val isLoadingMovies: Boolean = false,
    val collectionId: Long = -1L,
    val title: String = "",
    val subtitle: String = "",
    val plot: String = "",
    val actors: String = "",
    val movieCount: Int = 0,
    val watchedCount: Int = 0,
    val isWatched: Boolean = false,
    val posterModel: Any? = null,
    val backdropModel: Any? = null,
    val posters: List<ArtworkOption> = emptyList(),
    val backdrops: List<ArtworkOption> = emptyList(),
    val movies: List<CollectionMovieItem> = emptyList(),
    val resumeMovie: CollectionMovieItem? = null
)
