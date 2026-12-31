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
package com.archos.mediacenter.video.ui.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.DOWNLOAD_LANGUAGES
import com.archos.mediacenter.video.ui.data.SettingDefinition
import com.archos.mediacenter.video.ui.data.SettingsDefinitions
import com.archos.mediacenter.video.ui.data.SettingsState
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.ui.data.SettingsChoice
import com.archos.mediacenter.video.utils.AboutPreferences
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences.Action as NetworkAction
import com.archos.mediacenter.video.utils.TraktPreferences.Action as TraktAction
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic

/** Shared section order and XML titles. Each interface owns layout and navigation. */
internal enum class SettingsSection(
    @DrawableRes val icon: Int,
    val root: String? = null,
    @StringRes private val heading: Int = 0
) {
    HOME(R.drawable.ic_settings_home, heading = R.string.tv_settings_home),
    APPEARANCE(R.drawable.ic_settings_appearance, heading = R.string.tv_settings_appearance),
    VIDEO(R.drawable.ic_settings_video, Classic.KEY_VIDEO_CATEGORY),
    AUDIO(R.drawable.ic_settings_audio, Classic.KEY_AUDIO_CATEGORY),
    SUBTITLES(R.drawable.ic_settings_subtitles, Classic.KEY_SUBTITLES_CATEGORY),
    METADATA(R.drawable.ic_settings_metadata, Classic.KEY_SCRAPER_CATEGORY, R.string.tv_settings_metadata),
    NETWORK(R.drawable.ic_settings_network, heading = R.string.tv_settings_network),
    TRAKT(R.drawable.ic_settings_trakt, Classic.KEY_TRAKT_CATEGORY),
    ABOUT(R.drawable.ic_settings_about, Classic.KEY_ABOUT_CATEGORY);

    @StringRes
    fun title(definitions: SettingsDefinitions) =
        if (heading != 0) heading else definitions[requireNotNull(root)].title
}

internal enum class SettingsDestination {
    SECTIONS, ITEMS, CHOICES, DOWNLOADS, LICENSES, NUMBER, BLOCKLIST, CREDENTIALS, OPENSUBTITLES, TRAKT_SIGN_IN,
    TORRENT_FOLDER, RESTORE, DIAGNOSTICS, CONFIRM
}

/** Stable XML keys double as focus bookmarks. */
internal sealed class SettingsRow(
    val id: String,
    @StringRes val title: Int,
    @StringRes val summary: Int = 0,
    @StringRes val group: Int = 0
) {
    // A destination describes what to open. TV renders it in the detail pane and a
    // compact layout can push the same destination onto its own navigation stack.
    val destination: SettingsDestination?
        get() = when (this) {
            is Choice -> if (choice.numeric) SettingsDestination.NUMBER else SettingsDestination.CHOICES
            is Account -> SettingsDestination.OPENSUBTITLES
            is Downloads -> SettingsDestination.DOWNLOADS
            is Licenses -> SettingsDestination.LICENSES
            is Network -> when (action) {
                NetworkAction.CREDENTIALS -> SettingsDestination.CREDENTIALS
                NetworkAction.BLOCKLIST -> SettingsDestination.BLOCKLIST
                NetworkAction.RESCAN -> SettingsDestination.CONFIRM
                NetworkAction.FOLDER -> SettingsDestination.TORRENT_FOLDER
            }
            is Metadata -> if (action == MetadataPreferences.Action.IMPORT_LIBRARY) SettingsDestination.RESTORE else SettingsDestination.CONFIRM
            is Trakt -> if (action == TraktAction.SIGN_IN) SettingsDestination.TRAKT_SIGN_IN else SettingsDestination.CONFIRM
            else -> null
        }

    class Toggle(val setting: SettingsToggle, spec: SettingDefinition, @StringRes group: Int) :
        SettingsRow(spec.key, spec.title, spec.summary, group)

    class Choice(val choice: SettingsChoice, spec: SettingDefinition) : SettingsRow(spec.key, spec.title, spec.summary)
    class Metadata(val action: MetadataPreferences.Action, spec: SettingDefinition) :
        SettingsRow(spec.key, spec.title, spec.summary)
    class Network(val action: NetworkAction, spec: SettingDefinition, @StringRes group: Int) :
        SettingsRow(spec.key, spec.title, spec.summary, group)
    class Trakt(val action: TraktAction, spec: SettingDefinition) :
        SettingsRow(spec.key, spec.title, spec.summary)
    class Version(spec: SettingDefinition) : SettingsRow(spec.key, spec.title, spec.summary)
    class Credit(spec: SettingDefinition, @DrawableRes val logo: Int, val provider: String) :
        SettingsRow(spec.key, spec.title)
    class Licenses(spec: SettingDefinition) : SettingsRow(spec.key, spec.title)
    object Sponsor : SettingsRow("sponsor", R.string.sponsor)
    class Downloads(spec: SettingDefinition) : SettingsRow(spec.key, spec.title, spec.summary)
    class Account(spec: SettingDefinition) : SettingsRow(spec.key, spec.title, spec.summary)
    class FontsFolder(spec: SettingDefinition) : SettingsRow(spec.key, spec.title, spec.summary)
    class LeaveAdvanced(spec: SettingDefinition) : SettingsRow(spec.key, spec.title, spec.summary)
}

