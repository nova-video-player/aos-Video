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

import android.app.Application
import android.content.pm.PackageManager
import androidx.fragment.app.FragmentActivity
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.ui.theme.PREF_MODERN_UI_THEME
import com.archos.mediacenter.video.utils.AudioSettings
import com.archos.mediacenter.video.utils.MediaLibraryBackupService
import com.archos.mediacenter.video.utils.MetadataPreferences.Action
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediascraper.AllCollectionScrapeService
import com.archos.mediascraper.AutoScrapeService
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsRepositoryTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)

    @Test
    fun openingSettingsReadsDefaultsWithoutWritingThem() {
        val before = prefs.all.toMap()
        val state = SettingsRepository(app).snapshot()
        assertEquals(NovaThemePreset.BLACK.key, state.values[SettingsChoice.PALETTE])
        assertEquals(setOf(SettingsToggle.LAST_PLAYED, SettingsToggle.LAST_ADDED,
            SettingsToggle.SEPARATE_ANIMATIONS, SettingsToggle.WATCH_NEXT,
            SettingsToggle.DYNAMIC_DELAY, SettingsToggle.SUBTITLE_MARGINS, SettingsToggle.AUTO_SCRAPE,
            SettingsToggle.NETWORK_BOOKMARKS, SettingsToggle.SMB2, SettingsToggle.TRAKT_LIVE), state.enabled)
        assertEquals(before, prefs.all)
    }

    @Test
    fun legacyClassicLanguagesAreNormalizedWithoutChangingTheStoredChoices() {
        prefs.edit().putString(SettingsChoice.AUDIO_LANGUAGE.key, "in")
            .putString(SettingsChoice.SUBTITLE_LANGUAGE.key, "iw")
            .putString(SettingsChoice.SCRAPER_LANGUAGE.key, "ji")
            .putStringSet(DOWNLOAD_LANGUAGES, setOf("iw", "he", "pt-br")).apply()
        val before = prefs.all.toMap()
        val state = SettingsRepository(app).snapshot()
        assertEquals("id", state.values[SettingsChoice.AUDIO_LANGUAGE])
        assertEquals("he", state.values[SettingsChoice.SUBTITLE_LANGUAGE])
        assertEquals("yi", state.values[SettingsChoice.SCRAPER_LANGUAGE])
        assertEquals(setOf("he", "pt-br"), state.downloads)
        assertEquals(before, prefs.all)
    }

    @Test
    fun interfaceLanguageUsesClassicCodesAndKeepsSystemDistinctFromExplicitLocales() {
        val repo = SettingsRepository(app)
        val choice = SettingsChoice.UI_LANGUAGE
        val state = repo.snapshot()
        val options = state.options(app, choice)
        assertEquals(Classic.KEY_UI_LANG_SYSTEM, state.values[choice])
        assertEquals(SettingOption(Classic.KEY_UI_LANG_SYSTEM, app.getString(R.string.system)), options.first())
        assertEquals(Classic.UI_LANGUAGES.split('|').toSet(), options.drop(1).map { it.value }.toSet())
        assertFalse(repo.select(choice, Classic.KEY_UI_LANG_SYSTEM))
        assertFalse(prefs.contains(Classic.KEY_UI_LANG))
        assertTrue(repo.select(choice, "pt-BR"))
        assertFalse(repo.select(choice, "unsupported"))
        assertEquals("pt-BR", prefs.getString(Classic.KEY_UI_LANG, null))
        assertEquals("pt-BR", SettingsRepository(app).snapshot().values[choice])
        assertTrue(repo.select(choice, Classic.KEY_UI_LANG_SYSTEM))
        assertEquals(Classic.KEY_UI_LANG_SYSTEM, prefs.getString(Classic.KEY_UI_LANG, null))
        assertFalse(prefs.contains(SettingsChoice.SCRAPER_LANGUAGE.key))
        assertFalse(prefs.contains(SettingsChoice.SUBTITLE_LANGUAGE.key))
        assertFalse(prefs.contains(SettingsChoice.AUDIO_LANGUAGE.key))
    }

    @Test
    fun metadataChoicesUseTmdbLanguagesAndClassicNfoKeys() {
        val repo = SettingsRepository(app)
        val state = repo.snapshot()
        val scraper = SettingsChoice.SCRAPER_LANGUAGE
        val subtitles = state.options(app, SettingsChoice.SUBTITLE_LANGUAGE)
        val choices = state.options(app, scraper)
        assertTrue(choices.any { it.value == "fr" })
        assertTrue(choices != subtitles)
        assertEquals(subtitles, state.options(app, SettingsChoice.SUBTITLE_LANGUAGE))
        assertEquals(choices.size, choices.map { it.value }.distinct().size)
        repo.select(scraper, "fr")
        repo.select(scraper, "unsupported")
        assertEquals("fr", prefs.getString("favScraperLang", null))
        assertFalse(prefs.contains(SettingsChoice.SUBTITLE_LANGUAGE.key))
        assertFalse(SettingsToggle.REUSE_METADATA in state.enabled)
        repo.setEnabled(SettingsToggle.REUSE_METADATA, true)
        repo.setEnabled(SettingsToggle.PARSE_NFO, true)
        repo.setEnabled(SettingsToggle.EXPORT_NFO, true)
        assertTrue(prefs.getBoolean(AutoScrapeService.KEY_SCRAPE_FROM_DB, false))
        assertTrue(prefs.getBoolean(app.getString(R.string.network_nfo_parse_prefkey), false))
        assertTrue(prefs.getBoolean(app.getString(R.string.nfo_export_auto_prefkey), false))
        repo.setEnabled(SettingsToggle.ADULT_SCRAPE, true)
        assertFalse(prefs.contains(SettingsToggle.ADULT_SCRAPE.key))
        assertEquals(null, shadowOf(app).nextStartedService)
    }

    @Test
    fun automaticScrapeOnlyStartsWhenReenabled() {
        val repo = SettingsRepository(app)
        repo.setEnabled(SettingsToggle.AUTO_SCRAPE, true)
        repo.setEnabled(SettingsToggle.AUTO_SCRAPE, false)
        assertFalse(AutoScrapeService.isEnable(app))
        assertEquals(null, shadowOf(app).nextStartedService)
        repo.setEnabled(SettingsToggle.AUTO_SCRAPE, true)
        assertTrue(AutoScrapeService.isEnable(app))
        assertEquals(AutoScrapeService::class.java.name, shadowOf(app).nextStartedService.component?.className)
        repo.setEnabled(SettingsToggle.AUTO_SCRAPE, true)
        assertEquals(null, shadowOf(app).nextStartedService)
    }

    @Test
    fun exportingTheLibraryLeavesAnActiveScrapeAlone() {
        val old = LoaderUtils.getScrapeInProgress()
        try {
            LoaderUtils.setScrapeInProgress(true)
            Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
                Action.EXPORT_LIBRARY.perform(controller.setup().get())
                assertEquals(MediaLibraryBackupService.ACTION_EXPORT, shadowOf(app).nextStartedService.action)
                assertTrue(LoaderUtils.getScrapeInProgress())
            }
        } finally {
            LoaderUtils.setScrapeInProgress(old)
        }
    }

    @Test
    fun manualMetadataJobsKeepTheirDistinctServiceScopes() {
        Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            Action.RESCRAPE_ALL.perform(activity)
            val all = shadowOf(app).nextStartedService
            assertEquals(AutoScrapeService.RESCAN_EVERYTHING, all.action)
            assertTrue(all.getBooleanExtra(AutoScrapeService.RESCAN_EVERYTHING, false))
            assertFalse(all.getBooleanExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, true))
            Action.RESCRAPE_MOVIES.perform(activity)
            val movies = shadowOf(app).nextStartedService
            assertEquals(AutoScrapeService.RESCAN_MOVIES, movies.action)
            assertFalse(movies.getBooleanExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, true))
            assertFalse(movies.hasExtra(AutoScrapeService.RESCAN_EVERYTHING))
            Action.RESCRAPE_COLLECTIONS.perform(activity)
            val sagas = shadowOf(app).nextStartedService
            assertEquals(AllCollectionScrapeService::class.java.name, sagas.component?.className)
            assertEquals(AllCollectionScrapeService.INTENT_RESCRAPE_ALL_COLLECTIONS, sagas.action)
            Action.EXPORT_NFO.perform(activity)
            assertEquals(AutoScrapeService.EXPORT_EVERYTHING, shadowOf(app).nextStartedService.action)
            assertEquals(null, shadowOf(app).nextStartedService)
        }
    }

    @Test
    fun compiledXmlResolvesKeysDefaultsAndEnabledState() {
        val state = SettingsRepository(app).snapshot()
        val key = app.getString(R.string.network_nfo_parse_prefkey)
        assertEquals(app.resources.getBoolean(R.bool.network_nfo_parse_default), state.definitions[key].defaultChecked)
        assertTrue("subtitle_default_font" in state.disabledKeys)
        assertFalse(SettingsToggle.DYNAMIC_DELAY.key in state.disabledKeys)
        assertEquals(R.string.pref_modern_ui_theme_title, state.definitions[PREF_MODERN_UI_THEME].title)
        assertEquals(R.array.modern_ui_theme_entries, state.definitions[PREF_MODERN_UI_THEME].labels)
        assertEquals(NovaThemePreset.entries.map { it.key }, state.options(app, SettingsChoice.PALETTE).map { it.value })
    }

    @Test
    fun invalidSavedPaletteFallsBackWithoutRewritingIt() {
        prefs.edit().putString(PREF_MODERN_UI_THEME, "retired").apply()
        val state = SettingsRepository(app).snapshot()
        assertEquals(state.definitions[PREF_MODERN_UI_THEME].defaultValue, state.values[SettingsChoice.PALETTE])
        assertEquals("retired", prefs.getString(PREF_MODERN_UI_THEME, null))
    }

    @Test
    fun editsUseClassicKeysAndKeepTheLegacyLoaderInSync() {
        val repo = SettingsRepository(app)
        val old = LoaderUtils.mMustHideWatchedVideo
        try {
            repo.setEnabled(SettingsToggle.HIDE_WATCHED, true)
            assertTrue(LoaderUtils.mMustHideWatchedVideo)
            assertTrue(prefs.getBoolean("hide_watched", false))
            repo.setEnabled(SettingsToggle.SEPARATE_ANIMATIONS, false)
            assertFalse(prefs.getBoolean("separate_anime_movie_show", true))
            repo.select(SettingsChoice.PALETTE, NovaThemePreset.EMERALD.key)
            assertEquals("emerald", prefs.getString("modern_ui_theme", null))
        } finally {
            LoaderUtils.mMustHideWatchedVideo = old
        }
    }

    @Test
    fun classicChangesReachAnOpenScreen() = runBlocking {
        val states = mutableListOf<SettingsState>()
        val repo = SettingsRepository(app)
        val job = launch { repo.changes.take(2).toList(states) }
        withTimeout(5_000) {
            while (states.isEmpty()) yield()
            prefs.edit().putString(PREF_MODERN_UI_THEME, "purple").apply()
            job.join()
        }
        assertEquals(listOf("black", "purple"), states.map { it.values[SettingsChoice.PALETTE] })
    }

    @Test
    @Config(sdk = [28])
    fun refreshChoicesRespectPlatformAndFilmAudioRequirements() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        val repo = SettingsRepository(app)
        val key = SettingsChoice.REFRESH.key
        assertEquals(listOf("0", "1", "3"), repo.snapshot().options(app, SettingsChoice.REFRESH).map { it.value })
        repo.select(SettingsChoice.REFRESH, "2")
        assertFalse(prefs.contains(key))
        prefs.edit().putString("audio_decoder_choice", "2").apply()
        repo.select(SettingsChoice.REFRESH, "3")
        assertFalse(prefs.contains(key))
        prefs.edit().putString("audio_decoder_choice", "1").apply()
        repo.select(SettingsChoice.REFRESH, "3")
        assertEquals("3", prefs.getString(key, null))
        assertFalse(prefs.contains("refresh_rate_mode_3"))
    }

    @Test
    fun hardwareDecoderOptimizationUsesTheClassicKeyAndModeSummaries() {
        val repo = SettingsRepository(app)
        val choice = SettingsChoice.ADAPTIVE_PLAYBACK
        assertEquals("auto", repo.snapshot().values[choice])
        assertFalse(prefs.contains("adaptive_playback"))
        val options = repo.snapshot().options(app, choice)
        assertEquals(listOf("auto", "on", "off"), options.map { it.value })
        assertEquals(listOf(R.string.adaptive_playback_auto_summary, R.string.adaptive_playback_on_summary,
            R.string.adaptive_playback_off_summary).map { app.getString(it) }, options.map { it.summary })
        prefs.edit().putString("adaptive_playback", "off").apply()
        assertEquals("off", repo.snapshot().values[choice])
        assertFalse(repo.select(choice, "invalid"))
        for (value in listOf("on", "off", "auto")) {
            assertTrue(repo.select(choice, value))
            assertEquals(value, prefs.getString("adaptive_playback", null))
        }
    }

    @Test
    fun videoSharesLegacyDolbyAndAdvancedPreferences() {
        prefs.edit().putBoolean("disable_dolby_vision", true).apply()
        val repo = SettingsRepository(app)
        assertEquals("off", repo.snapshot().values[SettingsChoice.DOLBY_VISION])
        assertFalse(prefs.contains("dolby_vision_mode"))
        repo.select(SettingsChoice.DOLBY_VISION, "force")
        assertEquals("force", prefs.getString("dolby_vision_mode", null))
        repeat(8) { repo.setEnabled(SettingsToggle.SOFTWARE, it % 2 == 0) }
        assertTrue(repo.snapshot().advanced)
        assertFalse(prefs.contains("force_software_decoding"))
        repo.select(SettingsChoice.BUFFER, "-1")
        assertFalse(prefs.contains("stream_buffer_size"))
        repo.select(SettingsChoice.BUFFER, "32")
        assertEquals("32", prefs.getString("stream_buffer_size", null))
        repo.select(SettingsChoice.VIDEO_DECODER, "1")
        repo.leaveAdvanced()
        assertFalse(repo.snapshot().advanced)
        assertFalse(prefs.contains("dec_choice"))
    }

    @Test
    fun switchingAudioOutputFiltersModesAndRestoresInactiveValues() {
        var route = AudioSettings(true, false, true, true, true)
        val repo = SettingsRepository(app) { route }
        val mode = SettingsChoice.PASSTHROUGH
        assertEquals(listOf("0", "2", "3"), repo.snapshot().options(app, mode).map { it.value })
        repo.select(mode, "1")
        assertFalse(prefs.contains(mode.key))
        repo.setEnabled(SettingsToggle.SPATIAL, true)
        assertTrue(AudioSettings.DOWNMIX_TV in repo.snapshot().disabledKeys)
        repo.select(mode, "2")
        val encoded = repo.snapshot()
        assertTrue(SettingsChoice.AUDIO_DECODER.key in encoded.disabledKeys)
        assertTrue(SettingsChoice.AUDIO_SPEED.key in encoded.disabledKeys)
        assertTrue(SettingsToggle.DYNAMIC_DELAY.key in encoded.disabledKeys)
        assertTrue(SettingsToggle.SPATIAL.key in encoded.disabledKeys)
        assertFalse(SettingsToggle.FORCE_PASSTHROUGH.key in encoded.disabledKeys)
        repo.setEnabled(SettingsToggle.DYNAMIC_DELAY, false)
        assertFalse(prefs.contains(SettingsToggle.DYNAMIC_DELAY.key))
        route = AudioSettings(false, false, false, false, false)
        assertTrue(mode.key in repo.snapshot().disabledKeys)
        assertFalse(SettingsToggle.DYNAMIC_DELAY.key in repo.snapshot().disabledKeys)
        assertEquals("2", prefs.getString(mode.key, null))
        route = AudioSettings(true, true, true, true, true)
        repo.select(mode, "0")
        assertTrue(SettingsToggle.SPATIAL in repo.snapshot().enabled)
        repo.select(SettingsChoice.AUDIO_DECODER, "2")
        assertTrue(SettingsChoice.AUDIO_SPEED.key in repo.snapshot().disabledKeys)
    }

    @Test
    fun subtitlesRespectXmlDependenciesAndKeepReadingAndDownloadLanguagesIndependent() {
        val repo = SettingsRepository(app)
        val language = SettingsChoice.SUBTITLE_LANGUAGE
        val hide = SettingsToggle.HIDE_SUBTITLES
        val full = SettingsToggle.FULL_SUBTITLES
        val languages = repo.snapshot().options(app, language)
        assertEquals(languages, repo.snapshot().options(app, SettingsChoice.AUDIO_LANGUAGE))
        assertTrue(languages.size > 50)
        assertEquals(languages.size, languages.map { it.value }.distinct().size)
        repo.select(language, "fr")
        repo.setEnabled(full, true)
        repo.setEnabled(hide, true)
        assertTrue(language.key in repo.snapshot().disabledKeys)
        assertTrue(full.key in repo.snapshot().disabledKeys)
        repo.select(language, "de")
        repo.setEnabled(full, false)
        repo.setDownloads(setOf("fr", "en"))
        repo.setDownloads(emptySet())
        repo.setDownloads(setOf("unknown"))
        assertEquals(setOf("fr", "en"), prefs.getStringSet(DOWNLOAD_LANGUAGES, null))
        assertEquals("fr", prefs.getString("favSubLang", null))
        repo.setEnabled(hide, false)
        assertFalse(language.key in repo.snapshot().disabledKeys)
        assertTrue(full in repo.snapshot().enabled)
        repo.select(SettingsChoice.ENCODING, "1252")
        assertEquals("1252", prefs.getString("codepage", null))
        assertFalse(repo.snapshot().options(app, SettingsChoice.ENCODING).first().label.contains("%s"))
    }

    @Test
    fun fontSelectionRequiresARealCatalogAndAValidPickerResult() = runBlocking {
        val repo = SettingsRepository(app)
        repo.refreshFonts(false)
        assertTrue(SettingsChoice.FONT.key in repo.snapshot().disabledKeys)
        repo.select(SettingsChoice.FONT, "missing.ttf")
        assertFalse(prefs.contains(SettingsChoice.FONT.key))
        assertEquals(null, com.archos.mediacenter.video.utils.SubtitlePreferences.persistFolder(app, null))
        assertFalse(prefs.contains("subtitle_fonts_folder_uri"))
    }

    @Test
    fun watchNextIsOnlyOfferedToTvDevices() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, false)
        val repo = SettingsRepository(app)
        assertFalse(repo.snapshot().supportsWatchNext)
        repo.setEnabled(SettingsToggle.WATCH_NEXT, false)
        assertFalse(prefs.contains("enable_watch_next"))
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        assertTrue(SettingsRepository(app).snapshot().supportsWatchNext)
    }
}
