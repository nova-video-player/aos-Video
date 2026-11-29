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
import com.archos.mediacenter.video.browser.adapters.`object`.Video

@Immutable
data class VideoDetailsUiState(
    val isLoading: Boolean = true,
    val video: Video? = null,
    val title: String = "",
    val subtitle: String = "",
    val plot: String = "",
    val durationLabel: String = "",
    val resumeLabel: String? = null,
    val progressFraction: Float = 0f,
    val canResume: Boolean = false,
    val isWatched: Boolean = false,
    val posterModel: Any? = null,
    val backdropModel: Any? = null,
    val badges: List<String> = emptyList(),
    val director: String = "",
    val actors: String = "",
    val genres: String = "",
    val filePath: String = "",
    val fileSizeLabel: String = ""
)
