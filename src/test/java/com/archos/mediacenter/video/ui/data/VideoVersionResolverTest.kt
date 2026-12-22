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

import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class VideoVersionResolverTest {
    @Test
    fun keepsFocusOrderWhenAnotherCopyAppears() {
        val files = listOf(1L, 2L, 3L).map { id ->
            mock(Video::class.java).also { `when`(it.id).thenReturn(id) }
        }
        val ordered = VideoVersionResolver.orderSiblingVersions(files, listOf(2L, 1L))
        assertEquals(listOf(2L, 1L, 3L), ordered.map { it.id })
    }

    @Test
    fun resolutionSkipsCodecParsingAndPreservesResumeAndWatchedRules() {
        data class Copy(val id: Int, val key: Long, val rank: Int, val resume: Int, val last: Long)
        val parsed = mutableListOf<Int>()
        fun choose(vararg copies: Copy) = VideoVersionResolver.selectVersions(
            candidates = copies.toList(),
            keySelector = { it.key },
            profileSelector = {
                parsed.add(it.id)
                VideoQualityProfile(null, it.rank, null, 0, null, false, it.id.toLong(), 0)
            },
            seen = { false },
            resume = { it.resume },
            lastPlayed = { it.last },
            resolutionRank = { it.rank }
        )
        val uhd = Copy(1, 10, 4, 1000, 100)
        val other = Copy(2, -10, 1, 0, 0)
        val partial = Copy(3, 10, 2, 2000, 200)
        val completed = Copy(4, 10, 1, -2, 300)
        val continuing = choose(uhd, other, partial)
        assertEquals(listOf(3, 2), continuing.map { it.payload.id })
        val finished = choose(uhd, other, partial, completed).first()
        assertEquals(1, finished.payload.id)
        assertEquals(3, finished.versionCount)
        assertEquals(true, finished.isWatched)
        assertEquals(emptyList<Int>(), parsed)
        val tied = choose(uhd, uhd.copy(id = 5, resume = -2), completed).first()
        assertEquals(5L, tied.profile.fileSize)
        assertEquals(listOf(1, 5), parsed.sorted())
    }

    @Test
    fun selectBestCandidatesPreservesFirstSeenOrderAndPicksBestVersion() {
        data class FakeRow(val id: Long, val key: String, val profile: VideoQualityProfile)

        val sdRow = FakeRow(
            id = 1L,
            key = "mv_100",
            profile = VideoBadgeFormatter.profileFromRaw(
                normalizedDefinition = VideoColumns.ARCHOS_DEFINITION_SD,
                calculatedVideoFormat = "H264",
                guessedVideoFormat = null,
                calculatedAudioFormat = """{ audiotracks:[ {format : "AAC",channels : "2.0"} ]}""",
                guessedAudioFormat = null,
                is3d = false,
                fileSize = 700_000_000L,
                localityRank = 2
            )
        )
        val otherMovie = FakeRow(
            id = 2L,
            key = "mv_200",
            profile = VideoBadgeFormatter.profileFromRaw(
                normalizedDefinition = VideoColumns.ARCHOS_DEFINITION_720P,
                calculatedVideoFormat = "H264",
                guessedVideoFormat = null,
                calculatedAudioFormat = """{ audiotracks:[ {format : "AC3",channels : "5.1"} ]}""",
                guessedAudioFormat = null,
                is3d = false,
                fileSize = 2_000_000_000L,
                localityRank = 1
            )
        )
        val uhdHevcRow = FakeRow(
            id = 3L,
            key = "mv_100",
            profile = VideoBadgeFormatter.profileFromRaw(
                normalizedDefinition = VideoColumns.ARCHOS_DEFINITION_4K,
                calculatedVideoFormat = "HEVC",
                guessedVideoFormat = null,
                calculatedAudioFormat = """{ audiotracks:[ {format : "EAC3",channels : "5.1"} ]}""",
                guessedAudioFormat = null,
                is3d = false,
                fileSize = 15_000_000_000L,
                localityRank = 1
            )
        )
        val uhdAv1TrueHdRow = FakeRow(
            id = 4L,
            key = "mv_100",
            profile = VideoBadgeFormatter.profileFromRaw(
                normalizedDefinition = VideoColumns.ARCHOS_DEFINITION_4K,
                calculatedVideoFormat = "AV1",
                guessedVideoFormat = null,
                calculatedAudioFormat = """{ audiotracks:[ {format : "TrueHD",channels : "7.1"} ]}""",
                guessedAudioFormat = null,
                is3d = false,
                fileSize = 18_000_000_000L,
                localityRank = 1
            )
        )

        val file = mock(Video::class.java)
        val selected = VideoVersionResolver.selectBestCandidates(
            candidates = listOf(sdRow, otherMovie, uhdHevcRow, uhdAv1TrueHdRow),
            keySelector = { it.key },
            profileSelector = { it.profile },
            videoOf = { file }
        )

        assertEquals(2, selected.size)
        // First group stays at index 0, but upgraded to id 4 with versionCount = 3
        assertEquals(4L, selected[0].payload.id)
        assertEquals(3, selected[0].versionCount)
        assertEquals(listOf("UHD", "AV1", "TrueHD 7.1", "×3"), selected[0].profile.toTechnicalBadges(selected[0].versionCount))
        // Second group stays at index 1
        assertEquals(2L, selected[1].payload.id)
        assertEquals(1, selected[1].versionCount)
    }
}
