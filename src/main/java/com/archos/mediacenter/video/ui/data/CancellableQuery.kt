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
package com.archos.mediacenter.video.ui.data

import android.content.ContentResolver
import android.database.Cursor
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.Log
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediaprovider.video.VideoStore
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Runs on the repository's IO dispatcher. Install the listener before entering the
 * blocking provider call. If cancellation wins during handoff, the caller never
 * reaches Cursor.use and the continuation owns the returned cursor instead.
 */
internal suspend fun cancellableCursor(read: (CancellationSignal) -> Cursor?): Cursor? =
    suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        if (!continuation.isActive) return@suspendCancellableCoroutine
        val cursor = try {
            read(signal)
        } catch (e: OperationCanceledException) {
            continuation.resumeWithException(CancellationException("Provider query cancelled").apply { initCause(e) })
            return@suspendCancellableCoroutine
        } catch (e: Exception) {
            continuation.resumeWithException(e)
            return@suspendCancellableCoroutine
        }
        continuation.resume(cursor) { _, value, _ -> value?.close() }
    }

internal suspend fun ContentResolver.queryRaw(sql: String, args: Array<String>? = null): Cursor? =
    cancellableCursor { signal ->
        LauncherPerfTracer.trace("Nova.query.raw") {
            query(VideoStore.RAW_QUERY, null, sql, args, null, signal)
        }
    }

internal suspend fun ContentResolver.querySpec(spec: VideoQuerySpec): Cursor? =
    cancellableCursor { signal ->
        LauncherPerfTracer.trace("Nova.query.view") {
            query(spec.buildUri(), spec.projection, spec.selection, spec.selectionArgs, spec.sortOrder, signal)
        }
    }

// Only optional reads may recover from provider failures. A cancelled read must
// never trigger a second query through the view.
internal suspend inline fun queryOrNull(read: () -> Cursor?): Cursor? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    currentCoroutineContext().ensureActive()
    Log.w("NovaQuery", "Optional query failed (${e.javaClass.simpleName})")
    null
}
