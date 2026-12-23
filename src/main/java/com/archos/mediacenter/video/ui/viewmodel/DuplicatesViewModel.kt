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
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.asStateFlow

internal data class DuplicatesState(
    val groups: List<DuplicateGroup> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    val revision: Long = -1L
)

internal data class CleanupReview(
    val group: DuplicateGroup,
    val copies: List<CheckedCopy> = emptyList(),
    val advice: Map<Long, CopyAdvice> = emptyMap(),
    val selected: Set<Long> = emptySet(),
    val deleting: Boolean = false
) {
    val ready get() = copies.size == group.files.size && advice.isNotEmpty()
    val canDelete get() = ready && !deleting && selected.all { advice.getValue(it).decision != CleanupDecision.UNDECIDED } &&
        DuplicateCleanupAdvisor.canDelete(copies.map { it.analysis }, selected)
    val bytes get() = copies.filter { it.file.id in selected }.sumOf { it.analysis.size }

    fun rank(settings: RetentionSettings): CleanupReview {
        val actions = DuplicateCleanupAdvisor.suggest(copies.map { it.analysis }, settings)
        // An early result can explain a problem, but a later copy may change the ranking.
        val suggested = if (copies.size == group.files.size)
            actions.filterValues { it.decision == CleanupDecision.REMOVE }.keys else emptySet()
        return copy(advice = actions, selected = suggested)
    }

    fun toggle(id: Long): CleanupReview {
        val action = advice[id] ?: return this
        if (!ready || deleting || action.decision == CleanupDecision.UNDECIDED) return this
        val next = if (id in selected) selected - id else selected + id
        return if (next.isEmpty() || DuplicateCleanupAdvisor.canDelete(copies.map { it.analysis }, next))
            copy(selected = next) else this
    }
}

/** Cache measurements and manual choices only for this browser session and library revision. */
internal class CleanupSession {
    private val cache = MutableStateFlow<Map<String, CleanupReview>>(emptyMap())
    val reviews = cache.asStateFlow()

    fun put(review: CleanupReview) {
        val key = review.group.key
        val entries = cache.value - key
        val retained = if (entries.size >= 64) entries - entries.keys.first() else entries
        cache.value = retained + (key to review)
    }

    fun rerank(settings: RetentionSettings) {
        cache.value = cache.value.mapValues { (_, review) -> review.rank(settings) }
    }

    fun forget(key: String) {
        cache.value = cache.value - key
    }

    fun invalidate() {
        cache.value = cache.value.filterValues { it.deleting }
    }
}

internal class DuplicatesViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = DuplicatesRepository(app)
    private val current = MutableStateFlow(DuplicatesState())
    val state = current.asStateFlow()
    private var loadedRevision = -1L
    private val analysis = DuplicateAnalysisRepository(app)
    private val policy = MutableStateFlow(analysis.settings)
    val settings = policy.asStateFlow()
    private val session = CleanupSession()
    val reviews = session.reviews
    private val probeSlots = Semaphore(2)

    fun configure(value: RetentionSettings) {
        if (value == policy.value || value.tiers.isEmpty() || reviews.value.values.any { it.deleting }) return
        analysis.settings = value
        policy.value = value
        session.rerank(value)
    }

    // Owned by the focused group's LaunchedEffect. Changing titles cancels the loop,
    // leaving any completed measurements available for the next visit.
    suspend fun analyze(group: DuplicateGroup, revision: Long) {
        if (current.value.revision != revision) return
        val cached = reviews.value[group.key]?.takeIf { it.group == group }
        if (cached?.ready == true) return
        val measured = cached?.copies.orEmpty().toMutableList()
        for (file in group.files.drop(measured.size)) {
            currentCoroutineContext().ensureActive()
            // Native probes can block past cancellation. Limit outstanding calls, time out
            // the await independently, and never publish a late answer into a newer review.
            val partial = AtomicReference<CheckedCopy>()
            val probe = viewModelScope.async {
                probeSlots.withPermit { analysis.analyze(group.key, file, partial::set) }
            }
            measured += try {
                val result = withTimeoutOrNull(12_000) { probe.await() }
                when {
                    result?.analysis?.problem == CleanupReason.UNREACHABLE -> partial.get() ?: result
                    result != null -> result
                    else -> partial.get() ?: CheckedCopy(file,
                        CopyAnalysis(file.id, 0, writable = false, problem = CleanupReason.UNREACHABLE))
                }
            } finally {
                probe.cancel()
            }
            currentCoroutineContext().ensureActive()
            if (current.value.revision != revision) return
            session.put(CleanupReview(group, measured.toList()).rank(policy.value))
        }
    }

    fun retry(review: CleanupReview) {
        if (review.ready && !review.deleting && reviews.value[review.group.key] === review)
            session.forget(review.group.key)
    }

    fun toggle(review: CleanupReview, id: Long): Boolean {
        if (reviews.value[review.group.key] !== review) return false
        val next = review.toggle(id)
        if (next === review) return false
        session.put(next)
        return true
    }

    suspend fun delete(confirmed: CleanupReview, awaitSystemDelete: suspend () -> Boolean): Boolean {
        val key = confirmed.group.key
        if (reviews.value[key] !== confirmed || groupKey != key || !confirmed.canDelete) return false
        session.put(confirmed.copy(deleting = true))
        return try {
            analysis.delete(key, confirmed.copies, confirmed.selected, awaitSystemDelete) == confirmed.selected.size
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            loadedRevision = -1L
            session.forget(key)
        }
    }

    // Keep the title and exact source across Details. If deletion dissolves a group,
    // the browser falls back to the nearest remaining title instead of another file.
    var groupKey: String?
        get() = saved["group"]
        set(value) { saved["group"] = value }
    var fileId: Long?
        get() = saved["file"]
        set(value) { saved["file"] = value }
    var index = 0

    suspend fun refresh(revision: Long) {
        if (loadedRevision == revision || reviews.value.values.any { it.deleting }) return
        try {
            current.value = current.value.copy(loading = true, failed = false)
            val groups = repository.load()
            if (reviews.value.values.any { it.deleting }) return
            session.invalidate()
            current.value = DuplicatesState(groups, loading = false, revision = revision)
            loadedRevision = revision
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            current.value = DuplicatesState(loading = false, failed = true)
        }
    }
}
