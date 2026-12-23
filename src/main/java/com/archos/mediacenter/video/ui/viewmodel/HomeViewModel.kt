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
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.ui.data.DuplicatesRepository
import com.archos.mediacenter.video.ui.data.HomeRepository
import com.archos.mediacenter.video.ui.data.LibraryChangeObserver
import com.archos.mediacenter.video.ui.data.LibrarySortPreferences
import com.archos.mediacenter.video.ui.data.MoviesRepository
import com.archos.mediacenter.video.ui.data.TvShowsRepository
import com.archos.mediacenter.video.ui.model.HomeUiState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = HomeRepository(application)
    private val refreshTriggers = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val films = MoviesRepository(application)
    private val series = TvShowsRepository(application)
    private val sorts = if (UiChoiceDialog.applicationIsInLeanbackMode(application)) {
        LibrarySortPreferences(application)
    } else null
    val movies = moviePane(viewModelScope, films, sorts)
    val tvShows = showPane(viewModelScope, series, sorts)
    val animes = animePane(viewModelScope, films, series, sorts)

    // The first event starts Home. Later subscriptions also invalidate data missed while stopped.
    private val revision = MutableStateFlow(0L)
    internal val libraryRevision: StateFlow<Long> = revision
    // Only the TV Files row subscribes. Do not contend with cold-start poster queries.
    internal val duplicateCount = libraryRevision.map { DuplicatesRepository(application).count() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private var started = false
    private val changes = LibraryChangeObserver(application).changes(refreshTriggers).onEach {
        if (started) {
            revision.value++
            movies.invalidate()
            tvShows.invalidate()
            animes.invalidate()
        }
        started = true
    }

    // Preserved across NavHost Home -> Details -> Back transitions and config changes
    var savedTvSectionName: String? = null
    var savedTvFocusedInContent: Boolean = false
    val savedTvItemIdBySection = LinkedHashMap<String, Long>()
    val savedTvIndexBySection = LinkedHashMap<String, Int>()

    val uiState: StateFlow<HomeUiState> = repository
        .observeHomeState(changes)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HomeUiState()
        )

    fun refresh() {
        refreshTriggers.tryEmit(Unit)
    }
}
