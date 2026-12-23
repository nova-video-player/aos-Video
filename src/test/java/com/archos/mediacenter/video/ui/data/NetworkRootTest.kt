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
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.samba.Share
import com.archos.mediacenter.filecoreextension.UriUtils
import com.archos.mediacenter.utils.ShortcutDbAdapter
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.ShortcutDb
import com.archos.mediacenter.video.leanback.adapter.`object`.GenericNetworkShortcut
import com.archos.mediacenter.video.leanback.adapter.`object`.NetworkShortcut
import com.archos.mediacenter.video.leanback.filebrowsing.ListingActivity
import com.archos.mediacenter.video.ui.navigation.manualListing
import com.archos.mediacenter.video.ui.navigation.networkListing
import com.archos.mediaprovider.video.NetworkAutoRefresh
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NetworkRootTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test
    fun serversKeepIdentityAcrossNamesAndOnlyExpireAtEndOfPass() {
        val ip = Share("", "smb://192.0.2.9:1445/", "")
        val named = Share("Studio", ip.address, "WORKGROUP")
        val other = Share("Archive", "smb://192.0.2.7/", "")
        val pass = SmbPass(emptyList())
        val first = pass.update(sequenceOf(ip)).single()
        val cards = pass.update(sequenceOf(named, other, ip))
        assertEquals(listOf("Archive", "Studio"), cards.map { it.name })
        assertEquals(first.key, cards.last().key)
        assertEquals("smb://Studio:1445/", cards.last().uri.toString())
        val next = SmbPass(pass.finish())
        assertEquals(cards, next.update(sequenceOf(ip)))
        assertEquals(listOf(cards.last()), next.finish())
        assertTrue(SmbPass(cards).finish().isEmpty())
    }

    @Test
    fun folderRowsUseIndependentDatabasesAndRefreshAfterRemoval() = runBlocking {
        val repo = NetworkRootRepository(app)
        val indexed = ShortcutDbAdapter.VIDEO
        val saved = ShortcutDb.STATIC
        val uri = Uri.parse("webdavs://media.example.org/Movies/")
        assertEquals(NetworkFolders(), repo.folders())
        assertTrue(indexed.addShortcut(app, ShortcutDbAdapter.Shortcut("Films", uri.toString())))
        assertTrue(saved.insertShortcut(app, uri, "Archive", null))
        val rows = repo.folders()
        val movie = rows.indexed.single()
        val archive = rows.shortcuts.single()
        assertTrue(movie.indexed)
        assertTrue(movie.rescan)
        assertFalse(archive.indexed)
        assertFalse(archive.rescan)
        assertTrue(movie.shortcut is NetworkShortcut)
        assertTrue(archive.shortcut is GenericNetworkShortcut)
        assertEquals("Films", movie.shortcut.name)
        assertEquals("Archive", archive.shortcut.name)
        assertFalse(movie.key == archive.key)
        // Change the three options in the same database session as the menu.
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        try {
            indexed.setRescanShortcut(app, false, "Films")
            prefs.edit().putInt(NetworkAutoRefresh.AUTO_RESCAN_PERIOD, 6 * 60 * 60 * 1000).apply()
            NetworkAutoRefresh.setAutoRescanAtStart(app, true)
            val refreshed = repo.folders()
            assertFalse(refreshed.indexed.single().rescan)
            assertTrue(refreshed.scanAtStartup)
            assertEquals(app.getString(R.string.scheduled_rescan_period_every_six_hours), refreshed.schedule)
        } finally {
            prefs.edit().remove(NetworkAutoRefresh.AUTO_RESCAN_PERIOD).apply()
            NetworkAutoRefresh.setAutoRescanAtStart(app, false)
        }
        assertTrue(indexed.deleteShortcut(app, movie.shortcut.id))
        assertTrue(repo.folders().indexed.isEmpty())
        assertTrue(saved.removeShortcut(app, archive.shortcut.id))
        assertEquals(NetworkFolders(), repo.folders())
    }

    @Test
    fun manualConnectionUsesTheValidatedProtocolAndEscapesPathDelimiters() {
        val schemes = listOf("ftp", "sftp", "ftps", "sshj", "smb", "smbj", "webdav", "webdavs")
        for (scheme in schemes) {
            val root = Uri.parse("$scheme://[2001:db8::4]:1234/Films%232/")
            val intent = manualListing(app, UriUtils.getUriType(root), "2001:db8::4", 1234, "Films#2/")
            assertEquals(root, IntentCompat.getParcelableExtra(intent, ListingActivity.EXTRA_ROOT_URI, Uri::class.java))
            assertEquals("Films#2", intent.getStringExtra(ListingActivity.EXTRA_ROOT_NAME))
            assertEquals(ListingActivity.getActivityForUri(root).name, intent.component?.className)
            assertTrue(intent.getBooleanExtra(ListingActivity.EXTRA_CREDENTIALS_JUST_PROVIDED, false))
        }
        val server = networkListing(app, Uri.parse("upnp://42/0"), "Home")
        assertFalse(server.hasExtra(ListingActivity.EXTRA_CREDENTIALS_JUST_PROVIDED))
        assertEquals("Home", server.getStringExtra(ListingActivity.EXTRA_ROOT_NAME))
    }
}
