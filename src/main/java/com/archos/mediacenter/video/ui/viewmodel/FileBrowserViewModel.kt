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
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.BrowserFile
import com.archos.mediacenter.video.ui.data.BrowserFolder
import com.archos.mediacenter.video.ui.data.FileAction
import com.archos.mediacenter.video.ui.data.FileBrowserActions
import com.archos.mediacenter.video.ui.data.FileBrowserRepository
import com.archos.mediacenter.video.ui.data.FileSort
import com.archos.mediacenter.video.ui.data.FolderOptions
import com.archos.mediacenter.video.ui.data.ListingFailure
import com.archos.mediacenter.video.ui.data.NetworkRootRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ExplorerState(
    val path: List<BrowserFolder>,
    val sort: FileSort,
    val grid: Boolean,
    val files: List<BrowserFile> = emptyList(),
    val loading: Boolean = true,
    val error: Int? = null,
    val options: FolderOptions? = null,
    val selection: Set<String>? = null,
    val working: Boolean = false,
    val failure: Boolean = false,
    val indexedRoots: Set<String> = emptySet()
) {
    val folder get() = path.last()
    val canRescan get() = !folder.local && folder.uri.toString().trimEnd('/') in indexedRoots
    val selecting get() = selection != null
    fun selectedFiles(): List<BrowserFile> = selection?.let { keys -> files.filter { it.key in keys } }.orEmpty()
    fun withFiles(next: List<BrowserFile>) = copy(files = next, loading = false, error = null,
        selection = selection?.intersect(next.mapTo(hashSetOf()) { it.key }))
}

internal class FileBrowserViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = FileBrowserRepository(app)
    private val actions = FileBrowserActions(app)
    private val current = MutableStateFlow(ExplorerState(emptyList(), repository.sort, repository.grid))
    val state = current.asStateFlow()
    private var listing: Job? = null
    private var options: Job? = null
    private var roots: Job? = null
    private var resumed = false

    // Keep only the nearest parents in memory. Persist small navigation bookmarks,
    // never directory contents, credentials or player objects in a saved-state bundle.
    private val parents = linkedMapOf<Uri, List<BrowserFile>>()
    private val bookmarks = mutableMapOf<Uri, String>()
    var anchor: String?
        get() = bookmarks[current.value.folder.uri] ?: saved.get<String>("anchor")
        set(value) {
            saved["anchor"] = value
            if (value != null) bookmarks[current.value.folder.uri] = value
        }

    fun start(root: BrowserFolder) {
        if (current.value.path.isNotEmpty()) return
        val uris = saved.get<ArrayList<Uri>>("path")
        val labels = saved.get<ArrayList<String>>("labels")
        val restored = if (uris != null && !uris.isEmpty() && uris.size == labels?.size)
            uris.mapIndexed { i, uri -> BrowserFolder(uri, labels[i]) } else listOf(root)
        current.update { it.copy(path = restored) }
        refresh()
    }

    fun resume() {
        reloadIndexedRoots()
        if (resumed && !current.value.working && listing?.isActive != true) refresh()
        resumed = true
    }

    // Shortcut management can change the index while we're away. Keep one snapshot
    // across directory changes so browsing never waits for a shortcut lookup.
    private fun reloadIndexedRoots() {
        if (current.value.folder.local) return
        roots?.cancel()
        roots = viewModelScope.launch {
            val paths = NetworkRootRepository(getApplication()).indexedRootPaths()
            current.update { it.copy(indexedRoots = paths) }
        }
    }

    fun enter(folder: BrowserFolder) {
        val state = current.value
        if (state.working || state.selecting) return
        if (state.files.size <= 3000) parents[state.folder.uri] = state.files
        if (parents.size > 3) parents.remove(parents.keys.first())
        val ancestor = state.path.indexOfFirst { it.uri == folder.uri }
        navigate(if (ancestor >= 0) state.path.take(ancestor + 1) else state.path + folder)
    }

    fun back(): Boolean {
        val state = current.value
        if (state.working) return true
        if (state.selecting) {
            select(null)
            return true
        }
        if (state.path.size <= 1) return false
        bookmarks.remove(state.folder.uri)
        navigate(state.path.dropLast(1))
        return true
    }

    private fun navigate(path: List<BrowserFolder>) {
        val folder = path.last()
        saved["path"] = ArrayList(path.map { it.uri })
        saved["labels"] = ArrayList(path.map { it.name })
        saved["anchor"] = bookmarks[folder.uri]
        current.update {
            ExplorerState(path, it.sort, it.grid, parents.remove(folder.uri).orEmpty(), indexedRoots = it.indexedRoots)
        }
        refresh()
    }

    fun sort(order: FileSort) {
        if (order == current.value.sort) return
        repository.sort = order
        parents.clear()
        current.update { it.copy(sort = order) }
        refresh()
    }

    fun toggleGrid() {
        repository.grid = !current.value.grid
        current.update { it.copy(grid = !it.grid) }
    }

    fun select(keys: Set<String>?) {
        current.update { it.copy(selection = keys) }
    }

    fun toggle(file: BrowserFile) {
        if (file.directory) return
        val keys = current.value.selection.orEmpty()
        select(if (file.key in keys) keys - file.key else keys + file.key)
    }

    fun refresh() {
        listing?.cancel()
        options?.cancel()
        current.update { it.copy(loading = true, error = null, options = null) }
        val state = current.value
        listing = viewModelScope.launch {
            try {
                repository.list(state.folder, state.sort) { files ->
                    current.update { it.withFiles(files) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, error = (e as? ListingFailure)?.messageId ?: R.string.error) }
            }
        }
    }

    fun loadOptions() {
        options?.cancel()
        val state = current.value
        options = viewModelScope.launch {
            try {
                val result = actions.options(state.folder, state.files.isNotEmpty())
                current.update { it.copy(options = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(options = FolderOptions(listOf(FileAction.REFRESH)), failure = true) }
            }
        }
    }

    fun dismissFailure() { current.update { it.copy(failure = false) } }

    fun change(action: FileAction, files: List<BrowserFile> = emptyList()) {
        val state = current.value
        if (state.working) return
        current.update { it.copy(working = true) }
        viewModelScope.launch {
            val failed = mutableSetOf<String>()
            try {
                if (files.isEmpty()) actions.changeFolder(state.folder, action)
                if (action == FileAction.INCLUDE) reloadIndexedRoots()
                for (file in files) {
                    try {
                        actions.apply(action, file)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed.add(file.key)
                    }
                }
                current.update { it.copy(selection = failed.takeIf { keys -> keys.isNotEmpty() }, failure = failed.isNotEmpty()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(failure = true) }
            } finally {
                current.update { it.copy(working = false) }
            }
            refresh()
        }
    }
}
