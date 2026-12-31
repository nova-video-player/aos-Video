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

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_DPAD_CENTER as OK
import android.view.KeyEvent.KEYCODE_DPAD_DOWN as DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT as LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT as RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP as UP
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.SettingsChoice
import com.archos.mediacenter.video.ui.data.SettingsRepository
import com.archos.mediacenter.video.ui.data.SettingsFiles
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.ui.data.TraktDeviceSignIn
import com.archos.mediacenter.video.ui.data.options
import com.archos.mediacenter.video.ui.model.SettingsDestination
import com.archos.mediacenter.video.ui.model.SettingsRow
import com.archos.mediacenter.video.ui.model.SettingsSection
import com.archos.mediacenter.video.ui.model.rows
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.utils.AboutPreferences.Sponsorship
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvSettingsScreenTest {
    private var state by mutableStateOf(
        SettingsRepository(RuntimeEnvironment.getApplication()).snapshot().copy(enabled = emptySet(), supportsWatchNext = false)
    )
    private val changes = mutableListOf<SettingsToggle>()
    private val palettes = mutableListOf<NovaThemePreset>()
    private var codeRequests = 0
    private val traktEntries = mutableListOf<Boolean>()
    private val numbers = mutableListOf<SettingsChoice>()
    private val metadataJobs = mutableListOf<String>()
    private val aboutActions = mutableListOf<String>()

    @Test
    fun switchesPaletteAndLanguageKeepTheirFocusAndOnlyCommitOnSelect() = onScreen {
        press(RIGHT)
        assertTrue(changes.isEmpty())
        press(OK, repeats = 3)
        press(DOWN)
        press(OK)
        assertEquals(listOf(SettingsToggle.SMART_RECENTS, SettingsToggle.LAST_PLAYED), changes)

        press(LEFT)
        press(DOWN)
        press(OK)
        press(OK)
        press(DOWN)
        onBackPressedDispatcher.onBackPressed()
        settle()
        assertTrue(palettes.isEmpty())
        press(OK)
        press(LEFT, repeats = 2)
        press(OK)
        press(DOWN)
        press(OK)
        assertEquals(listOf(NovaThemePreset.YELLOW), palettes)

        val language = SettingsChoice.UI_LANGUAGE
        val original = state.values.getValue(language)
        press(DOWN)
        press(OK)
        press(DOWN)
        onBackPressedDispatcher.onBackPressed()
        settle()
        assertEquals(original, state.values[language])
        press(OK)
        press(DOWN)
        press(OK)
        assertEquals(state.options(this, language)[1].value, state.values[language])

        press(LEFT)
        press(UP)
        press(RIGHT)
        press(OK)
        assertEquals(SettingsToggle.LAST_PLAYED, changes.last())
        assertEquals(setOf(SettingsToggle.SMART_RECENTS), state.enabled)

        // Reach a row below the fold, leave and return with the same bookmark.
        repeat(4) { press(DOWN) }
        press(LEFT)
        press(RIGHT)
        press(OK)
        assertEquals(SettingsToggle.IGNORE_ARTICLES, changes.last())

        // A disabled first control or bookmark must never receive the next OK.
        press(LEFT)
        state = state.copy(disabledKeys = setOf(SettingsToggle.IGNORE_ARTICLES.key, SettingsToggle.SMART_RECENTS.key))
        settle()
        press(RIGHT)
        press(OK)
        assertEquals(5, changes.size)
        assertEquals(SettingsToggle.LAST_PLAYED, changes.last())
    }

    @Test
    @Config(sdk = [28], qualifiers = "fr-rFR-w960dp-h540dp-land")
    fun verticalMovementStaysInThePaneAndAboutEndsAtLicenses() = onScreen {
        repeat(2) { press(DOWN) }
        press(RIGHT)
        press(OK)
        press(DOWN)
        press(OK)
        assertEquals("1", state.values[SettingsChoice.REFRESH])
        repeat(SettingsSection.VIDEO.rows(state).size) { press(DOWN) }
        press(LEFT)
        repeat(4) { press(DOWN) }
        press(RIGHT)
        repeat(SettingsSection.NETWORK.rows(state).size) { press(DOWN) }
        press(LEFT)
        state = state.copy(
            trakt = state.trakt.copy(signedIn = true, canSignIn = false),
            disabledKeys = state.disabledKeys - SettingsToggle.TRAKT_LIVE.key - Classic.KEY_TRAKT_WIPE
        )
        press(DOWN)
        assertTrue(traktEntries.isEmpty())
        press(RIGHT)
        assertEquals(listOf(false), traktEntries)
        state = state.copy(trakt = state.trakt.copy(summary = "Updated"))
        settle()
        assertEquals(listOf(false), traktEntries)
        press(LEFT)
        press(DOWN)
        checkAboutNavigation()
        assertTrue(changes.isEmpty())
        assertTrue(palettes.isEmpty())
    }

    private fun ComponentActivity.checkAboutNavigation() {
        state = state.copy(sponsorship = Sponsorship.UNAVAILABLE)
        press(RIGHT)
        assertTrue(aboutActions.isEmpty())
        press(OK)
        assertEquals(listOf("store"), aboutActions)
        press(DOWN) // Skip the three non-interactive provider credits.
        press(OK)
        press(DOWN)
        press(OK)
        assertEquals(listOf("store", state.definitions.licenses[1].value), aboutActions)
        press(LEFT)
        press(DOWN)
        press(OK)
        press(OK)
        assertEquals(state.definitions.licenses.first().value, aboutActions.last())
    }

    @Test
    @Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television")
    fun downloadLanguagesRequireConfirmationAndBackDiscardsTheDraft() = onScreen {
        repeat(4) { press(DOWN) }
        press(RIGHT)
        repeat(3) { press(DOWN) }
        press(OK) // OpenSubtitles editor. An empty password disables Save.
        repeat(3) { press(DOWN) }
        press(OK) // Cancel must return to the account row.
        press(DOWN)
        val original = state.downloads
        press(OK)
        press(DOWN)
        press(OK)
        press(LEFT)
        assertEquals(original, state.downloads)
        press(OK)
        press(DOWN)
        press(OK)
        press(RIGHT)
        press(OK)
        assertEquals(original + state.definitions.languages(this)[1].value, state.downloads)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television")
    fun bulkConfirmationStartsOnCancelAndRestoresTheTrigger() = onScreen {
        repeat(SettingsSection.METADATA.ordinal) { press(DOWN) }
        press(RIGHT)
        val enabled = SettingsSection.METADATA.rows(state).filterNot { it.id in state.disabledKeys }
        repeat(enabled.indexOfFirst { it is SettingsRow.Metadata }) { press(DOWN) }
        // The preceding automatic NFO switch also hosts the hidden diagnostic gesture.
        press(KeyEvent.KEYCODE_DPAD_UP)
        repeat(6) { press(OK) }
        press(OK) // Cancel must return to the switch without toggling it.
        assertEquals(List(6) { SettingsToggle.EXPORT_NFO }, changes)
        press(DOWN)
        press(OK, repeats = 3)
        press(OK)
        assertTrue(metadataJobs.isEmpty())
        press(OK)
        press(LEFT)
        assertTrue(metadataJobs.isEmpty())
        press(OK)
        press(DOWN)
        press(OK, repeats = 2)
        assertEquals(listOf("EXPORT_NFO"), metadataJobs)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w960dp-h540dp-land-television")
    fun videoChoicesCommitOnSelectAndNumericEditorOnlyOnSave() = onScreen {
        state = state.copy(advanced = true)
        settle()
        repeat(SettingsSection.VIDEO.ordinal) { press(DOWN) }
        press(RIGHT)
        val rows = SettingsSection.VIDEO.rows(state).filterNot { it.id in state.disabledKeys }
        val choice = SettingsChoice.ADAPTIVE_PLAYBACK
        val decoderRow = rows.indexOfFirst { it.id == choice.key }
        repeat(decoderRow) { press(DOWN) }
        press(OK)
        press(DOWN)
        assertEquals("auto", state.values[choice])
        press(OK)
        assertEquals("on", state.values[choice])
        repeat(rows.indexOfFirst { it.id == SettingsChoice.BUFFER.key } - decoderRow) { press(DOWN) }
        press(OK)
        press(DOWN)
        press(DOWN)
        press(OK)
        assertTrue(numbers.isEmpty())
        press(OK)
        press(DOWN)
        press(OK)
        assertEquals(listOf(SettingsChoice.BUFFER), numbers)
    }

    @Test
    @Config(sdk = [29], qualifiers = "w960dp-h540dp-land-television")
    fun traktSignInStartsOnlyOnSelectAndBackReturnsToTheSameRow() = onScreen {
        repeat(SettingsSection.TRAKT.ordinal) { press(DOWN) }
        press(RIGHT)
        assertEquals(0, codeRequests)
        press(OK, repeats = 3)
        assertEquals(1, codeRequests)
        press(OK) // Retry after a failed request.
        assertEquals(2, codeRequests)
        onBackPressedDispatcher.onBackPressed()
        settle()
        press(OK)
        assertEquals(3, codeRequests)
        press(DOWN)
        press(OK) // Cancel
        assertEquals(3, codeRequests)
        press(OK)
        assertEquals(4, codeRequests)
        assertTrue(traktEntries.isEmpty())
    }

    @Test
    fun sharedDestinationsCoverAdvancedNumbersAndAllConfirmedActions() {
        val advanced = state.copy(advanced = true, trakt = state.trakt.copy(signedIn = true, canSignIn = false))
        val rows = SettingsSection.entries.flatMap { it.rows(advanced) }
        assertEquals(Classic.KEY_TORRENT_PATH, rows.single { it.destination == SettingsDestination.TORRENT_FOLDER }.id)
        assertEquals(MetadataPreferences.Action.IMPORT_LIBRARY,
            (rows.single { it.destination == SettingsDestination.RESTORE } as SettingsRow.Metadata).action)
        assertEquals(11, rows.count { it.destination == SettingsDestination.CONFIRM })
        assertEquals(listOf(SettingsChoice.BUFFER.key, SettingsChoice.IFRAME.key),
            rows.filter { it.destination == SettingsDestination.NUMBER }.map { it.id })
        assertEquals(Classic.KEY_SUBTITILES_CREDENTIALS, rows.single { it.destination == SettingsDestination.OPENSUBTITLES }.id)
        assertEquals(Classic.KEY_SHARED_FOLDERS, rows.single { it.destination == SettingsDestination.CREDENTIALS }.id)
        assertEquals(Classic.KEY_TORRENT_BLOCKLIST, rows.single { it.destination == SettingsDestination.BLOCKLIST }.id)
    }

    @Test
    fun metadataFollowsXmlOrderAndGuardsAdvancedRows() {
        val resources = RuntimeEnvironment.getApplication().resources
        val expected = mutableListOf<String>()
        val namespace = "http://schemas.android.com/apk/res/android"
        resources.getXml(R.xml.preferences_video).use { xml ->
            var metadata = false
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                val res = xml.getAttributeResourceValue(namespace, "key", 0)
                val key = if (res != 0) resources.getString(res) else xml.getAttributeValue(namespace, "key")
                if (xml.depth == 2) metadata = key == Classic.KEY_SCRAPER_CATEGORY
                if (metadata && xml.depth == 3 && key != null) expected.add(key)
            }
        }
        val debug = resources.getString(R.string.db_export_manual_prefkey)
        fun keys(advanced: Boolean) = SettingsSection.METADATA.rows(state.copy(advanced = advanced))
            .map { it.id }
        assertEquals(expected - debug - Classic.KEY_ADULT_SCRAPE, keys(false))
        val adult = com.archos.mediacenter.video.BuildConfig.ADULT_SCRAPE
        assertEquals(if (adult) expected else expected - Classic.KEY_ADULT_SCRAPE, keys(true))
    }

    @Test
    fun rowsReuseTheClassicTitlesAndSummaries() {
        val tv = state.copy(supportsWatchNext = true)
        val rows = SettingsSection.entries.flatMap { it.rows(tv) }.associateBy { it.id }
        val namespace = "http://schemas.android.com/apk/res/android"
        val matched = mutableSetOf<String>()
        RuntimeEnvironment.getApplication().resources.getXml(R.xml.preferences_video).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                val keyRes = xml.getAttributeResourceValue(namespace, "key", 0)
                val key = if (keyRes != 0) RuntimeEnvironment.getApplication().getString(keyRes)
                    else xml.getAttributeValue(namespace, "key") ?: continue
                val row = rows[key] ?: continue
                assertEquals(key, xml.getAttributeResourceValue(namespace, "title", 0), row.title)
                val summary = xml.getAttributeResourceValue(namespace, "summary", 0)
                assertEquals(key, summary, row.summary)
                matched.add(key)
            }
        }
        // The sponsor shortcut comes from the launcher and has no XML preference of its own.
        assertEquals(rows.keys - SettingsRow.Sponsor.id, matched)
    }

    @Test
    fun homeAndPaletteKeepTheirOptions() {
        val resources = RuntimeEnvironment.getApplication().resources
        fun switches(watchNext: Boolean) = SettingsSection.HOME.rows(state.copy(supportsWatchNext = watchNext))
            .filterIsInstance<SettingsRow.Toggle>().map { it.setting }
        val home = listOf(SettingsToggle.SMART_RECENTS, SettingsToggle.LAST_PLAYED, SettingsToggle.LAST_ADDED,
            SettingsToggle.SEPARATE_ANIMATIONS, SettingsToggle.HIDE_WATCHED, SettingsToggle.IGNORE_ARTICLES)
        assertEquals(home, switches(false))
        assertEquals(home + SettingsToggle.WATCH_NEXT, switches(true))

        assertEquals(NovaThemePreset.entries.map { it.key },
            resources.getStringArray(R.array.modern_ui_theme_entryvalues).toList())
        assertEquals(NovaThemePreset.entries.size, resources.getStringArray(R.array.modern_ui_theme_entries).size)
    }

    private fun onScreen(test: ComponentActivity.() -> Unit) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.get().setTheme(android.R.style.Theme_Material_NoActionBar)
            val activity = controller.setup().get()
            val signIn = TraktDeviceSignIn(activity, activity.lifecycleScope, generate = { codeRequests++; null })
            activity.setContent {
                NovaTvTheme(NovaColorPalettes.novaBlack()) {
                    TvSettingsScreen(state, setEnabled = { setting, enabled ->
                        changes.add(setting)
                        state = state.copy(enabled = if (enabled) state.enabled + setting else state.enabled - setting)
                    }, select = { choice, value ->
                        if (choice.numeric) numbers.add(choice)
                        if (choice == SettingsChoice.PALETTE) palettes.add(NovaThemePreset.fromKey(value))
                        state = state.copy(values = state.values + (choice to value))
                    }, leaveAdvanced = {}, setDownloads = { state = state.copy(downloads = it) },
                        saveAccount = { _, _ -> error("Unexpected sign-in") }, chooseFontsFolder = {}, onOpenSubtitles = {}, runMetadata = { metadataJobs.add(it.name) },
                        rescanStorage = {}, files = SettingsFiles(activity), shareDiagnostics = { error("Unexpected share") }, updateBlocklist = { R.string.blocklist_success },
                        onOpenNetwork = {}, onOpenTrakt = { traktEntries.add(it) },
                        traktLogin = signIn, runTrakt = { error("Unexpected external Trakt action") },
                        openStore = { aboutActions.add("store") }, openLink = { aboutActions.add(it) })
                }
            }
            controller.windowFocusChanged(true)
            activity.settle()
            activity.test()
        }
    }

    private lateinit var canvas: Canvas

    private fun ComponentActivity.settle() {
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(300, TimeUnit.MILLISECONDS)
        // An empty Canvas clips the entire hierarchy, so Compose can skip placing
        // new focus targets when the right pane changes.
        val view = window.decorView
        if (!::canvas.isInitialized) {
            canvas = Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))
        }
        view.draw(canvas)
        main.idleFor(50, TimeUnit.MILLISECONDS)
        view.draw(canvas)
    }

    private fun ComponentActivity.press(code: Int, repeats: Int = 0) {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, code)
        for (repeat in 0..repeats) {
            dispatchKeyEvent(KeyEvent.changeTimeRepeat(down, SystemClock.uptimeMillis(), repeat))
            settle()
        }
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        settle()
    }
}
