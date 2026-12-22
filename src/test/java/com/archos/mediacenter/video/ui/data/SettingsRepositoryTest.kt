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
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.ui.theme.PREF_MODERN_UI_THEME
import com.archos.mediaprovider.video.LoaderUtils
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
        assertEquals(NovaThemePreset.BLACK, state.palette)
        assertEquals(setOf(SettingsToggle.LAST_PLAYED, SettingsToggle.LAST_ADDED,
            SettingsToggle.SEPARATE_ANIMATIONS, SettingsToggle.WATCH_NEXT), state.enabled)
        assertEquals(before, prefs.all)
    }

    @Test
    fun compiledXmlResolvesKeysDefaultsAndEnabledState() {
        val state = SettingsRepository(app).snapshot()
        val key = app.getString(R.string.network_nfo_parse_prefkey)
        assertEquals(app.resources.getBoolean(R.bool.network_nfo_parse_default), state.definitions[key].defaultChecked)
        assertTrue("subtitle_default_font" in state.disabledKeys)
        assertTrue(SettingsToggle.entries.none { it.key in state.disabledKeys })
        assertEquals(R.string.pref_modern_ui_theme_title, state.definitions[PREF_MODERN_UI_THEME].title)
        assertEquals(R.array.modern_ui_theme_entries, state.definitions.palette.labels)
        assertEquals(NovaThemePreset.entries, state.definitions.palette.choices)
    }

    @Test
    fun invalidSavedPaletteFallsBackWithoutRewritingIt() {
        prefs.edit().putString(PREF_MODERN_UI_THEME, "retired").apply()
        val state = SettingsRepository(app).snapshot()
        assertEquals(state.definitions.palette.default, state.palette)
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
            repo.selectPalette(NovaThemePreset.EMERALD)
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
        assertEquals(listOf(NovaThemePreset.BLACK, NovaThemePreset.PURPLE), states.map { it.palette })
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
