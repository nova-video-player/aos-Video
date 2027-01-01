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
package com.archos.mediacenter.video.utils

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Resources
import android.text.BidiFormatter
import android.view.View
import android.widget.Toast
import androidx.preference.PreferenceManager
import com.archos.mediacenter.utils.trakt.Trakt
import com.archos.mediacenter.utils.trakt.TraktService
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic

/** Shared account status and service commands. Reading a summary never starts a sync. */
object TraktPreferences {
    private const val LAST_SYNC = "trakt_last_sync"
    private const val LOCKED = "trakt_account_locked"
    // Read the existing link ID without calling playbackAccount(), which creates one on legacy installs.
    private const val LINK = "trakt_playback_account"

    enum class Action(val key: String) {
        SIGN_IN(Classic.KEY_TRAKT_SIGNIN),
        PUSH("trakt_force_push"),
        PULL("trakt_force_pull"),
        SIGN_OUT(Classic.KEY_TRAKT_WIPE)
    }

    /** The local link ID survives token rotation. Neither OAuth token enters screen state. */
    data class State(
        val signedIn: Boolean,
        val canSignIn: Boolean,
        val summary: String,
        val link: String?
    )

    @JvmStatic
    fun observes(key: String) = when (key) {
        Trakt.KEY_TRAKT_ACCESS_TOKEN, LINK, LOCKED, LAST_SYNC,
        TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS,
        TraktService.PREFERENCE_TRAKT_SKIPPED_NO_DURATION,
        TraktService.PREFERENCE_TRAKT_SKIPPED_NO_METADATA -> true
        else -> false
    }

    @JvmStatic
    fun state(res: Resources, prefs: SharedPreferences): State {
        val signedIn = Trakt.getAccessTokenFromPreferences(prefs) != null
        val status = prefs.getInt(TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS, -1)
        val authError = status == TraktService.SYNC_STATUS_ERROR_AUTH
        val summary = when {
            Trakt.isAccountLocked(prefs) || status == TraktService.SYNC_STATUS_ERROR_ACCOUNT_LOCKED ->
                res.getString(R.string.trakt_sync_status_error_locked)
            authError -> res.getString(R.string.trakt_sync_status_error_auth)
            !signedIn -> res.getString(R.string.trakt_signin_summary)
            else -> {
                val detail = when (status) {
                    TraktService.SYNC_STATUS_ERROR_NETWORK -> res.getString(R.string.trakt_sync_status_error_network)
                    TraktService.SYNC_STATUS_ERROR -> res.getString(com.archos.medialib.R.string.trakt_toast_syncing_error)
                    else -> lastSync(res, prefs)
                }
                res.getString(R.string.trakt_signin_summary_logged_sync, detail)
            }
        }
        return State(signedIn, !signedIn || authError, summary, if (signedIn) prefs.getString(LINK, null) else null)
    }

    private fun lastSync(res: Resources, prefs: SharedPreferences): String {
        val last = prefs.getLong(LAST_SYNC, 0)
        if (last == 0L) return res.getString(R.string.trakt_sync_status_never)
        val seconds = System.currentTimeMillis() / 1000 - last
        val (unit, quantity) = when {
            seconds < 3600 -> R.plurals.trakt_sync_elapsed_minutes to (seconds / 60).coerceAtLeast(1).toInt()
            seconds < 86400 -> R.plurals.trakt_sync_elapsed_hours to (seconds / 3600).toInt()
            else -> R.plurals.trakt_sync_elapsed_days to (seconds / 86400).toInt()
        }
        val isRtl = res.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val elapsed = BidiFormatter.getInstance(isRtl).unicodeWrap(res.getQuantityString(unit, quantity, quantity))
        val duration = prefs.getInt(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_DURATION, 0)
        val metadata = prefs.getInt(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_METADATA, 0)
        return when {
            duration > 0 && metadata > 0 ->
                res.getString(R.string.trakt_sync_status_ok_both_skipped, elapsed, duration, metadata)
            duration > 0 -> res.getString(R.string.trakt_sync_status_ok_skipped, elapsed, duration)
            metadata > 0 -> res.getString(R.string.trakt_sync_status_ok_meta_skipped, elapsed, metadata)
            else -> res.getString(R.string.trakt_sync_status_ok, elapsed)
        }
    }

    @JvmStatic
    fun signInIntent(context: Context) = Intent(context, TraktDeviceAuthActivity::class.java)

    /** Recheck preferences at confirmation, even if a link change has not reached Compose yet. */
    fun perform(context: Context, action: Action, expected: State) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val current = state(context.resources, prefs)
        if (current.signedIn != expected.signedIn || current.link != expected.link) return
        when (action) {
            Action.SIGN_IN -> if (current.canSignIn) context.startActivity(signInIntent(context))
            Action.PUSH, Action.PULL -> transfer(context, action)
            Action.SIGN_OUT -> if (current.signedIn) {
                Trakt.wipePreferences(prefs, false)
                clearLocalLink(context)
            }
        }
    }

    @JvmStatic
    fun transfer(context: Context, action: Action): Boolean {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (!Trakt.isTraktV2Enabled(context, prefs)) return false
        val client = TraktService.Client(context, null, false)
        when (action) {
            Action.PUSH -> client.forcePush()
            Action.PULL -> client.forcePull()
            else -> return false
        }
        Toast.makeText(context, R.string.trakt_toast_syncing, Toast.LENGTH_SHORT).show()
        return true
    }

    @JvmStatic
    fun sync(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (Trakt.isTraktV2Enabled(context, prefs)) TraktService.Client(context, null, false).sync(0)
    }

    @JvmStatic
    fun clearLocalLink(context: Context) {
        TraktService.Client(context, null, false).wipe()
    }
}
