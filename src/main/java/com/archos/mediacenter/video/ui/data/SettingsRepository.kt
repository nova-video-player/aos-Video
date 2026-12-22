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
import com.archos.environment.ArchosFeatures
import com.archos.mediacenter.video.leanback.channels.WatchNextManager
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.utils.LibraryPreferences
import com.archos.mediacenter.video.utils.PlaybackPreferences
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** Only controls with a modern editor belong here. Their metadata lives in preferences_video.xml. */
internal enum class SettingsToggle(val key: String) {
    SMART_RECENTS(PREF_SMART_RECENTLY_ROWS),
    LAST_PLAYED(PREF_SHOW_LAST_PLAYED),
    LAST_ADDED(PREF_SHOW_LAST_ADDED),
    SEPARATE_ANIMATIONS(PREF_SEPARATE_ANIME),
    HIDE_WATCHED(LibraryPreferences.KEY_HIDE_WATCHED),
    IGNORE_ARTICLES(LibraryPreferences.KEY_SORT_IGNORE_ARTICLES),
    WATCH_NEXT(WatchNextManager.KEY_ENABLE_WATCH_NEXT),
    PROJECTOR("player_projector_mode_key"),
    AUTO_3D(Classic.KEY_ACTIVATE_3D_SWITCH),
    SOFTWARE(Classic.KEY_FORCE_SW),
    THIRD_PARTY("allow_3rd_party_player")
}

internal data class SettingsState(
    val enabled: Set<SettingsToggle>,
    val values: Map<SettingsChoice, String>,
    val isTv: Boolean,
    val advanced: Boolean,
    val filmAvailable: Boolean,
    val supportsWatchNext: Boolean,
    val definitions: SettingsDefinitions,
    val disabledKeys: Set<String>
)

/** Classic and modern settings edit the same preferences. LibraryChangeObserver and
 * rememberNovaColors already handle invalidation, including changes made outside this screen. */
internal class SettingsRepository(context: Context) {
    private val app = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val definitions = SettingsDefinitions(app.resources)
    private val advancedClicks = PlaybackPreferences.AdvancedClicks()
    private val isTv = ArchosFeatures.isAndroidTV(app)
    private val supportsWatchNext = WatchNextManager.isSupported(app)

    fun snapshot() = SettingsState(
        enabled = SettingsToggle.entries.filterTo(mutableSetOf()) { definitions.checked(it.key, prefs) },
        values = SettingsChoice.entries.associateWith(::readValue),
        isTv = isTv,
        advanced = prefs.getBoolean(Classic.KEY_ADVANCED_VIDEO_ENABLED, false),
        filmAvailable = PlaybackPreferences.allowFilmMode(prefs),
        supportsWatchNext = supportsWatchNext,
        definitions = definitions,
        disabledKeys = definitions.disabledKeys(prefs)
    )

    private fun readValue(choice: SettingsChoice): String {
        val key = choice.key
        val fallback = definitions[key].defaultValue ?: "0"
        val stored = prefs.getString(key, null)
        return when (choice) {
            SettingsChoice.DOLBY_VISION -> stored ?: Classic.getDolbyVisionModeValue(
                prefs.getBoolean(Classic.KEY_DISABLE_DOLBY_VISION, false))
            SettingsChoice.PALETTE -> stored?.takeIf { value -> NovaThemePreset.entries.any { it.key == value } } ?: fallback
            else -> stored ?: fallback
        }
    }

    val changes = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in definitions || key == Classic.KEY_ADVANCED_VIDEO_ENABLED) {
                trySend(snapshot())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(snapshot())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    fun setEnabled(toggle: SettingsToggle, enabled: Boolean) {
        if (!definitions.isEnabled(toggle.key, prefs)) return
        when (toggle) {
            SettingsToggle.WATCH_NEXT -> {
                if (supportsWatchNext) WatchNextManager.setEnabled(app, enabled)
            }
            SettingsToggle.SOFTWARE -> {
                if (!prefs.getBoolean(Classic.KEY_ADVANCED_VIDEO_ENABLED, false) && !advancedClicks.onClick(prefs)) {
                    prefs.edit { putBoolean(toggle.key, enabled) }
                }
            }
            SettingsToggle.HIDE_WATCHED -> LibraryPreferences.setHideWatched(prefs, enabled)
            else -> prefs.edit { putBoolean(toggle.key, enabled) }
        }
    }

    fun select(choice: SettingsChoice, value: String) {
        val state = snapshot()
        if (choice.key in state.disabledKeys) return
        if (choice == SettingsChoice.VIDEO_DECODER && !state.advanced) return
        if (choice.numeric) {
            if (!state.advanced || value.toIntOrNull() == null || value.any { !it.isDigit() }) return
        } else if (state.options(app, choice).none { it.value == value && it.disabledReason == null }) return
        prefs.edit { putString(choice.key, value) }
    }

    fun leaveAdvanced() = PlaybackPreferences.leaveAdvanced(prefs)
}
