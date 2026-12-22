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

import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.utils.LibraryPreferences
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge

internal const val PREF_SHOW_LAST_ADDED = LibraryPreferences.KEY_SHOW_LAST_ADDED_ROW
internal const val PREF_SHOW_LAST_PLAYED = LibraryPreferences.KEY_SHOW_LAST_PLAYED_ROW
internal const val PREF_SHOW_WATCHING_UP_NEXT = LibraryPreferences.KEY_SHOW_WATCHING_UP_NEXT_ROW
internal const val PREF_SEPARATE_ANIME = LibraryPreferences.KEY_SEPARATE_ANIME_MOVIE_SHOW
internal const val PREF_SMART_RECENTLY_ROWS = LibraryPreferences.KEY_SMART_RECENTLY_ROWS

/** One subscription covers Home and every library. Coalesce scanner bursts and manual refreshes. */
internal class LibraryChangeObserver(private val appContext: Context) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    @Suppress("OPT_IN_USAGE")
    fun changes(refreshTriggers: Flow<Unit>): Flow<Unit> {
        val changeEvents = callbackFlow {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    // Drop intermediate writes before they cancel Home queries and invalidate
                    // the panes. Initial loads, preferences and explicit refreshes stay live.
                    if (!LoaderUtils.isCategoryRowsDeferralActive()) trySend(Unit)
                }
            }
            val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == PREF_SHOW_LAST_ADDED ||
                    key == PREF_SHOW_LAST_PLAYED ||
                    key == PREF_SHOW_WATCHING_UP_NEXT ||
                    key == PREF_SEPARATE_ANIME ||
                    key == LibraryPreferences.KEY_HIDE_WATCHED ||
                    key == LibraryPreferences.KEY_SORT_IGNORE_ARTICLES ||
                    key == PREF_SMART_RECENTLY_ROWS
                ) {
                    trySend(Unit)
                }
            }
            appContext.contentResolver.registerContentObserver(
                VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            // MediaLib signals the end of a scan, initial import or bulk scrape on the
            // parent URI. Observe that exact URI without subscribing to unrelated tables.
            appContext.contentResolver.registerContentObserver(VideoStore.ALL_CONTENT_URI, false, observer)
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
            trySend(Unit)

            awaitClose {
                appContext.contentResolver.unregisterContentObserver(observer)
                prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
            }
        }

        return flow {
            var initial = true
            val updates = merge(changeEvents, refreshTriggers).conflate()
            emitAll(updates.debounce {
                val window = if (initial) 0L else 250L
                initial = false
                window
            })
        }
    }
}
