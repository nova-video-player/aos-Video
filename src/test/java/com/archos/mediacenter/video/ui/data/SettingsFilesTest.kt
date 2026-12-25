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

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.navigation.diagnosticIntent
import com.archos.mediacenter.video.ui.tv.isWebPage
import com.archos.mediacenter.video.utils.MediaLibraryBackupService
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsFilesTest {
    private val app = RuntimeEnvironment.getApplication()
    private val root = File(app.filesDir, "storage").apply { mkdirs() }
    private var mounted = true
    private val files = SettingsFiles(app) { if (mounted) listOf(root.path) else emptyList() }

    @Test
    fun onlyMountedDirectoriesCanReplaceTheSavedPath() = runBlocking {
        val chosen = File(root, "alpha").apply { mkdirs() }
        val other = File(root, "Bravo").apply { mkdirs() }
        File(root, "movie.mp4").writeText("fixture")
        assertEquals(listOf(root), files.list(null)?.folders)
        assertEquals(listOf(chosen, other), files.list(root)?.folders)
        assertTrue(files.select(chosen))
        assertFalse(files.select(root.parentFile!!))
        mounted = false
        assertNull(files.list(other))
        assertFalse(files.select(other))
        assertEquals(chosen, NetworkPreferences.downloadDirectory(PreferenceManager.getDefaultSharedPreferences(app)))
    }

    @Test
    fun restoreChecksTheReviewedArchiveAgainBeforeStartingTheService() = runBlocking {
        val file = requireNotNull(MetadataPreferences.backupFile(app))
        assertEquals(BackupCheck.Unavailable(R.string.media_library_no_backup_found), files.backup())
        file.writeText("interrupted export")
        assertEquals(BackupCheck.Unavailable(R.string.media_library_import_error), files.backup())
        fun backup(contents: String) {
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry("db_version.txt"))
                it.write("1".toByteArray())
                it.putNextEntry(ZipEntry("media.db"))
                it.write(contents.toByteArray())
            }
        }
        backup("original")
        val first = files.backup() as BackupCheck.Ready
        backup("a different archive")
        assertFalse(files.restore(first.backup))
        assertNull(shadowOf(app).nextStartedService)
        assertTrue(files.restore((files.backup() as BackupCheck.Ready).backup))
        val intent = shadowOf(app).nextStartedService
        assertEquals(MediaLibraryBackupService.ACTION_IMPORT, intent.action)
        assertEquals(file.path, intent.getStringExtra(MediaLibraryBackupService.EXTRA_IMPORT_FILE))
    }

    @Test
    fun diagnosticsUseAPrivateSingleFileZipAndAReadOnlyGrant() {
        val database = app.getDatabasePath("media.db")
        database.parentFile!!.mkdirs()
        database.writeText("test database")
        app.getDatabasePath("credentials_db").writeText("do not share")
        val zip = runBlocking { requireNotNull(files.diagnosticZip()) }
        assertEquals(File(app.cacheDir, "diagnostics"), zip.parentFile)
        ZipFile(zip).use {
            assertEquals(1, it.size())
            assertEquals("test database", it.getInputStream(it.getEntry("media.db")).bufferedReader().readText())
        }
        Robolectric.buildActivity(Activity::class.java).use { controller ->
            val intent = controller.setup().get().diagnosticIntent(zip)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertEquals("application/zip", intent.type)
            assertEquals("content", intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.scheme)
        }
    }

    @Test
    fun diagnosticGestureRequiresSixClicksAndResets() {
        val clicks = MetadataPreferences.DebugClicks()
        repeat(5) { assertFalse(clicks.triggered()) }
        assertTrue(clicks.triggered())
        assertFalse(clicks.triggered())
    }

    @Test
    fun viewerAcceptsSettingsLinksAndBlocksNonWebNavigation() {
        val links = SettingsDefinitions(app.resources).licenses.map { it.value } + app.getString(R.string.sponsor_url)
        links.forEach { assertTrue(it, isWebPage(Uri.parse(it))) }
        listOf("file:///data", "javascript:void(0)", "http://example.org", "content://provider/path",
            "https://name@example.org", "intent://example.org", "https:/nohost").forEach {
            assertFalse(it, isWebPage(Uri.parse(it)))
        }
    }
}