internal fun SettingsSection.rows(state: SettingsState): List<SettingsRow> = buildList {
    val definitions = state.definitions
    fun toggle(setting: SettingsToggle, @StringRes group: Int = 0) {
        add(SettingsRow.Toggle(setting, definitions[setting.key], group))
    }
    fun choice(choice: SettingsChoice) {
        add(SettingsRow.Choice(choice, definitions[choice.key]))
    }
    fun network(action: NetworkAction, category: String? = null) {
        add(SettingsRow.Network(action, definitions[action.key], category?.let { definitions[it].title } ?: 0))
    }

    when (this@rows) {
        SettingsSection.HOME -> {
            toggle(SettingsToggle.SMART_RECENTS, R.string.tv_settings_nova_home)
            toggle(SettingsToggle.LAST_PLAYED)
            toggle(SettingsToggle.LAST_ADDED)
            toggle(SettingsToggle.SEPARATE_ANIMATIONS, R.string.goto_start)
            toggle(SettingsToggle.HIDE_WATCHED)
            toggle(SettingsToggle.IGNORE_ARTICLES)
            if (state.supportsWatchNext) toggle(SettingsToggle.WATCH_NEXT, R.string.tv_settings_launcher)
        }
        SettingsSection.APPEARANCE -> {
            choice(SettingsChoice.PALETTE)
            choice(SettingsChoice.UI_LANGUAGE)
        }
        SettingsSection.VIDEO -> {
            choice(SettingsChoice.REFRESH)
            choice(SettingsChoice.DOLBY_VISION)
            choice(SettingsChoice.ADAPTIVE_PLAYBACK)
            toggle(SettingsToggle.PROJECTOR)
            if (state.isTv) toggle(SettingsToggle.AUTO_3D)
            if (state.advanced) {
                choice(SettingsChoice.VIDEO_DECODER)
                choice(SettingsChoice.BUFFER)
                choice(SettingsChoice.IFRAME)
            } else {
                toggle(SettingsToggle.SOFTWARE)
            }
            toggle(SettingsToggle.THIRD_PARTY)
            if (state.advanced) add(SettingsRow.LeaveAdvanced(definitions[Classic.KEY_ADVANCED_VIDEO_QUIT]))
        }
        SettingsSection.AUDIO -> {
            choice(SettingsChoice.AUDIO_LANGUAGE)
            toggle(SettingsToggle.ORIGINAL_AUDIO)
            choice(SettingsChoice.AUDIO_SPEED)
            toggle(SettingsToggle.DYNAMIC_DELAY)
            choice(SettingsChoice.PASSTHROUGH)
            toggle(SettingsToggle.FORCE_PASSTHROUGH)
            toggle(SettingsToggle.SPATIAL)
            if (state.isTv) toggle(SettingsToggle.DOWNMIX_TV)
            else if (android.os.Build.VERSION.SDK_INT >= 24) toggle(SettingsToggle.DISABLE_DOWNMIX)
            if (state.advanced) choice(SettingsChoice.AUDIO_INTERFACE)
            choice(SettingsChoice.AUDIO_DECODER)
            if (state.advanced) choice(SettingsChoice.PARSER_SYNC)
        }
        SettingsSection.SUBTITLES -> {
            toggle(SettingsToggle.HIDE_SUBTITLES)
            choice(SettingsChoice.SUBTITLE_LANGUAGE)
            toggle(SettingsToggle.FULL_SUBTITLES)
            add(SettingsRow.Account(definitions[Classic.KEY_SUBTITILES_CREDENTIALS]))
            add(SettingsRow.Downloads(definitions[DOWNLOAD_LANGUAGES]))
            choice(SettingsChoice.ENCODING)
            toggle(SettingsToggle.SUBTITLE_MARGINS)
            add(SettingsRow.FontsFolder(definitions[Classic.KEY_SUBTITLE_FONTS_FOLDER_URI]))
            choice(SettingsChoice.FONT)
        }
        SettingsSection.METADATA -> {
            choice(SettingsChoice.SCRAPER_LANGUAGE)
            toggle(SettingsToggle.AUTO_SCRAPE)
            toggle(SettingsToggle.REUSE_METADATA)
            if (MetadataPreferences.showAdult(state.advanced)) toggle(SettingsToggle.ADULT_SCRAPE)
            toggle(SettingsToggle.PARSE_NFO)
            toggle(SettingsToggle.EXPORT_NFO)
            for (action in MetadataPreferences.Action.entries) {
                if (action.visible(state.advanced)) add(SettingsRow.Metadata(action, definitions[action.keyRes]))
            }
        }
        SettingsSection.NETWORK -> {
            network(NetworkAction.CREDENTIALS, Classic.KEY_NETSHARE_CATEGORY)
            toggle(SettingsToggle.NETWORK_BOOKMARKS)
            toggle(SettingsToggle.REMOTE_THUMBS)
            toggle(SettingsToggle.PREFER_VPN)
            toggle(SettingsToggle.MOBILE_VPN)
            toggle(SettingsToggle.SMBJ)
            toggle(SettingsToggle.SMB2)
            toggle(SettingsToggle.SMB_RESOLVER)
            for (setting in listOf(SettingsToggle.DISABLE_TCP, SettingsToggle.DISABLE_UDP, SettingsToggle.DISABLE_MDNS)) {
                if (NetworkPreferences.visible(setting.key, state.advanced)) toggle(setting)
            }
            toggle(SettingsToggle.SSHJ)
            network(NetworkAction.RESCAN, Classic.KEY_STORAGE_CATEGORY)
            toggle(SettingsToggle.ALL_FILES)
            network(NetworkAction.FOLDER, Classic.KEY_TORRENT_CATEGORY)
            network(NetworkAction.BLOCKLIST)
        }
        SettingsSection.TRAKT -> {
            fun action(item: TraktAction) = add(SettingsRow.Trakt(item, definitions[item.key]))
            if (state.trakt.canSignIn) action(TraktAction.SIGN_IN)
            toggle(SettingsToggle.TRAKT_LIVE)
            toggle(SettingsToggle.TRAKT_RESUME)
            action(TraktAction.PUSH)
            action(TraktAction.PULL)
            action(TraktAction.SIGN_OUT)
        }
        SettingsSection.ABOUT -> {
            add(SettingsRow.Version(definitions[AboutPreferences.VERSION_ROW]))
            if (state.sponsorship.canEnable(state.advanced)) toggle(SettingsToggle.SPONSOR)
            if (state.sponsorship.showLink(SettingsToggle.SPONSOR in state.enabled)) add(SettingsRow.Sponsor)
            add(SettingsRow.Credit(definitions[Classic.KEY_VIDEO_OS], R.drawable.os_banner, "OpenSubtitles"))
            add(SettingsRow.Credit(definitions[Classic.KEY_TMDB], R.drawable.tmdb_banner, "TMDB"))
            add(SettingsRow.Credit(definitions[Classic.KEY_TRAKT], R.drawable.trakt_banner, "Trakt"))
            add(SettingsRow.Licenses(definitions[Classic.KEY_LICENCES]))
        }
    }
}
