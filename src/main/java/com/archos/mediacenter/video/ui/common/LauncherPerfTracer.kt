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

import android.os.Debug
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import com.archos.mediacenter.video.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight startup & section-switch timing helper for low-end TV profiling.
 * Uses Android system Trace sections (visible in Perfetto/Systrace) and logs
 * first-frame / first-content milestones once per process launch.
 */
object LauncherPerfTracer {
    private const val TAG = "NovaPerf"
    private val loggedFirstContent = AtomicBoolean(false)
    @Volatile
    private var launchStartMs: Long = 0L

    // Set log.tag.NovaPerf to DEBUG before launch. Keep release builds silent by
    // default and never log titles, URIs or individual media identifiers.
    @Volatile
    internal var detailed = false
        private set

    fun markActivityCreate() {
        detailed = Log.isLoggable(TAG, Log.DEBUG)
        launchStartMs = SystemClock.elapsedRealtime()
        loggedFirstContent.set(false)
    }

    fun markFirstHomeContent(rowCount: Int, itemCount: Int) {
        if (loggedFirstContent.compareAndSet(false, true) && launchStartMs > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - launchStartMs
            Log.i(TAG, "firstHomeContent: ${elapsed}ms (rows=$rowCount, items=$itemCount)")
        }
    }

    /** Measures time from composing a selection, including any wait for D-pad input. */
    fun firstPosterFocusTimer(): () -> Unit {
        if (!BuildConfig.DEBUG && !detailed) return {}
        val start = SystemClock.elapsedRealtime()
        var pending = true
        return {
            if (pending) {
                pending = false
                Log.d(TAG, "firstPosterFocus: ${SystemClock.elapsedRealtime() - start}ms")
            }
        }
    }

    /** Process-wide ART deltas include concurrent image decoding and background work. */
    internal class GridLoad {
        private val start = SystemClock.elapsedRealtime()
        private val allocated = counter("art.gc.bytes-allocated")
        private val collections = counter("art.gc.gc-count")

        private fun counter(name: String) = Debug.getRuntimeStat(name)?.toLongOrNull() ?: 0L

        fun published(content: String, count: Int, cached: Boolean) {
            val elapsed = SystemClock.elapsedRealtime() - start
            val bytes = counter("art.gc.bytes-allocated") - allocated
            val gc = counter("art.gc.gc-count") - collections
            Log.i(TAG, "gridPublished $content ${elapsed}ms items=$count cached=$cached allocatedBytes=$bytes gc=$gc")
        }
    }

    /** Shared by cards in one submission, so recycled or superseded grids cannot win. */
    internal class FirstArtwork {
        private val start = SystemClock.elapsedRealtime()
        private var pending = true
        private var firstBind: Long? = null

        init {
            Log.i(TAG, "gridSubmitted")
        }

        fun bind(): Card? {
            if (!pending) return null
            if (firstBind == null) firstBind = elapsed()
            return Card()
        }

        private fun elapsed() = SystemClock.elapsedRealtime() - start

        // Track the same card from enqueue to draw. The first request to finish
        // may be offscreen or recycled before its image reaches a canvas.
        inner class Card {
            private var request: Long? = null
            private var ready: Long? = null
            private var source = "retained"

            fun enqueued() {
                request = elapsed()
            }

            fun loaded(dataSource: String) {
                ready = elapsed()
                source = dataSource
            }

            fun drawn() {
                if (!pending) return
                pending = false
                Log.i(TAG, "gridFirstArtwork ${elapsed()}ms after submission " +
                    "bind=$firstBind request=$request ready=$ready source=$source")
            }
        }
    }

    internal inline fun <T> trace(sectionName: String, block: () -> T): T {
        val log = detailed
        if (!BuildConfig.DEBUG && !log) return block()
        val start = if (log) SystemClock.elapsedRealtime() else 0L
        Trace.beginSection(sectionName)
        return try {
            block()
        } finally {
            Trace.endSection()
            if (log) Log.i(TAG, "$sectionName ${SystemClock.elapsedRealtime() - start}ms")
        }
    }
}
