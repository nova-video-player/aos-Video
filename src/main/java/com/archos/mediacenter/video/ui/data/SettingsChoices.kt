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
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.PREF_MODERN_UI_THEME
import com.archos.mediacenter.video.utils.AudioSettings
import com.archos.mediacenter.video.utils.PlaybackPreferences
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic

/** Only these string preferences can be written by the modern editor. */
internal enum class SettingsChoice(val key: String) {
    PALETTE(PREF_MODERN_UI_THEME),
    UI_LANGUAGE(Classic.KEY_UI_LANG),
    REFRESH(Classic.KEY_ACTIVATE_REFRESHRATE_SWITCH),
    DOLBY_VISION(Classic.KEY_DOLBY_VISION_MODE),
    ADAPTIVE_PLAYBACK(Classic.KEY_ADAPTIVE_PLAYBACK),
    VIDEO_DECODER(Classic.KEY_DEC_CHOICE),
    BUFFER(Classic.KEY_STREAM_BUFFER_SIZE),
    IFRAME(Classic.KEY_STREAM_MAX_IFRAME_SIZE),
    AUDIO_LANGUAGE(Classic.KEY_AUDIO_TRACK_FAV_LANG),
    AUDIO_SPEED(Classic.KEY_AUDIO_SPEED_MODE),
    PASSTHROUGH(AudioSettings.MODE),
    AUDIO_INTERFACE(Classic.KEY_AUDIO_INTERFACE_CHOICE),
    AUDIO_DECODER(Classic.KEY_AUDIO_DECODER_CHOICE),
    PARSER_SYNC(Classic.KEY_PARSER_SYNC_MODE),
    SUBTITLE_LANGUAGE(Classic.KEY_SUBTITLES_FAV_LANG),
    ENCODING("codepage"),
    FONT(Classic.KEY_SUBTITLE_DEFAULT_FONT),
    SCRAPER_LANGUAGE(Classic.KEY_SCRAPER_FAV_LANG);

    val advanced get() = numeric || this == VIDEO_DECODER || this == AUDIO_INTERFACE || this == PARSER_SYNC
    val numeric get() = this == BUFFER || this == IFRAME
}

internal data class SettingOption(
    val value: String,
    val label: String,
    val disabledReason: String? = null,
    val summary: String? = null
)

/** Both the picker and the write path use the same device-filtered choices. */
internal fun SettingsState.options(context: Context, choice: SettingsChoice): List<SettingOption> {
    if (choice.numeric) return emptyList()
    if (choice == SettingsChoice.UI_LANGUAGE) return definitions.languages(context, Classic.UI_LANGUAGES)
    if (choice == SettingsChoice.FONT) return fonts.choices
    if (choice == SettingsChoice.AUDIO_LANGUAGE || choice == SettingsChoice.SUBTITLE_LANGUAGE) {
        return definitions.languages(context)
    }
    if (choice == SettingsChoice.SCRAPER_LANGUAGE) return definitions.languages(context, Classic.TMDB_LANGUAGES)
    if (choice == SettingsChoice.REFRESH) {
        return PlaybackPreferences.REFRESH_MODES.filter { PlaybackPreferences.showRefreshMode(it, isTv) }.map { mode ->
            val title = definitions["refresh_rate_mode_$mode"].title
            val blocked = mode == Classic.REFRESH_RATE_FILM_50HZ && !filmAvailable
            SettingOption(mode, context.getString(title),
                if (blocked) context.getString(R.string.film_50hz_requires_audio_speed) else null)
        }
    }
    val spec = definitions[choice.key]
    val labels = context.resources.getStringArray(spec.labels)
    if (choice == SettingsChoice.ENCODING) labels[0] = PlaybackPreferences.defaultCodepageLabel(context)
    val values = context.resources.getStringArray(spec.values)
    return values.zip(labels) { value, label ->
        val summary = if (choice == SettingsChoice.ADAPTIVE_PLAYBACK)
            context.getString(Classic.adaptivePlaybackSummary(value)) else null
        SettingOption(value, label, summary = summary)
    }
        .filter { choice != SettingsChoice.PASSTHROUGH || audio.supports(it.value) }
}
