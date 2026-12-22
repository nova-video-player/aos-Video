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
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInfo
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.tv.SettingsRow
import com.archos.mediacenter.video.ui.tv.SettingsSection
import com.archos.mediacenter.video.ui.tv.rows
import com.archos.mediacenter.video.utils.AboutPreferences
import com.archos.mediacenter.video.utils.AboutPreferences.Sponsorship
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AboutPreferencesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val repo = SettingsRepository(app)

    @Test
    fun aboutUsesTheInstalledVersionAndClassicCreditsInOrder() {
        assertEquals(app.getString(R.string.APP_INFO), repo.snapshot().version)
        prefs.edit().putString(AboutPreferences.VERSION, "Nova v1.2.3").apply()
        val state = repo.snapshot().copy(sponsorship = Sponsorship.UNAVAILABLE)
        assertEquals("Nova v1.2.3", state.version)
        val rows = SettingsSection.ABOUT.rows(state)
        assertEquals(listOf(AboutPreferences.VERSION_ROW, Classic.KEY_VIDEO_OS, Classic.KEY_TMDB, Classic.KEY_TRAKT,
            Classic.KEY_LICENCES, Classic.KEY_ABOUT_CATEGORY, "classic"), rows.map { it.id })
        assertEquals(R.string.version_open_store_summary, rows.first().summary)
        assertEquals(listOf(R.drawable.os_banner, R.drawable.tmdb_banner, R.drawable.trakt_banner),
            rows.filterIsInstance<SettingsRow.Credit>().map { it.logo })
    }

    @Test
    fun sponsorshipRequiresBuildSupportAndPlayInstallationsRequireOptIn() {
        val toggle = SettingsToggle.SPONSOR
        val link = SettingsRow.Sponsor.id
        fun rows(policy: Sponsorship, advanced: Boolean, enabled: Boolean) =
            SettingsSection.ABOUT.rows(repo.snapshot().copy(sponsorship = policy, advanced = advanced,
                enabled = if (enabled) setOf(toggle) else emptySet()))
                .map { it.id }.filter { it == toggle.key || it == link }
        assertTrue(rows(Sponsorship.UNAVAILABLE, true, true).isEmpty())
        assertTrue(rows(Sponsorship.OPT_IN, false, false).isEmpty())
        assertEquals(listOf(toggle.key), rows(Sponsorship.OPT_IN, true, false))
        assertEquals(listOf(toggle.key, link), rows(Sponsorship.OPT_IN, true, true))
        assertEquals(listOf(link), rows(Sponsorship.OPT_IN, false, true))
        assertEquals(listOf(link), rows(Sponsorship.AVAILABLE, true, false))
        repo.setEnabled(toggle, true)
        assertFalse(prefs.contains(toggle.key))
    }

    @Test
    fun licenseLinksMatchEveryClassicPreferenceWithoutWritingDefaults() {
        val before = prefs.all.toMap()
        val licenses = repo.snapshot().definitions.licenses
        val urls = mutableListOf<String>()
        app.resources.getXml(R.xml.preferences_licences).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "intent") {
                    urls.add(xml.getAttributeValue("http://schemas.android.com/apk/res/android", "data"))
                }
            }
        }
        assertEquals(urls, licenses.map { it.value })
        assertEquals("FFmpeg", licenses.first().label)
        assertEquals("LGPL v2.1", licenses.first().summary)
        assertEquals(urls.size, urls.distinct().size)
        assertTrue(licenses.all { it.label.isNotBlank() && !it.summary.isNullOrBlank() })
        assertEquals(before, prefs.all)
    }

    @Test
    fun storeUsesTheInstalledPackageAndFallsBackToTheMatchingWebsite() {
        val attempts = mutableListOf<String>()
        val context = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                assertEquals(Intent.ACTION_VIEW, intent.action)
                attempts.add(intent.dataString!!)
                if (intent.scheme != "https") throw ActivityNotFoundException()
            }
        }
        AboutPreferences.openStore(context)
        assertEquals(listOf("amzn://apps/android?p=${app.packageName}",
            "https://www.amazon.com/gp/mas/dl/android?p=${app.packageName}"), attempts)
        attempts.clear()
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "com.google.android.gms" })
        AboutPreferences.openStore(context)
        assertEquals(listOf("market://details?id=${app.packageName}",
            "https://play.google.com/store/apps/details?id=${app.packageName}"), attempts)
    }
}
