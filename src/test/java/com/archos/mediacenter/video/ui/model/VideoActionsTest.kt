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
package com.archos.mediacenter.video.ui.model

import com.archos.mediacenter.video.ui.model.PlaybackMode.*
import com.archos.mediacenter.video.ui.model.VideoManagementAction.*
import org.junit.Assert.*
import org.junit.Test

class VideoActionsTest {
    private val source = VideoDetailsUiState(isSourceReady = true, videoId = 1, isLoading = false)

    @Test fun firstButtonAndMediaKeySharePlaybackMode() {
        val local = source.copy(canResumeLocal = true)
        val remote = source.copy(canResumeRemote = true)
        val both = local.copy(canResumeRemote = true)
        val distinct = both.copy(hasDistinctResumePositions = true)
        assertEquals(listOf(FROM_START), source.actions.playback)
        assertEquals(listOf(DEFAULT, FROM_START), local.actions.playback)
        assertEquals(listOf(DEFAULT, FROM_START), both.actions.playback)
        assertEquals(listOf(REMOTE_RESUME, FROM_START), remote.actions.playback)
        assertEquals(REMOTE_RESUME, remote.actions.primaryPlayback)
        assertEquals(listOf(LOCAL_RESUME, REMOTE_RESUME, FROM_START), distinct.actions.playback)
    }

    @Test fun previewsAndUnavailableFilesHaveNoTarget() {
        val file = source.copy(isIndexed = true, canDelete = true, canResumeLocal = true)
        for (state in listOf(file.copy(isSourceReady = false), file.copy(isMissing = true), file.copy(isLoading = true))) {
            assertNull(state.actions.primaryPlayback)
            assertFalse(state.actions.canDelete)
            assertTrue(state.actions.management.isEmpty())
        }
    }

    @Test fun managementCapabilitiesFollowIndexingAndScraperState() {
        val indexed = source.copy(isIndexed = true)
        val scraped = indexed.copy(hasScraperData = true, canDelete = true)
        assertEquals(listOf(ADD_TO_LIST, UNSCRAP, UNINDEX, DELETE), scraped.actions.management)
        assertEquals(listOf(SCRAP, UNINDEX), indexed.actions.management)
        assertEquals(listOf(INDEX, DELETE), source.copy(canDelete = true).actions.management)
        assertEquals(listOf(INDEX), source.actions.management)
    }
}
