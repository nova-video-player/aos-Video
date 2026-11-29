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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VideoDetailsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = VideoDetailsRepository(application)
    private val _uiState = MutableStateFlow(VideoDetailsUiState())
    val uiState: StateFlow<VideoDetailsUiState> = _uiState.asStateFlow()

    private var currentVideo: Video? = null

    fun load(video: Video) {
        currentVideo = video
        viewModelScope.launch {
            _uiState.value = repository.loadDetails(video)
        }
    }

    fun refresh() {
        val video = _uiState.value.video ?: currentVideo ?: return
        viewModelScope.launch {
            _uiState.value = repository.loadDetails(video)
        }
    }

    fun toggleWatched() {
        val video = _uiState.value.video ?: currentVideo ?: return
        viewModelScope.launch {
            _uiState.value = repository.toggleWatched(video)
        }
    }
}
