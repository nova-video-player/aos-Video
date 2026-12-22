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
import androidx.preference.PreferenceManager
import com.archos.mediacenter.utils.trakt.Trakt
import com.archos.mediacenter.utils.trakt.TraktService
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.tv.SettingsSection
import com.archos.mediacenter.video.ui.tv.rows
import com.archos.mediacenter.video.utils.TraktDeviceAuthActivity
import com.archos.mediacenter.video.utils.TraktPreferences
import com.archos.mediacenter.video.utils.TraktPreferences.Action
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TraktPreferencesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val repo = SettingsRepository(app)
    private val live = SettingsToggle.TRAKT_LIVE
    private val resume = SettingsToggle.TRAKT_RESUME

    private fun link(account: String = "fixture-link") {
        prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "fixture-token")
            .putString("trakt_playback_account", account).apply()
    }

    @Test
    fun signedOutPreviewAndDisabledActionsDoNothing() {
        val before = prefs.all.toMap()
        val state = repo.snapshot()
        val rows = SettingsSection.TRAKT.rows(state)
        assertEquals(listOf(Action.SIGN_IN.key, live.key, resume.key, Action.PUSH.key, Action.PULL.key,
            Action.SIGN_OUT.key, Classic.KEY_TRAKT_CATEGORY), rows.map { it.id })
        assertEquals(listOf(Action.SIGN_IN.key, Classic.KEY_TRAKT_CATEGORY),
            rows.map { it.id }.filterNot { it in state.disabledKeys })
        assertEquals(TraktDeviceAuthActivity::class.java.name, TraktPreferences.signInIntent(app).component?.className)
        repo.setEnabled(live, false)
        repo.setEnabled(resume, true)
        repo.openTrakt(false)
        TraktPreferences.perform(app, Action.PUSH, state.trakt)
        TraktPreferences.perform(app, Action.SIGN_OUT, state.trakt)
        assertEquals(before, prefs.all)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun firstSignInUsesXmlDefaultAndTurningOffScrobblingClearsResume() {
        link()
        assertFalse(repo.snapshot().trakt.toString().contains("fixture-token"))
        assertNull(shadowOf(app).nextStartedService)
        repo.openTrakt(true)
        assertTrue(shadowOf(app).nextStartedService.action!!.endsWith(".SYNC"))
        assertEquals(repo.snapshot().definitions[resume.key].defaultChecked, Trakt.getSyncPlaybackPreference(prefs))
        repo.setEnabled(live, false)
        assertFalse(Trakt.isLiveScrobblingEnabled(prefs))
        assertFalse(Trakt.getSyncPlaybackPreference(prefs))
        assertTrue(resume.key in SettingsRepository(app).snapshot().disabledKeys)
        repo.setEnabled(resume, true)
        assertFalse(Trakt.getSyncPlaybackPreference(prefs))
        repo.setEnabled(live, true)
        assertFalse(Trakt.getSyncPlaybackPreference(prefs))
        repo.setEnabled(resume, true)
        assertTrue(Trakt.getSyncPlaybackPreference(prefs))
    }

    @Test
    fun existingLinkAndRotatedTokenPreserveSyncStateAndManualTransferScope() {
        link()
        val timestamp = TraktService.PREFERENCE_TRAKT_LAST_TIME_SYNC_TO_DB_PROGRESS
        prefs.edit().putLong(timestamp, 123L).apply()
        val account = repo.snapshot().trakt
        repo.openTrakt(false)
        assertFalse(prefs.contains(resume.key))
        assertTrue(shadowOf(app).nextStartedService.action!!.endsWith(".SYNC"))
        prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "rotated").apply()
        assertEquals(account, repo.snapshot().trakt)
        assertEquals(123L, prefs.getLong(timestamp, 0))
        assertNull(shadowOf(app).nextStartedService)
        for (action in listOf(Action.PUSH, Action.PULL)) {
            TraktPreferences.perform(app, action, account)
            val intent = shadowOf(app).nextStartedService
            assertTrue(intent.action!!.endsWith(".FORCE_" + action.name))
            assertEquals("fixture-link", intent.getStringExtra("account"))
        }

        link("replacement")
        TraktPreferences.perform(app, Action.PUSH, account)
        TraktPreferences.perform(app, Action.SIGN_OUT, account)
        assertTrue(repo.snapshot().trakt.signedIn)
        assertNull(shadowOf(app).nextStartedService)
        TraktPreferences.perform(app, Action.SIGN_OUT, repo.snapshot().trakt)
        assertFalse(repo.snapshot().trakt.signedIn)
        assertTrue(shadowOf(app).nextStartedService.action!!.endsWith(".WIPE"))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun signInAndSyncResultsUpdateAnOpenScreenWithoutStartingWork() = runBlocking {
        var current: TraktPreferences.State? = null
        val job = launch { repo.changes.collect { current = it.trakt } }
        try {
            withTimeout(5_000) {
                while (current == null) yield()
                link()
                while (current?.signedIn != true) yield()
                assertFalse(current!!.canSignIn)
                prefs.edit().putLong("trakt_last_sync", System.currentTimeMillis() / 1000 - 480)
                    .putInt(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_DURATION, 3)
                    .putInt(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_METADATA, 2).apply()
                val age = app.getString(R.string.trakt_age_minutes, 8)
                val skipped = app.getString(R.string.trakt_sync_status_ok_both_skipped, age, 3, 2)
                while (!current!!.summary.contains(skipped)) yield()
                prefs.edit().putInt(TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS,
                    TraktService.SYNC_STATUS_ERROR_AUTH).apply()
                while (!current!!.canSignIn) yield()
                assertEquals(app.getString(R.string.trakt_sync_status_error_auth), current!!.summary)
                Trakt.disableTraktOnAccountLock(app, prefs)
                while (current!!.signedIn) yield()
                assertEquals(app.getString(R.string.trakt_sync_status_error_locked), current!!.summary)
                assertNull(shadowOf(app).nextStartedService)
            }
        } finally {
            job.cancel()
        }
    }
}
