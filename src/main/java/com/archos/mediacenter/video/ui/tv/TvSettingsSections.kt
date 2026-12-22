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
package com.archos.mediacenter.video.ui.tv

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.SettingsState
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic

internal enum class SettingsSection(@StringRes val title: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tv_settings_home, R.drawable.ic_settings_home),
    APPEARANCE(R.string.tv_settings_appearance, R.drawable.ic_settings_appearance),
    VIDEO(R.string.preferences_category_video, R.drawable.ic_settings_video),
    AUDIO(R.string.info_audio, R.drawable.ic_settings_audio),
    SUBTITLES(R.string.category_languages, R.drawable.ic_settings_subtitles),
    METADATA(R.string.tv_settings_metadata, R.drawable.ic_settings_metadata),
    NETWORK(R.string.tv_settings_network, R.drawable.ic_settings_network),
    TRAKT(R.string.category_trakt, R.drawable.ic_settings_trakt),
    ABOUT(R.string.preferences_video_about, R.drawable.ic_settings_about)
}

/** A row keeps its focus identity when a switch changes its label. A null Classic
 * root opens the full menu, including language selection and advanced controls. */
internal sealed class SettingsRow(
    val id: String,
    @StringRes val title: Int,
    @StringRes val summary: Int = 0,
    @StringRes val group: Int = 0
) {
    class Toggle(
        val setting: SettingsToggle, @StringRes title: Int, @StringRes summary: Int, @StringRes group: Int = 0
    ) : SettingsRow(setting.key, title, summary, group)

    class Link(
        val root: String?, @StringRes title: Int, @StringRes summary: Int = 0, @StringRes group: Int = 0
    ) : SettingsRow(root ?: "classic", title, summary, group)

    data object Palette : SettingsRow("palette", R.string.tv_settings_palette)
}

internal fun SettingsSection.rows(state: SettingsState): List<SettingsRow> = buildList {
    fun link(root: String?, @StringRes title: Int, @StringRes summary: Int = 0) {
        val group = if (lastOrNull() is SettingsRow.Link) 0 else R.string.tv_settings_classic_group
        add(SettingsRow.Link(root, title, summary, group))
    }
    when (this@rows) {
        SettingsSection.HOME -> {
            val smart = SettingsToggle.SMART_RECENTS in state.enabled
            add(SettingsRow.Toggle(SettingsToggle.SMART_RECENTS, R.string.pref_smart_recently_rows_title,
                R.string.tv_settings_smart_hint, R.string.tv_settings_nova_home))
            add(SettingsRow.Toggle(SettingsToggle.LAST_PLAYED,
                if (smart) R.string.keep_watching else R.string.recently_played, R.string.tv_settings_played_hint))
            add(SettingsRow.Toggle(SettingsToggle.LAST_ADDED,
                if (smart) R.string.new_and_unwatched else R.string.recently_added,
                if (smart) R.string.tv_settings_unwatched_hint else R.string.tv_settings_added_hint))
            add(SettingsRow.Toggle(SettingsToggle.SEPARATE_ANIMATIONS, R.string.tv_settings_animations,
                R.string.tv_settings_animations_hint, R.string.tv_settings_library))
            add(SettingsRow.Toggle(SettingsToggle.HIDE_WATCHED,
                R.string.hide_watched_videos, R.string.hide_watched_videos_summary))
            add(SettingsRow.Toggle(SettingsToggle.IGNORE_ARTICLES,
                R.string.preferences_sort_ignore_articles_title, R.string.preferences_sort_ignore_articles_summary))
            if (state.supportsWatchNext) {
                add(SettingsRow.Toggle(SettingsToggle.WATCH_NEXT, R.string.tv_settings_watch_next,
                    R.string.preferences_enable_watch_next_summary, R.string.tv_settings_launcher))
            }
            link(Classic.KEY_LEANBACK_UI_CATEGORY, R.string.preferences_leanback_user_interface,
                R.string.tv_settings_tv_hint)
        }
        SettingsSection.APPEARANCE -> {
            add(SettingsRow.Palette)
            link(Classic.KEY_USER_INTERFACE_CATEGORY, R.string.preferences_user_interface, R.string.tv_settings_interface_hint)
            link(null, R.string.tv_settings_classic, R.string.tv_settings_classic_hint)
        }
        SettingsSection.VIDEO -> link(Classic.KEY_VIDEO_CATEGORY, title, R.string.tv_settings_video_hint)
        SettingsSection.AUDIO -> link(Classic.KEY_AUDIO_CATEGORY, title, R.string.tv_settings_audio_hint)
        SettingsSection.SUBTITLES -> link(Classic.KEY_SUBTITLES_CATEGORY, title, R.string.tv_settings_subtitles_hint)
        SettingsSection.METADATA -> link(Classic.KEY_SCRAPER_CATEGORY, R.string.scraper_settigns, R.string.tv_settings_metadata_hint)
        SettingsSection.NETWORK -> {
            link(Classic.KEY_NETSHARE_CATEGORY, R.string.preferences_network_shares)
            link(Classic.KEY_STORAGE_CATEGORY, R.string.storage)
            link(Classic.KEY_TORRENT_CATEGORY, R.string.torrent_category)
        }
        SettingsSection.TRAKT -> link(Classic.KEY_TRAKT_CATEGORY, title, R.string.tv_settings_trakt_hint)
        SettingsSection.ABOUT -> {
            link(Classic.KEY_ABOUT_CATEGORY, title, R.string.tv_settings_about_hint)
            link(null, R.string.tv_settings_classic, R.string.tv_settings_classic_hint)
        }
    }
}
