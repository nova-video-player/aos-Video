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
import com.archos.mediacenter.video.ui.model.SettingsDestination
import com.archos.mediacenter.video.ui.model.SettingsSection
import com.archos.mediacenter.video.ui.model.rows
import com.archos.mediacenter.video.utils.TraktPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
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
class TraktDeviceSignInTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val repo = SettingsRepository(app)
    private val account get() = repo.snapshot().trakt

    private fun activation() = Trakt.deviceCode().apply {
        device_code = "private"
        user_code = "DEMO1234"
        verification_url = "https://trakt.tv/activate"
        interval = 3
        expires_in = 30
    }

    private fun approved() = Trakt.accessToken().apply {
        access_token = "approved"
        refresh_token = "refresh"
    }

    @Test
    fun settingsUseTheDevicePaneRegardlessOfHardwareAndRespectPollIntervals() = runBlocking {
        val state = repo.snapshot()
        for (tv in listOf(true, false)) {
            val row = SettingsSection.TRAKT.rows(state.copy(isTv = tv)).first()
            assertEquals(TraktPreferences.Action.SIGN_IN.key, row.id)
            assertEquals(SettingsDestination.TRAKT_SIGN_IN, row.destination)
        }
        val waits = mutableListOf<Long>()
        var attempts = 0
        var now = 0L
        val login = TraktDeviceSignIn(app, this, { activation() }, { secret ->
            assertEquals("private", secret)
            when (++attempts) {
                1 -> null
                2 -> throw Trakt.DeviceCodePollError(429)
                else -> approved()
            }
        }, { now }, { waits.add(it); now += it })
        login.start(account)
        yield()
        assertEquals(listOf(3000L, 3000L, 8000L), waits)
        assertEquals(TraktLogin.Connected, login.state.value)
        assertEquals("approved", Trakt.getAccessTokenFromPreferences(prefs))
        assertTrue(account.signedIn)
        assertNull(shadowOf(app).nextStartedActivity)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun retryReplacesExpiredCodeAndLateApprovalDoesNotConnect() = runBlocking {
        var now = 0L
        var generations = 0
        val login = TraktDeviceSignIn(app, this, { generations++; activation() }, {
            if (generations == 1) now += 30000 else throw Trakt.DeviceCodePollError(418)
            approved()
        }, { now }, { now += it })
        login.start(account)
        login.start(account)
        yield()
        assertEquals(1, generations)
        assertEquals(R.string.trakt_device_auth_timeout, (login.state.value as TraktLogin.Failure).message)
        login.start(account)
        yield()
        assertEquals(2, generations)
        assertEquals(R.string.trakt_device_auth_denied, (login.state.value as TraktLogin.Failure).message)
        assertNull(Trakt.getAccessTokenFromPreferences(prefs))
    }

    @Test
    fun cancellationDiscardsAnInFlightTokenAndKeepsThePreviousLink() = runBlocking {
        prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "existing")
            .putString("trakt_playback_account", "original")
            .putInt(TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS, TraktService.SYNC_STATUS_ERROR_AUTH).apply()
        val before = prefs.all
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val login = TraktDeviceSignIn(app, this, { activation() }, {
            started.complete(Unit)
            withContext(NonCancellable) { finish.await() }
            approved()
        }, waitForPoll = {})
        login.start(account)
        started.await()
        val prompt = login.state.value as TraktLogin.Waiting
        assertEquals("DEMO1234", prompt.code)
        assertEquals("https://trakt.tv/activate", prompt.url)
        login.cancel()
        finish.complete(Unit)
        yield()
        assertNull(login.state.value)
        assertEquals(before, prefs.all)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun reauthorizationUsesTheExistingReplacementAndSyncPathOnlyAfterApproval() = runBlocking {
        prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "existing")
            .putString("trakt_playback_account", "old-link")
            .putInt(TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS, TraktService.SYNC_STATUS_ERROR_AUTH).apply()
        val previous = account
        val login = TraktDeviceSignIn(app, this, { activation() }, {
            assertEquals(previous, account)
            assertNull(shadowOf(app).nextStartedService)
            approved()
        }, waitForPoll = {})
        login.start(previous)
        yield()
        assertEquals(TraktLogin.Connected, login.state.value)
        assertTrue(account.signedIn && !account.canSignIn && account.link != previous.link)
        assertTrue(shadowOf(app).nextStartedService.action!!.endsWith(".WIPE"))
        assertTrue(shadowOf(app).nextStartedService.action!!.endsWith(".SYNC"))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun malformedChallengeAndConcurrentAccountChangeNeverReplaceCredentials() = runBlocking {
        val invalid = TraktDeviceSignIn(app, this, { activation().apply { verification_url = "file:///test" } },
            { error("Invalid challenge was polled") })
        invalid.start(account)
        yield()
        assertEquals(R.string.trakt_device_auth_invalid_code, (invalid.state.value as TraktLogin.Failure).message)
        val changed = TraktDeviceSignIn(app, this, { activation() }, {
            prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "other").apply()
            approved()
        }, waitForPoll = {})
        changed.start(account)
        yield()
        assertNull(changed.state.value)
        assertEquals("other", Trakt.getAccessTokenFromPreferences(prefs))
    }
}
