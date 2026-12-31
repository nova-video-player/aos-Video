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
import android.content.Intent
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.samba.SambaDiscovery
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.TorrentObserverService
import com.archos.mediacenter.video.ui.model.SettingsSection
import com.archos.mediacenter.video.ui.model.rows
import com.archos.mediacenter.video.utils.FolderPicker
import com.archos.mediacenter.video.utils.NetworkPreferences
import com.archos.mediacenter.video.utils.TorrentBlocklist
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import com.archos.mediascraper.AutoScrapeService
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NetworkPreferencesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val repo = SettingsRepository(app)

    @Test
    fun smbjDisablesTheLegacySwitchWithoutOverwritingIt() {
        repo.setEnabled(SettingsToggle.SMBJ, true)
        assertTrue(Classic.KEY_SMB2 in repo.snapshot().disabledKeys)
        repo.setEnabled(SettingsToggle.SMB2, false)
        assertFalse(prefs.contains(Classic.KEY_SMB2))
        repo.setEnabled(SettingsToggle.SMBJ, false)
        assertFalse(Classic.KEY_SMB2 in repo.snapshot().disabledKeys)
        assertTrue(SettingsToggle.SMB2 in repo.snapshot().enabled)
        repo.setEnabled(SettingsToggle.SMB2, false)
        assertFalse(prefs.getBoolean(Classic.KEY_SMB2, true))
        repo.setEnabled(SettingsToggle.MOBILE_VPN, true)
        assertTrue(prefs.getBoolean(app.getString(R.string.preferences_network_mobile_vpn_key), false))
    }

    @Test
    fun discoverySeesNewFlagsOnlyAfterAnAllowedChange() {
        val discovery = Mockito.mock(SambaDiscovery::class.java)
        Mockito.mockStatic(CustomApplication::class.java).use { application ->
            application.`when`<SambaDiscovery> { CustomApplication.getSambaDiscovery() }.thenReturn(discovery)
            Mockito.doAnswer {
                assertTrue(prefs.getBoolean(Classic.KEY_SMB_DISABLE_UDP_DISCOVERY, false))
                null
            }.`when`(discovery).notifyPrefChange()
            fun keys() = SettingsSection.NETWORK.rows(repo.snapshot()).map { it.id }
            val advanced = listOf(SettingsToggle.DISABLE_TCP, SettingsToggle.DISABLE_MDNS)
            assertEquals(14, keys().size)
            for (setting in advanced) {
                assertFalse(setting.key in keys())
                repo.setEnabled(setting, true)
                assertFalse(prefs.contains(setting.key))
            }
            Mockito.verifyNoInteractions(discovery)
            repo.setEnabled(SettingsToggle.DISABLE_UDP, true)
            repo.setEnabled(SettingsToggle.DISABLE_UDP, true)
            Mockito.verify(discovery).notifyPrefChange()
            prefs.edit().putBoolean(Classic.KEY_ADVANCED_VIDEO_ENABLED, true).apply()
            assertEquals(16, keys().size)
            for (setting in advanced) {
                assertTrue(setting.key in keys())
                repo.setEnabled(setting, true)
                assertTrue(prefs.getBoolean(setting.key, false))
            }
            Mockito.verify(discovery, Mockito.times(3)).notifyPrefChange()
        }
    }

    @Test
    fun rescanDeduplicatesLocalRootsAndRetriesOnlyMissingDescriptions() {
        val paths = NetworkPreferences.scanPaths(listOf("/storage/a", "file:///storage/a",
            "/storage/USB #2", "file:///storage/SD%20Card", "smb://nas/share", ""))
        assertEquals(listOf("/storage/a", "/storage/USB #2", "/storage/SD Card"), paths)
        val intent = NetworkPreferences.retryUnmatched(app)
        assertEquals(AutoScrapeService.RESCAN_EVERYTHING, intent.action)
        assertFalse(intent.getBooleanExtra(AutoScrapeService.RESCAN_EVERYTHING, true))
        assertTrue(intent.getBooleanExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, false))
    }

    @Test
    fun folderPickerKeepsTheLastDirectoryOnInvalidOrMissingResults() {
        val selected = app.filesDir.absolutePath
        fun result(path: String) = Intent().putExtra(FolderPicker.EXTRA_SELECTED_FOLDER, path)
        assertTrue(NetworkPreferences.saveDirectory(app, result(selected)))
        assertFalse(NetworkPreferences.saveDirectory(app, result("$selected/absent")))
        assertFalse(NetworkPreferences.saveDirectory(app, null))
        assertEquals(selected, repo.snapshot().torrent.path)
        assertEquals(selected, NetworkPreferences.folderIntent(app).getStringExtra(FolderPicker.EXTRA_CURRENT_SELECTION))
    }

    @Test
    fun blocklistRefreshPreservesUrlAndRejectsErrorPages() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val plain = "sample:192.0.2.0-192.0.2.255"
        val query = "list=a%26b&format=ip"
        server.createContext("/filters") { exchange ->
            val html = exchange.requestURI.rawQuery != query
            val bytes = (if (html) "<html>error</html>" else plain).toByteArray()
            exchange.responseHeaders.add("Content-Type", if (html) "text/html" else "text/plain")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val root = "http://127.0.0.1:${server.address.port}"
            val url = "$root/filters?$query"
            assertEquals(R.string.blocklist_success, TorrentBlocklist.download(app, url))
            assertEquals(R.string.blocklist_invalid, TorrentBlocklist.download(app, "$root/filters"))
            assertEquals(R.string.blocklist_file_not_found, TorrentBlocklist.download(app, "$root/missing"))
            assertEquals(url, repo.snapshot().torrent.blocklistUrl)
            assertEquals(plain, app.getFileStreamPath(TorrentObserverService.BLOCKLIST).readText())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun cancellingDuringCopyPreservesTheInstalledBlocklistAndUrl() = runBlocking {
        val file = app.getFileStreamPath(TorrentObserverService.BLOCKLIST)
        val original = "https://example.org/installed"
        TorrentBlocklist.install(app, original, "installed".byteInputStream())
        val update = launch {
            val stream = object : ByteArrayInputStream("replacement".toByteArray()) {
                override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                    this@launch.cancel()
                    return super.read(bytes, offset, length)
                }
            }
            TorrentBlocklist.install(app, "https://example.org/new", stream)
        }
        update.join()
        assertTrue(update.isCancelled)
        assertEquals("installed", file.readText())
        assertEquals(original, repo.snapshot().torrent.blocklistUrl)
    }

    @Test
    fun blocklistReplacesOnlyAfterACompleteDownload() = runBlocking {
        val file = app.getFileStreamPath(TorrentObserverService.BLOCKLIST)
        val url = "https://example.org/filters"
        val plain = "sample:192.0.2.0-192.0.2.255"
        val compressed = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(plain.toByteArray()) }
        }.toByteArray()
        assertEquals(R.string.blocklist_success, TorrentBlocklist.install(app, url, plain.byteInputStream()))
        assertEquals(plain, file.readText())
        assertEquals(R.string.blocklist_empty, TorrentBlocklist.download(app, ""))
        assertEquals(R.string.blocklist_invalid, TorrentBlocklist.download(app, "file:///tmp/list"))
        assertEquals(R.string.blocklist_invalid, TorrentBlocklist.install(app, "invalid", "".byteInputStream()))
        try {
            TorrentBlocklist.install(app, "truncated", compressed.copyOf(compressed.size - 4).inputStream())
            throw AssertionError("Truncated gzip was accepted")
        } catch (_: IOException) {
            assertEquals(plain, file.readText())
            assertEquals(url, repo.snapshot().torrent.blocklistUrl)
        }
        assertEquals(R.string.blocklist_success, TorrentBlocklist.install(app, "$url.gz", compressed.inputStream()))
        repo.refreshBlocklist()
        assertTrue(repo.snapshot().torrent.loaded)
        assertEquals("$url.gz", repo.snapshot().torrent.blocklistUrl)
        assertEquals(plain, file.readText())
    }
}
