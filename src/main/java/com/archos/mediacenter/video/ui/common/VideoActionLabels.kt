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
package com.archos.mediacenter.video.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.model.VideoManagementAction

@Composable
internal fun VideoDetailsUiState.playbackLabel(mode: PlaybackMode): String {
    val label = when (mode) {
        PlaybackMode.DEFAULT, PlaybackMode.LOCAL_RESUME -> R.string.resume
        PlaybackMode.REMOTE_RESUME -> R.string.remote_resume
        PlaybackMode.FROM_START -> if (actions.playback.size > 1) R.string.play_from_beginning else R.string.play_selection
    }
    val position = when (mode) {
        PlaybackMode.DEFAULT, PlaybackMode.LOCAL_RESUME -> localResumeLabel
        PlaybackMode.REMOTE_RESUME -> remoteResumeLabel
        PlaybackMode.FROM_START -> null
    }
    return stringResource(label) + (position?.let { " ($it)" } ?: "")
}

@Composable
internal fun VideoManagementAction.label(): String = stringResource(
    when (this) {
        VideoManagementAction.ADD_TO_LIST -> R.string.add_to_list
        VideoManagementAction.SCRAP -> R.string.leanback_scrap
        VideoManagementAction.UNSCRAP -> R.string.leanback_unscrap
        VideoManagementAction.INDEX -> R.string.video_browser_index_file
        VideoManagementAction.UNINDEX -> R.string.video_browser_unindex_file
        VideoManagementAction.DELETE -> R.string.delete
    }
)
