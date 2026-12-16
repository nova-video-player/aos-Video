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
package com.archos.mediacenter.video.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.ui.data.VideoDetailsRepository
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VideoDetailsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = VideoDetailsRepository(application)
    private val _uiState = MutableStateFlow(VideoDetailsUiState())
    val uiState: StateFlow<VideoDetailsUiState> = _uiState.asStateFlow()

    private val _dataRevision = MutableStateFlow(0)
    val dataRevision: StateFlow<Int> = _dataRevision.asStateFlow()

    private var currentVideoId: Long = -1L
    private var playbackVideo: Video? = null
    private var activeJob: Job? = null

    fun currentPlaybackVideo(): Video? = playbackVideo

    fun load(videoId: Long) {
        if (videoId < 0L) return
        val isNewVideo = currentVideoId != videoId
        currentVideoId = videoId
        if (isNewVideo) {
            playbackVideo = null
            _uiState.value = VideoDetailsUiState(isLoading = true, videoId = videoId)
        }
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val result = repository.loadDetailsById(videoId)
            playbackVideo = result.playbackVideo
            _uiState.value = result.uiState
        }
    }

    fun refresh() {
        val videoId = currentVideoId
        if (videoId < 0L) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val result = repository.loadDetailsById(videoId)
            playbackVideo = result.playbackVideo
            _uiState.value = result.uiState
        }
    }

    fun toggleWatched() {
        val video = playbackVideo ?: return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val result = repository.toggleWatched(video)
            playbackVideo = result.playbackVideo
            _uiState.value = result.uiState
            _dataRevision.value += 1
        }
    }
}
