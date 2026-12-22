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
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.leanback.channels.WatchNextManager
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.ui.theme.PREF_MODERN_UI_THEME
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.video.LoaderUtils
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

internal enum class SettingsToggle(val key: String, val default: Boolean) {
    SMART_RECENTS(PREF_SMART_RECENTLY_ROWS, false),
    LAST_PLAYED(PREF_SHOW_LAST_PLAYED, VideoPreferencesCommon.SHOW_LAST_PLAYED_ROW_DEFAULT),
    LAST_ADDED(PREF_SHOW_LAST_ADDED, VideoPreferencesCommon.SHOW_LAST_ADDED_ROW_DEFAULT),
    SEPARATE_ANIMATIONS(PREF_SEPARATE_ANIME, VideoPreferencesCommon.SEPARATE_ANIME_MOVIE_SHOW_DEFAULT),
    HIDE_WATCHED(VideoPreferencesCommon.KEY_HIDE_WATCHED, false),
    IGNORE_ARTICLES(VideoPreferencesCommon.KEY_SORT_IGNORE_ARTICLES, VideoPreferencesCommon.SORT_IGNORE_ARTICLES_DEFAULT),
    WATCH_NEXT(WatchNextManager.KEY_ENABLE_WATCH_NEXT, WatchNextManager.ENABLE_WATCH_NEXT_DEFAULT)
}

internal data class SettingsState(
    val enabled: Set<SettingsToggle>,
    val palette: NovaThemePreset,
    val supportsWatchNext: Boolean
)

/** Classic and modern settings edit the same preferences. LibraryChangeObserver and
 * rememberNovaColors already handle invalidation, including changes made outside this screen. */
internal class SettingsRepository(context: Context) {
    private val app = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val supportsWatchNext = WatchNextManager.isSupported(app)

    fun snapshot() = SettingsState(
        enabled = SettingsToggle.entries.filterTo(mutableSetOf()) { prefs.getBoolean(it.key, it.default) },
        palette = NovaThemePreset.fromKey(prefs.getString(PREF_MODERN_UI_THEME, null)),
        supportsWatchNext = supportsWatchNext
    )

    val changes = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == PREF_MODERN_UI_THEME || SettingsToggle.entries.any { it.key == key }) {
                trySend(snapshot())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(snapshot())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    fun setEnabled(toggle: SettingsToggle, enabled: Boolean) {
        when (toggle) {
            SettingsToggle.WATCH_NEXT -> {
                if (supportsWatchNext) WatchNextManager.setEnabled(app, enabled)
                return
            }
            SettingsToggle.HIDE_WATCHED -> LoaderUtils.mMustHideWatchedVideo = enabled
            else -> Unit
        }
        prefs.edit { putBoolean(toggle.key, enabled) }
    }

    fun selectPalette(palette: NovaThemePreset) {
        prefs.edit { putString(PREF_MODERN_UI_THEME, palette.key) }
    }
}
