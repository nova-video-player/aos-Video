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
import com.archos.mediacenter.video.ui.data.*
import java.text.Collator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MissingEntry(val key: String, val item: UnmatchedVideo?, val count: Int = 1)
internal data class MissingFilter(
    val sort: MissingSort, val group: MissingGroup = MissingGroup.ALL,
    val bucket: String? = null, val search: String = ""
) {
    val grouped get() = group != MissingGroup.ALL && bucket == null
}

internal data class NonScrapedState(
    val filter: MissingFilter, val grid: Boolean,
    val rows: List<MissingEntry> = emptyList(), val count: Int = 0,
    val selection: Set<Long>? = null, val loading: Boolean = true,
    val working: Boolean = false, val failed: Boolean = false
)

// Filters operate on the complete snapshot. The database supplies the localized name order
// and stable tie-breaks. A folder may contain several different files with the same title.
internal fun missingRows(
    source: List<UnmatchedVideo>, filter: MissingFilter, status: (Int) -> String
): List<MissingEntry> {
    fun group(row: UnmatchedVideo) = when (filter.group) {
        MissingGroup.FOLDER -> row.folder
        MissingGroup.SOURCE -> row.source
        MissingGroup.STATUS -> status(row.statusLabel)
        MissingGroup.ALL -> ""
    }
    val results = if (filter.search.isBlank() && filter.bucket == null) source else source.filter {
        (filter.bucket == null || group(it) == filter.bucket) &&
            (it.name.contains(filter.search, true) || it.folder.contains(filter.search, true))
    }
    if (filter.grouped) {
        val collator = Collator.getInstance()
        return results.groupingBy(::group).eachCount().map { MissingEntry(it.key, null, it.value) }
            .sortedWith { a, b -> collator.compare(a.key, b.key) }
    }
    val sorted = when (filter.sort) {
        MissingSort.NAME -> results
        MissingSort.REVERSE -> results.asReversed()
        MissingSort.ADDED -> results.sortedByDescending { it.added }
        MissingSort.DURATION -> results.sortedBy { it.video.durationMs.takeIf { ms -> ms > 0 } ?: Int.MAX_VALUE }
        MissingSort.SIZE -> results.sortedByDescending { it.video.size }
        MissingSort.FOLDER -> results.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.folder })
    }
    return sorted.map { MissingEntry(it.id.toString(), it) }
}

internal class NonScrapedViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = NonScrapedRepository(app)
    private val current = MutableStateFlow(NonScrapedState(MissingFilter(repository.sort), repository.grid))
    val state = current.asStateFlow()
    private var source = emptyList<UnmatchedVideo>()
    private var revision = -1L
    private var loading: Job? = null
    private var filtering: Job? = null
    private var requested = current.value.filter
    private var groupAnchor: String? = null
    var anchor: String?
        get() = saved["anchor"]
        set(value) { saved["anchor"] = value }
    var index = 0

    fun refresh(version: Long, force: Boolean = false) {
        if (current.value.working || (!force && revision == version)) return
        loading?.cancel()
        current.update { it.copy(loading = true, failed = false) }
        loading = viewModelScope.launch {
            try {
                source = repository.load()
                revision = version
                render(requested)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    private fun render(filter: MissingFilter) {
        requested = filter
        filtering?.cancel()
        val snapshot = source
        filtering = viewModelScope.launch {
            val rows = withContext(Dispatchers.Default) {
                val app = getApplication<Application>()
                missingRows(snapshot, filter, app::getString)
            }
            val old = current.value
            if (filter.grouped && old.filter.bucket != null) anchor = groupAnchor
            else if (old.filter.grouped != filter.grouped || filter.group != old.filter.group) anchor = null
            val selected = old.selection?.intersect(rows.mapNotNullTo(hashSetOf()) { it.item?.id })
            current.value = old.copy(filter = filter, rows = rows, count = rows.sumOf { it.count },
                selection = selected?.takeIf { rows.isNotEmpty() }, loading = false)
        }
    }

    fun sort(value: MissingSort) {
        if (value == requested.sort) return
        repository.sort = value
        render(requested.copy(sort = value))
    }

    fun group(value: MissingGroup) {
        if (requested.group == value && requested.bucket == null) return
        index = 0
        render(requested.copy(group = value, bucket = null))
    }

    fun enter(key: String) {
        groupAnchor = key
        index = 0
        render(requested.copy(bucket = key))
    }

    fun search(text: String) {
        index = 0
        render(requested.copy(search = text.trim()))
    }

    fun toggleGrid() {
        val next = !current.value.grid
        repository.grid = next
        current.update { it.copy(grid = next) }
    }

    fun select(ids: Set<Long>?) { current.update { it.copy(selection = ids) } }

    fun toggle(id: Long) {
        val ids = current.value.selection.orEmpty()
        select(if (id in ids) ids - id else ids + id)
    }

    fun back(): Boolean {
        when {
            current.value.working -> return true
            current.value.selection != null -> select(null)
            requested.search.isNotEmpty() -> search("")
            requested.bucket != null -> group(requested.group)
            requested.grouped -> group(MissingGroup.ALL)
            else -> return false
        }
        return true
    }

    fun change(rows: List<UnmatchedVideo>, action: FileAction, refreshHome: () -> Unit) {
        if (rows.isEmpty() || current.value.working) return
        current.update { it.copy(working = true) }
        viewModelScope.launch {
            try {
                repository.change(rows, action)
                current.update { it.copy(working = false, selection = null) }
                refreshHome()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.update { it.copy(working = false, failed = true) }
            }
        }
    }
}
