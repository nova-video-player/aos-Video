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
import com.archos.mediascraper.ScraperImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ArtworkRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val repository = ArtworkRepository(context)
    private val image = mock(ScraperImage::class.java).also {
        `when`(it.id).thenReturn(11L)
        `when`(it.remoteId).thenReturn(10L)
    }

    @Test fun failedDownloadNeverSetsDefault() = runBlocking {
        assertNull(repository.save(image))
        verify(image, never()).setAsDefault(context)
        Unit
    }

    @Test fun failedProviderWriteDoesNotReportSuccess() = runBlocking {
        val file = File(context.cacheDir, "local.jpg").apply { writeText("image") }
        `when`(image.download(context)).thenReturn(true)
        `when`(image.largeFileF).thenReturn(file)
        `when`(image.setAsDefault(context)).thenReturn(false, true)
        assertNull(repository.save(image))
        assertEquals(file, repository.save(image))
    }

    @Test(expected = CancellationException::class)
    fun propagatesCancellation() = runBlocking {
        `when`(image.download(context)).thenThrow(CancellationException())
        repository.save(image)
        Unit
    }
}
