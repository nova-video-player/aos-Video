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
package com.archos.mediacenter.video.ui.viewmodel

import android.app.Application
import android.net.Uri
import com.archos.mediacenter.video.ui.data.canDownload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DownloadViewModelTest {
    @Test fun onlyFileSharesCanBeDownloaded() {
        for (scheme in listOf("smb", "smbj", "sftp", "ftp", "ftps", "sshj", "webdav", "webdavs")) {
            assertTrue(scheme, Uri.parse("$scheme://nas/film.mkv").canDownload())
        }
        for (scheme in listOf("upnp", "UPNP", "https", "file", "content", "magnet")) {
            assertFalse(scheme, Uri.parse("$scheme://host/film.mkv").canDownload())
        }
        assertFalse(Uri.EMPTY.canDownload())
    }

    @Test fun cancelBeforeConnectionClearsThePendingBatch() {
        val downloads = DownloadViewModel(RuntimeEnvironment.getApplication())
        val uri = Uri.parse("smb://nas/videos/film.mkv")
        downloads.download(listOf(uri, Uri.parse("file:///local.mkv")))
        assertNull(downloads.progress.value)
        downloads.download(listOf(uri, uri))
        val pending = DownloadProgress("film.mkv", 1, 1)
        assertEquals(pending, downloads.progress.value)
        downloads.download(listOf(Uri.parse("smb://nas/other.mkv")))
        assertEquals(pending, downloads.progress.value)
        downloads.cancel()
        assertNull(downloads.progress.value)
    }

    @Test fun unknownAndLargeTransfersHaveSafeProgress() {
        val file = DownloadProgress("film.mkv", 1, 1)
        assertNull(file.fraction)
        assertEquals(0.5f, file.copy(bytes = 3_000_000_000L, total = 6_000_000_000L).fraction)
        assertEquals(1f, file.copy(bytes = 101, total = 100).fraction)
    }
}
