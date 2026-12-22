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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.core.net.toUri
import com.archos.environment.ArchosUtils
import com.archos.mediacenter.video.BuildConfig
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic

/** Shared by Classic, the TV settings pane and the launcher shortcuts. */
object AboutPreferences {
    const val VERSION_ROW = "preferences_version"
    const val VERSION = "nova_version"

    @JvmStatic
    fun version(context: Context, prefs: SharedPreferences): String =
        prefs.getString(VERSION, null)?.takeIf { it.isNotBlank() } ?: context.getString(R.string.APP_INFO)

    enum class Sponsorship {
        UNAVAILABLE, OPT_IN, AVAILABLE;

        fun canEnable(advanced: Boolean) = this == OPT_IN && advanced
        fun showLink(enabled: Boolean) = this == AVAILABLE || (this == OPT_IN && enabled)
    }

    @JvmStatic
    fun sponsorship(context: Context) = when {
        !BuildConfig.ENABLE_SPONSOR -> Sponsorship.UNAVAILABLE
        ArchosUtils.isInstalledfromPlayStore(context) -> Sponsorship.OPT_IN
        else -> Sponsorship.AVAILABLE
    }

    @JvmStatic
    fun showSponsorLink(context: Context, prefs: SharedPreferences) =
        sponsorship(context).showLink(prefs.getBoolean(Classic.KEY_ENABLE_SPONSOR, Classic.ENABLE_SPONSOR_DEFAULT))

    @JvmStatic
    fun openStore(context: Context) {
        val google = MiscUtils.isGooglePlayServicesAvailable(context)
        val store = if (google) "market://details?id=" else "amzn://apps/android?p="
        val web = if (google) "https://play.google.com/store/apps/details?id="
            else "https://www.amazon.com/gp/mas/dl/android?p="
        for (prefix in listOf(store, web)) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, (prefix + context.packageName).toUri()))
                return
            } catch (_: ActivityNotFoundException) {
                // Some TVs have neither the native store nor a browser.
            } catch (_: SecurityException) {
                // A restricted profile may block the store.
            }
        }
        Toast.makeText(context, R.string.status_unavailable, Toast.LENGTH_SHORT).show()
    }
}
