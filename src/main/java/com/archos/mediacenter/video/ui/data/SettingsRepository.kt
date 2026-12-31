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
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import com.archos.environment.ArchosFeatures
import com.archos.mediacenter.utils.ISO639codes
import com.archos.mediacenter.utils.trakt.Trakt
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.leanback.channels.WatchNextManager
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.utils.AboutPreferences
import com.archos.mediacenter.video.utils.AudioSettings
import com.archos.mediacenter.video.utils.FontsFolderSafPreference
import com.archos.mediacenter.video.utils.LibraryPreferences
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences
import com.archos.mediacenter.video.utils.OpenSubtitlesApiHelper
import com.archos.mediacenter.video.utils.PlaybackPreferences
import com.archos.mediacenter.video.utils.SubtitlePreferences
import com.archos.mediacenter.video.utils.TorrentBlocklist
import com.archos.mediacenter.video.utils.TraktPreferences
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import com.archos.mediascraper.AutoScrapeService
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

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
    THIRD_PARTY("allow_3rd_party_player"),
    ORIGINAL_AUDIO(Classic.KEY_PREFER_ORIGINAL_AUDIO_TRACK),
    DYNAMIC_DELAY(Classic.KEY_ENABLE_DYNAMIC_AUDIO_DELAY),
    FORCE_PASSTHROUGH(Classic.KEY_FORCE_AUDIO_PASSTHROUGH),
    SPATIAL(AudioSettings.SPATIAL),
    DOWNMIX_TV(AudioSettings.DOWNMIX_TV),
    DISABLE_DOWNMIX(AudioSettings.DISABLE_DOWNMIX),
    HIDE_SUBTITLES(Classic.KEY_SUBTITLES_HIDE),
    FULL_SUBTITLES(Classic.KEY_SUBTITLES_SHOW_FULL_FOR_LOCAL_AUDIO),
    SUBTITLE_MARGINS("subtitle_use_margins"),
    AUTO_SCRAPE(AutoScrapeService.KEY_ENABLE_AUTO_SCRAP),
    REUSE_METADATA(AutoScrapeService.KEY_SCRAPE_FROM_DB),
    ADULT_SCRAPE(Classic.KEY_ADULT_SCRAPE),
    PARSE_NFO("network_nfo_parse"),
    EXPORT_NFO("nfo_export_auto"),
    NETWORK_BOOKMARKS("network_bookmarks"),
    REMOTE_THUMBS(Classic.KEY_CREATE_REMOTE_THUMBS),
    PREFER_VPN(NetworkPreferences.PREFER_VPN),
    MOBILE_VPN("vpn_mobile"),
    SMBJ(Classic.KEY_SMBJ),
    SMB2(Classic.KEY_SMB2),
    SMB_RESOLVER(Classic.KEY_SMB_RESOLV),
    DISABLE_TCP(Classic.KEY_SMB_DISABLE_TCP_DISCOVERY),
    DISABLE_UDP(Classic.KEY_SMB_DISABLE_UDP_DISCOVERY),
    DISABLE_MDNS(Classic.KEY_SMB_DISABLE_MDNS_DISCOVERY),
    SSHJ("pref_sshj"),
    ALL_FILES(Classic.KEY_DISPLAY_ALL_FILE),
    TRAKT_LIVE(Classic.KEY_TRAKT_LIVE_SCROBBLING),
    TRAKT_RESUME(Classic.KEY_TRAKT_SYNC_PROGRESS),
    SPONSOR(Classic.KEY_ENABLE_SPONSOR)
}

internal const val DOWNLOAD_LANGUAGES = "languages_list"

internal data class SubtitleFonts(
    val available: Boolean = false,
    val folder: String? = null,
    val choices: List<SettingOption> = emptyList()
)

internal data class TorrentSettings(
    val path: String,
    val blocklistUrl: String,
    val loaded: Boolean
)

internal data class SettingsState(
    val enabled: Set<SettingsToggle>,
    val values: Map<SettingsChoice, String>,
    val downloads: Set<String>,
    val accountSummary: String,
    val accountUsername: String,
    val fonts: SubtitleFonts,
    val torrent: TorrentSettings,
    val version: String,
    val sponsorship: AboutPreferences.Sponsorship,
    val trakt: TraktPreferences.State,
    val audio: AudioSettings,
    val isTv: Boolean,
    val advanced: Boolean,
    val filmAvailable: Boolean,
    val supportsWatchNext: Boolean,
    val definitions: SettingsDefinitions,
    val disabledKeys: Set<String>
)

/** Classic and modern settings edit the same preferences. LibraryChangeObserver and
 * rememberNovaColors already handle invalidation, including changes made outside this screen. */
