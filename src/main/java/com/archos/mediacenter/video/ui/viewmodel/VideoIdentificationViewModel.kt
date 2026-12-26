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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.archos.environment.NetworkState
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.ui.data.VideoIdentificationRepository
import com.archos.mediacenter.video.ui.data.VideoMatch
import com.archos.mediacenter.video.ui.data.libraryFileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class IdentificationState(
    val file: String = "", val query: String = "", val matches: List<VideoMatch> = emptyList(),
    val sidecar: VideoMatch? = null, val searching: Boolean = true, val savingMatch: VideoMatch? = null,
    val error: Int? = null, val saved: Boolean = false
) {
    val saving get() = savingMatch != null
}

internal class VideoIdentificationViewModel(app: Application, private val handle: SavedStateHandle) :
    AndroidViewModel(app) {
    private val repository = VideoIdentificationRepository(app)
    private val current = MutableStateFlow(IdentificationState())
    val state = current.asStateFlow()
    private var video: Video? = null
    private var search: Job? = null

    init {
        viewModelScope.launch {
            try {
                val (source, suggestion) = repository.source(checkNotNull(handle.get<Long>("videoId")))
                video = source
                current.update { it.copy(file = source.libraryFileName()) }
                find(handle.get<String>("query") ?: suggestion)
                // A slow network sidecar must not delay the online results.
                val nfo = repository.sidecar(source)
                current.update { it.copy(sidecar = nfo) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (video == null) current.update { it.copy(searching = false, error = R.string.error) }
            }
        }
    }

    fun find(text: String) {
        val source = video ?: return
        if (current.value.saving) return
        val query = text.trim()
        handle["query"] = query
        search?.cancel()
        current.update { it.copy(query = query, searching = true, matches = emptyList(), error = null) }
        search = viewModelScope.launch {
            try {
                if (!NetworkState.isNetworkConnected(getApplication())) {
                    current.update { it.copy(searching = false, error = R.string.scrap_no_network) }
                } else {
                    val results = if (query.isBlank()) emptyList() else repository.find(source, query)
                    current.update { it.copy(searching = false, matches = results) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.update { it.copy(searching = false, error = R.string.unmatched_lookup_failed) }
            }
        }
    }

    fun save(match: VideoMatch) {
        val source = video ?: return
        val state = current.value
        if (state.saving || state.saved || (match != state.sidecar && match !in state.matches)) return
        current.update { it.copy(savingMatch = match, error = null) }
        viewModelScope.launch {
            try {
                repository.apply(source, match)
                current.update { it.copy(saved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.update { it.copy(savingMatch = null, error = R.string.error) }
            }
        }
    }
}
