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
import android.content.Context
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.utils.OpenSubtitlesApiHelper as Api
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OpenSubtitlesAccountTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences(Api.OS_PREFS_NAME, Context.MODE_PRIVATE)
    private val repository = SettingsRepository(app)

    @Test
    fun onlyAValidatedReplacementChangesTheSessionAndStoredCredentials() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val responses = listOf(200 to """{"token":"first"}""", 401 to "{}", 503 to "{}",
            200 to "{}", 200 to """{"token":"replacement"}""")
        val results = responses.iterator()
        server.createContext("/login") { exchange ->
            val (code, json) = results.next()
            val bytes = json.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        Api.getInstance()
        Api.setBaseUrl("http://127.0.0.1:${server.address.port}/")
        try {
            suspend fun save(user: String, password: String) = repository.saveAccount(user, password) { _, u, p ->
                Api.verifyLogin("fixture", u, p)
            }
            assertEquals(R.string.opensubtitles_summary_credentials_verified, save("first", "test1"))
            Api.persistStatus(app, Api.OS_STATUS_OK, 2, 5, "")
            val before = prefs.all
            assertEquals(R.string.dialog_subloader_credentials_empty, save("new", ""))
            assertEquals(R.string.opensubtitles_summary_login_failed, save("new", "wrong"))
            assertEquals(R.string.opensubtitles_summary_service_unavailable, save("new", "offline"))
            assertEquals(R.string.opensubtitles_summary_service_unavailable, save("new", "missing-token"))
            assertEquals(before, prefs.all)
            assertEquals("first", Api.getAuthToken())
            assertTrue(Api.isAuthenticated())
            assertEquals(R.string.opensubtitles_summary_credentials_verified, save(" new ", "test2"))
            assertEquals("replacement", Api.getAuthToken())
            assertEquals("new", repository.snapshot().accountUsername)
            assertEquals("test2", prefs.getString(Api.OPENSUBTITLES_PASSWORD, null))
            assertEquals(-1, prefs.getInt(Api.PREF_LAST_REMAINING_DOWNLOADS, 0))
            assertTrue(repository.snapshot().accountSummary.contains(app.getString(R.string.opensubtitles_summary_credentials_verified)))
        } finally {
            server.stop(0)
            Api.setBaseUrl("https://api.opensubtitles.com/api/v1/")
        }
    }

    @Test
    fun leavingDuringVerificationDiscardsEvenASuccessfulResponse() = runBlocking {
        Api.saveVerifiedAccount(prefs, "first", "test1")
        val before = prefs.all
        val started = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        val request = launch {
            repository.saveAccount("new", "test2") { _, _, _ ->
                started.complete(Unit)
                check(finish.await(5, TimeUnit.SECONDS))
                Api.VerifiedLogin { error("Cancelled login became active") }
            }
        }
        withTimeout(5000) { started.await() }
        request.cancel()
        finish.countDown()
        request.join()
        assertEquals(before, prefs.all)
    }
}
