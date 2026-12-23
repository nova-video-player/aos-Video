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
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.player.PrivateMode
import com.archos.mediacenter.video.ui.data.LibrarySearchRepository
import com.archos.mediacenter.video.ui.data.SearchResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray

internal data class LibrarySearchState(
    val query: String = "",
    val results: SearchResults = SearchResults(),
    val loading: Boolean = false,
    val failed: Boolean = false
)

internal class LibrarySearchViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = LibrarySearchRepository(app)
    private var revision = -1L
    private var pending: Job? = null
    private val current = MutableStateFlow(LibrarySearchState())
    val state = current.asStateFlow()
    private val prefs = app.getSharedPreferences("library_search", Context.MODE_PRIVATE)
    private val recent = MutableStateFlow(readHistory())
    val history = recent.asStateFlow()

    fun refresh(value: Long) {
        if (value == revision) return
        revision = value
        recent.value = readHistory()
        search(current.value.query, immediate = true)
    }

    fun search(query: String, immediate: Boolean = false) {
        pending?.cancel()
        if (query.isBlank()) {
            current.value = LibrarySearchState(query)
            return
        }
        // Keep the previous preview in place while the user is still composing a word.
        current.value = LibrarySearchState(query, results = current.value.results, loading = true)
        pending = viewModelScope.launch {
            if (!immediate) delay(250)
            current.value = try {
                LibrarySearchState(query, repository.search(query, revision))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                LibrarySearchState(query, failed = true)
            }
        }
    }

    fun submit(query: String) {
        val state = current.value
        if (query != state.query || state.loading || state.failed) search(query, immediate = true)
        record(query)
    }

    // Only explicit submissions and opened results enter history. Never persist typed prefixes.
    fun record(text: String) {
        val query = text.trim()
        if (query.isEmpty() || PrivateMode.isActive()) return
        saveHistory((listOf(query) + recent.value.filterNot { it.equals(query, true) }).take(10))
    }

    fun forget(query: String?) {
        saveHistory(if (query == null) emptyList() else recent.value - query)
    }

    private fun readHistory(): List<String> {
        if (PrivateMode.isActive()) return emptyList()
        return runCatching {
            val values = JSONArray(prefs.getString("recent", "[]"))
            List(values.length()) { values.getString(it) }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(values: List<String>) {
        if (PrivateMode.isActive()) return
        recent.value = values
        prefs.edit { putString("recent", JSONArray(values).toString()) }
    }
}
