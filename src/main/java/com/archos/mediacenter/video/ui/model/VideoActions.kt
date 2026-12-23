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

enum class VideoManagementAction { ADD_TO_LIST, SCRAP, UNSCRAP, INDEX, UNINDEX, DELETE }

@Immutable
data class VideoActions(
    val playback: List<PlaybackMode>,
    val management: List<VideoManagementAction>,
    val nextEpisode: NextEpisodeInfo?,
    val showId: Long?,
    val canChooseSubtitles: Boolean
) {
    val primaryPlayback: PlaybackMode? get() = playback.firstOrNull()
    val canDelete: Boolean get() = VideoManagementAction.DELETE in management

    companion object {
        private val unavailable = VideoActions(emptyList(), emptyList(), null, null, false)

        /** A preview or a previous source can supply artwork while the actual file is loading. */
        internal fun forSource(state: VideoDetailsUiState): VideoActions = with(state) {
            if (!isSourceReady || isLoading || isMissing || (videoId < 0 && filePath.isBlank())) return unavailable
            val modes = buildList {
                when {
                    canResumeLocal && canResumeRemote && hasDistinctResumePositions -> {
                        add(PlaybackMode.LOCAL_RESUME)
                        add(PlaybackMode.REMOTE_RESUME)
                    }
                    canResumeLocal -> add(PlaybackMode.DEFAULT)
                    canResumeRemote -> add(PlaybackMode.REMOTE_RESUME)
                }
                add(PlaybackMode.FROM_START)
            }
            val actions = buildList {
                if (isIndexed) {
                    if (hasScraperData) {
                        add(VideoManagementAction.ADD_TO_LIST)
                        add(VideoManagementAction.UNSCRAP)
                    } else {
                        add(VideoManagementAction.SCRAP)
                    }
                    add(VideoManagementAction.UNINDEX)
                } else {
                    add(VideoManagementAction.INDEX)
                }
                if (canDelete) add(VideoManagementAction.DELETE)
            }
            VideoActions(modes, actions, nextEpisode, showId.takeIf { it > 0L }, subtitles.canChooseLocal)
        }
    }
}
