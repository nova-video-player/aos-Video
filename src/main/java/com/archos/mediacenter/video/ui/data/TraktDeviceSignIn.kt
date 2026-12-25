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
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.preference.PreferenceManager
import com.archos.mediacenter.utils.trakt.Trakt
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.utils.TraktPreferences
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Only public activation details can reach the renderer. The device secret stays in the polling job. */
internal sealed interface TraktLogin {
    object Loading : TraktLogin
    class Waiting(val url: String, val code: String, val expiresAt: Long) : TraktLogin
    class Failure(@StringRes val message: Int) : TraktLogin
    object Connected : TraktLogin
}

/** One request per explicit selection. The settings ViewModel owns the session across rotation. */
internal class TraktDeviceSignIn(
    context: Context,
    private val scope: CoroutineScope,
    private val generate: suspend () -> Trakt.deviceCode? = { withContext(Dispatchers.IO) { Trakt.generateDeviceCode() } },
    private val poll: suspend (String) -> Trakt.accessToken? = { code ->
        withContext(Dispatchers.IO) { Trakt.pollDeviceCode(code) }
    },
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val waitForPoll: suspend (Long) -> Unit = { delay(it) }
) {
    private val app = context.applicationContext
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val current = MutableStateFlow<TraktLogin?>(null)
    val state = current.asStateFlow()
    private var request: Job? = null

    private fun stillCurrent(expected: TraktPreferences.State): Boolean {
        val account = TraktPreferences.state(app.resources, prefs)
        return account.canSignIn && account.signedIn == expected.signedIn && account.link == expected.link
    }

    fun cancel() {
        request?.cancel()
        request = null
        current.value = null
    }

    fun start(expected: TraktPreferences.State) {
        if (request?.isActive == true || !expected.canSignIn || !stillCurrent(expected)) return
        current.value = TraktLogin.Loading
        request = scope.launch {
            val result = try {
                authorize(expected)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Trakt.AccountLockedError) {
                TraktLogin.Failure(R.string.trakt_account_locked)
            } catch (_: Trakt.InvalidDeviceCodeResponseError) {
                TraktLogin.Failure(R.string.trakt_device_auth_invalid_code)
            } catch (_: Trakt.ServiceUnavailableError) {
                TraktLogin.Failure(R.string.trakt_device_auth_unavailable)
            } catch (_: Trakt.ForbiddenError) {
                TraktLogin.Failure(R.string.trakt_device_auth_denied)
            } catch (_: IOException) {
                TraktLogin.Failure(R.string.trakt_device_auth_unavailable)
            } catch (_: RuntimeException) {
                // A malformed response from the SDK must not crash Settings or expose the response.
                TraktLogin.Failure(R.string.trakt_device_auth_error)
            }
            currentCoroutineContext().ensureActive()
            current.value = result
        }
    }

    private suspend fun authorize(expected: TraktPreferences.State): TraktLogin? {
        val code = generate() ?: return TraktLogin.Failure(R.string.trakt_device_auth_unavailable)
        currentCoroutineContext().ensureActive()
        val url = code.verification_url.orEmpty().trim()
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri?.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null || url.length > 512 ||
            code.device_code.isNullOrBlank() || code.user_code.isNullOrBlank() || code.expires_in <= 0) {
            return TraktLogin.Failure(R.string.trakt_device_auth_invalid_code)
        }
        val deadline = now() + code.expires_in * 1000L
        current.value = TraktLogin.Waiting(url, code.user_code, deadline)
        // The SDK can still be blocked in a synchronous HTTP call when the code expires.
        val active = currentCoroutineContext().job
        val expiry = scope.launch {
            delay(code.expires_in * 1000L)
            if (active.isActive) {
                active.cancel()
                current.value = TraktLogin.Failure(R.string.trakt_device_auth_timeout)
            }
        }
        return try {
            awaitApproval(expected, code, deadline)
        } finally {
            expiry.cancel()
        }
    }

    private suspend fun awaitApproval(
        expected: TraktPreferences.State,
        code: Trakt.deviceCode,
        deadline: Long
    ): TraktLogin? {
        var interval = (code.interval.takeIf { it > 0 } ?: 5) * 1000L
        while (now() < deadline) {
            waitForPoll(minOf(interval, (deadline - now()).coerceAtLeast(0)))
            if (now() >= deadline) break
            if (!stillCurrent(expected)) return null
            val token = try {
                poll(code.device_code)
            } catch (e: Trakt.DeviceCodePollError) {
                when (e.status) {
                    429 -> {
                        interval += 5000L
                        continue
                    }
                    404, 410 -> break
                    418 -> return TraktLogin.Failure(R.string.trakt_device_auth_denied)
                    else -> return TraktLogin.Failure(R.string.trakt_device_auth_error)
                }
            } ?: continue
            // The synchronous HTTP call may finish after Back, expiry or a different login.
            currentCoroutineContext().ensureActive()
            if (now() >= deadline) break
            synchronized(Trakt::class.java) {
                if (!stillCurrent(expected)) return null
                Trakt.completeSignIn(app, token)
            }
            return TraktLogin.Connected
        }
        return TraktLogin.Failure(R.string.trakt_device_auth_timeout)
    }
}
