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

    fun markActivityCreate() {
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
        if (!BuildConfig.DEBUG) return {}
        val start = SystemClock.elapsedRealtime()
        var pending = true
        return {
            if (pending) {
                pending = false
                Log.d(TAG, "firstPosterFocus: ${SystemClock.elapsedRealtime() - start}ms")
            }
        }
    }

    inline fun <T> trace(sectionName: String, block: () -> T): T {
        if (BuildConfig.DEBUG) {
            Trace.beginSection(sectionName)
        }
        return try {
            block()
        } finally {
            if (BuildConfig.DEBUG) {
                Trace.endSection()
            }
        }
    }
}