internal class SettingsRepository(
    context: Context,
    private val audioOutput: () -> AudioSettings = AudioSettings::current
) {
    private val app = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val account = app.getSharedPreferences(OpenSubtitlesApiHelper.OS_PREFS_NAME, Context.MODE_PRIVATE)
    private val fonts = MutableStateFlow(SubtitleFonts())
    private val blocklistLoaded = MutableStateFlow(false)
    private val definitions = SettingsDefinitions(app.resources)
    private val advancedClicks = PlaybackPreferences.AdvancedClicks()
    private val sponsorship = AboutPreferences.sponsorship(app)
    private val isTv = ArchosFeatures.isAndroidTV(app)
    private val supportsWatchNext = WatchNextManager.isSupported(app)

    fun snapshot(): SettingsState {
        val audio = audioOutput()
        val disabled = definitions.disabledKeys(prefs)
        disabled.addAll(audio.disabledKeys(prefs))
        val catalog = fonts.value
        if (!catalog.available) disabled.add(Classic.KEY_SUBTITLE_FONTS_FOLDER_URI)
        if (catalog.choices.isNotEmpty()) disabled.remove(Classic.KEY_SUBTITLE_DEFAULT_FONT)
        val advanced = prefs.getBoolean(Classic.KEY_ADVANCED_VIDEO_ENABLED, false)
        if (!sponsorship.canEnable(advanced)) disabled.add(Classic.KEY_ENABLE_SPONSOR)
        val trakt = TraktPreferences.state(app.resources, prefs)
        if (!trakt.canSignIn) disabled.add(Classic.KEY_TRAKT_SIGNIN)
        if (!trakt.signedIn) {
            disabled.add(Classic.KEY_TRAKT_LIVE_SCROBBLING)
            disabled.add(Classic.KEY_TRAKT_SYNC_PROGRESS)
            disabled.add(TraktPreferences.Action.PUSH.key)
            disabled.add(TraktPreferences.Action.PULL.key)
            disabled.add(Classic.KEY_TRAKT_WIPE)
        }
        return SettingsState(
            version = AboutPreferences.version(app, prefs),
            sponsorship = sponsorship,
            trakt = trakt,
            enabled = SettingsToggle.entries.filterTo(mutableSetOf()) {
                // For existing links the service treats a missing resume preference as off.
                if (it == SettingsToggle.TRAKT_RESUME) Trakt.getSyncPlaybackPreference(prefs)
                else definitions.checked(it.key, prefs)
            },
            values = SettingsChoice.entries.associateWith(::readValue),
            downloads = Classic.normalizeDownloadLanguages(prefs.getStringSet(DOWNLOAD_LANGUAGES, null).orEmpty()),
            accountUsername = account.getString(OpenSubtitlesApiHelper.OPENSUBTITLES_USERNAME, "").orEmpty(),
            accountSummary = SubtitlePreferences.accountSummary(app.resources, account),
            fonts = catalog,
            torrent = TorrentSettings(NetworkPreferences.downloadDirectory(prefs).absolutePath,
                TorrentBlocklist.url(prefs), blocklistLoaded.value),
            audio = audio,
            isTv = isTv,
            advanced = advanced,
            filmAvailable = PlaybackPreferences.allowFilmMode(prefs),
            supportsWatchNext = supportsWatchNext,
            definitions = definitions,
            disabledKeys = disabled
        )
    }

    private fun readValue(choice: SettingsChoice): String {
        val key = choice.key
        val fallback = definitions[key].defaultValue ?: "0"
        val stored = prefs.getString(key, null)
        return when (choice) {
            SettingsChoice.PASSTHROUGH -> AudioSettings.savedMode(prefs)
            SettingsChoice.FONT -> stored.orEmpty()
            SettingsChoice.UI_LANGUAGE -> stored ?: Classic.KEY_UI_LANG_SYSTEM
            SettingsChoice.SCRAPER_LANGUAGE, SettingsChoice.SUBTITLE_LANGUAGE,
            SettingsChoice.AUDIO_LANGUAGE -> ISO639codes.normalizeLegacyLanguageCode(stored ?: Locale.getDefault().language)
            SettingsChoice.DOLBY_VISION -> stored ?: Classic.getDolbyVisionModeValue(
                prefs.getBoolean(Classic.KEY_DISABLE_DOLBY_VISION, false))
            SettingsChoice.PALETTE -> stored?.takeIf { value -> NovaThemePreset.entries.any { it.key == value } } ?: fallback
            else -> stored ?: fallback
        }
    }

    private val preferenceChanges = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { source, key ->
            if (source === account || key == null || key in definitions || TraktPreferences.observes(key) ||
                key == AboutPreferences.VERSION || key == Classic.KEY_ADVANCED_VIDEO_ENABLED) {
                trySend(Unit)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        account.registerOnSharedPreferenceChangeListener(listener)
        val application = app as? CustomApplication
        val routeChanged = Runnable { trySend(Unit) }
        application?.addAudioOutputListener(routeChanged)
        trySend(Unit)
        awaitClose {
            application?.removeAudioOutputListener(routeChanged)
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            account.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }.conflate()

    val changes = combine(preferenceChanges, fonts, blocklistLoaded) { _, _, _ -> snapshot() }

    suspend fun updateBlocklist(url: String) = withContext(Dispatchers.IO) {
        TorrentBlocklist.download(app, url.trim()).also { blocklistLoaded.value = TorrentBlocklist.loaded(app) }
    }

    suspend fun refreshBlocklist() = withContext(Dispatchers.IO) {
        blocklistLoaded.value = TorrentBlocklist.loaded(app)
    }

    // Only enter the document provider after opening the Subtitles pane or picking a folder.
    suspend fun refreshFonts(force: Boolean) = withContext(Dispatchers.IO) {
        val available = FontsFolderSafPreference.isFolderPickerAvailable(app)
        val saved = prefs.getString(Classic.KEY_SUBTITLE_FONTS_FOLDER_URI, null)
        val choices = if (saved == null) emptyList() else {
            SubtitlePreferences.syncFonts(app, saved.toUri(), force).map { (label, value) ->
                SettingOption(value, label)
            }
        }
        if (saved == prefs.getString(Classic.KEY_SUBTITLE_FONTS_FOLDER_URI, null)) {
            fonts.value = SubtitleFonts(available, saved?.let(FontsFolderSafPreference::folderLabel), choices)
        }
    }

    suspend fun saveAccount(
        username: String,
        password: String,
        verify: (String, String, String) -> OpenSubtitlesApiHelper.VerifiedLogin? = OpenSubtitlesApiHelper::verifyLogin
    ): Int {
        val user = username.trim()
        if (user.isEmpty() || password.isBlank()) return R.string.dialog_subloader_credentials_empty
        // Returning from IO is cancellable. Never publish a result to a pane the user left.
        val verified = try {
            withContext(Dispatchers.IO) { verify(app.getString(R.string.opensubtitles_api_key), user, password) }
        } catch (_: java.io.IOException) {
            return R.string.opensubtitles_summary_service_unavailable
        } ?: return R.string.opensubtitles_summary_login_failed
        verified.activate()
        OpenSubtitlesApiHelper.saveVerifiedAccount(account, user, password)
        return R.string.opensubtitles_summary_credentials_verified
    }

    fun setDownloads(values: Set<String>) {
        if (values.isEmpty() || values.any { code -> definitions.languages(app).none { it.value == code } }) return
        prefs.edit { putStringSet(DOWNLOAD_LANGUAGES, values.toSet()) }
    }

    fun openTrakt(newLogin: Boolean) {
        if (!Trakt.isTraktV2Enabled(app, prefs)) return
        // Classic initializes this XML default before a first sign-in. Never change an existing link.
        val resume = Classic.KEY_TRAKT_SYNC_PROGRESS
        if (newLogin && !prefs.contains(resume) && definitions.isEnabled(resume, prefs)) {
            prefs.edit { putBoolean(resume, definitions[resume].defaultChecked) }
        }
        TraktPreferences.sync(app)
    }

    fun setEnabled(toggle: SettingsToggle, enabled: Boolean) {
        if (toggle.key in snapshot().disabledKeys) return
        when (toggle) {
            SettingsToggle.TRAKT_LIVE -> prefs.edit {
                putBoolean(toggle.key, enabled)
                if (!enabled) putBoolean(Classic.KEY_TRAKT_SYNC_PROGRESS, false)
            }
            SettingsToggle.PREFER_VPN, SettingsToggle.SMB2, SettingsToggle.SMB_RESOLVER,
            SettingsToggle.DISABLE_TCP, SettingsToggle.DISABLE_UDP, SettingsToggle.DISABLE_MDNS ->
                NetworkPreferences.setSwitch(prefs, toggle.key, enabled)
            SettingsToggle.AUTO_SCRAPE -> MetadataPreferences.setAutomatic(app, enabled)
            SettingsToggle.ADULT_SCRAPE -> {
                if (MetadataPreferences.showAdult(prefs.getBoolean(Classic.KEY_ADVANCED_VIDEO_ENABLED, false))) {
                    prefs.edit { putBoolean(toggle.key, enabled) }
                }
            }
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

    fun select(choice: SettingsChoice, value: String): Boolean {
        val state = snapshot()
        if (choice == SettingsChoice.UI_LANGUAGE && value == state.values[choice]) return false
        if (choice.key in state.disabledKeys) return false
        if (choice.advanced && !state.advanced) return false
        if (choice.numeric) {
            if (!state.advanced || value.toIntOrNull() == null || value.any { !it.isDigit() }) return false
        } else if (state.options(app, choice).none { it.value == value && it.disabledReason == null }) return false
        prefs.edit { putString(choice.key, value) }
        if (choice == SettingsChoice.PASSTHROUGH) Classic.resetPassthroughPref(prefs)
        return true
    }

    fun leaveAdvanced() = PlaybackPreferences.leaveAdvanced(prefs)
}
