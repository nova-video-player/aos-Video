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
import androidx.lifecycle.SavedStateHandle
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.ui.data.VideoDetailsBaseResult
import com.archos.mediacenter.video.ui.data.VideoDetailsProbeResult
import com.archos.mediacenter.video.ui.data.VideoDetailsRepository
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.model.VideoSubtitlesState
import com.archos.mediacenter.video.ui.model.VideoTechnicalSpecsState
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
class VideoSelectionTest {
    @Test fun lateWatchedChangeCannotReopenPreviousVersion() = switchDuringWrite(false)

    @Test fun lateUnindexCannotDismissAnotherVersion() = switchDuringWrite(true)

    private fun switchDuringWrite(unindex: Boolean) = runBlocking {
        val repository = mock(VideoDetailsRepository::class.java)
        val model = VideoDetailsViewModel(RuntimeEnvironment.getApplication(), SavedStateHandle(), repository)
        val ids = listOf(1L, 2L)
        val files = ids.map { id ->
            val file = mock(Video::class.java)
            `when`(file.id).thenReturn(id)
            `when`(repository.probeMetadataAndSubtitles(file, false)).thenReturn(
                VideoDetailsProbeResult(VideoTechnicalSpecsState(), VideoSubtitlesState(), null, 0, false)
            )
            val state = VideoDetailsUiState(isLoading = false, videoId = id)
            `when`(repository.loadBaseDetails(id, if (id == 1L) emptyList() else ids)).thenAnswer {
                assertNull(model.currentPlaybackVideo())
                VideoDetailsBaseResult(state, file, ids, false, false)
            }
            file
        }
        if (unindex) {
            `when`(repository.unindexVideo(files.first())).thenAnswer { model.selectVersion(2L) }
        } else {
            `when`(repository.toggleWatched(files.first())).thenAnswer { model.selectVersion(2L) }
        }
        model.loadFromRoute(1L)
        assertSame(files.first(), model.currentPlaybackVideo())
        if (unindex) model.unindexVideo { fail("Unexpected navigation") } else model.toggleWatched()
        assertSame(files.last(), model.currentPlaybackVideo())
        assertEquals(2L, model.uiState.value.videoId)
        assertEquals(1, model.dataRevision.value)
    }
}
