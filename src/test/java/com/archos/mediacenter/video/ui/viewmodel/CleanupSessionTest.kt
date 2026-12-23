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

import com.archos.mediacenter.video.ui.data.*
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import org.junit.Assert.*
import org.junit.Test

class CleanupSessionTest {
    private val copies = (1L..3L).map { id ->
        val file = DuplicateFile(id, "$id.mkv", "/video", "2 GB", "90 min", emptyList())
        val track = AudioTrackInfo("EAC3", 4, "5.1", 60)
        val profile = VideoQualityProfile("FHD", 3, "HEVC", 4, track, false, 100, 1)
        val info = if (id == 3L) CopyAnalysis(id, 0, problem = CleanupReason.UNREACHABLE)
            else CopyAnalysis(id, id * 100, profile, 5400000, listOf(CleanupAudio("en", track)))
        CheckedCopy(file, info)
    }
    private val group = DuplicateGroup("one",
        HomeVideoItem(1, "Movie", "", "", 2020, 0f, null, null, 0f, false, null),
        false, copies.map { it.file })
    private val ready = CleanupReview(group, copies).rank(RetentionSettings())

    @Test fun waitForAllCopiesBeforeSelectingOrAcceptingChanges() {
        val partial = CleanupReview(group, copies.take(2)).rank(RetentionSettings())
        assertFalse(partial.ready)
        assertTrue(partial.selected.isEmpty())
        assertSame(partial, partial.toggle(2))
        assertEquals(setOf(2L), ready.selected)
        assertEquals(200L, ready.bytes)
        assertTrue(ready.canDelete)
        assertSame(ready, ready.toggle(1))
        assertSame(ready, ready.toggle(3))
        val unchanged = ready.toggle(2)
        assertTrue(unchanged.selected.isEmpty())
        assertFalse(unchanged.canDelete)
        assertEquals(setOf(1L), unchanged.toggle(1).selected)
    }

    @Test fun selectionsStayWithTheirTitleAndExpireOnRetryOrRefresh() {
        val session = CleanupSession()
        session.put(ready.toggle(2))
        session.put(ready.copy(group = group.copy(key = "two")))
        val reviews = session.reviews
        assertTrue(reviews.value.getValue("one").selected.isEmpty())
        assertEquals(setOf(2L), reviews.value.getValue("two").selected)
        session.forget("two")
        assertEquals(setOf("one"), reviews.value.keys)
        session.invalidate()
        assertTrue(reviews.value.isEmpty())
    }

    @Test fun policyChangeReusesMeasurementsAndProtectsUnmatchedTiers() {
        val session = CleanupSession()
        session.put(ready)
        session.rerank(RetentionSettings(RetentionPolicy.CUSTOM, setOf(4)))
        val unmatched = session.reviews.value.getValue("one")
        assertSame(copies, unmatched.copies)
        assertFalse(unmatched.canDelete)
        assertSame(unmatched, unmatched.toggle(2))
        session.rerank(RetentionSettings())
        assertEquals(ready, session.reviews.value.getValue("one"))
    }
}
