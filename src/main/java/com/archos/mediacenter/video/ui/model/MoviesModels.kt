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
enum class MovieViewTab {
    ALL,
    BY_GENRE,
    BY_YEAR,
    BY_RATING,
    BY_ALPHA,
    COLLECTIONS
}

@Immutable
data class MovieFilterBucket(
    val id: Long,
    val label: String,
    val movieIdsCsv: String,
    val count: Int
)

@Immutable
data class MoviesUiState(
    val activeTab: MovieViewTab = MovieViewTab.ALL,
    val buckets: List<MovieFilterBucket> = emptyList(),
    val selectedBucketId: Long? = null,
    val movies: List<HomeVideoItem> = emptyList(),
    val isLoadingBuckets: Boolean = false,
    val isLoadingMovies: Boolean = true,
    val hasError: Boolean = false
) {
    val selectedBucket: MovieFilterBucket?
        get() = selectedBucketId?.let { id -> buckets.firstOrNull { it.id == id } }
            ?: buckets.firstOrNull()
}
