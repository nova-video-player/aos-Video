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

import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoBadgeFormatterTest {

    @Test
    fun resolutionBadgeMapsStandardTiers() {
        assertEquals("UHD", VideoBadgeFormatter.resolutionBadge(VideoColumns.ARCHOS_DEFINITION_4K))
        assertEquals("FHD", VideoBadgeFormatter.resolutionBadge(VideoColumns.ARCHOS_DEFINITION_1080P))
        assertEquals("HD", VideoBadgeFormatter.resolutionBadge(VideoColumns.ARCHOS_DEFINITION_720P))
        assertEquals("SD", VideoBadgeFormatter.resolutionBadge(VideoColumns.ARCHOS_DEFINITION_SD))
        assertNull(VideoBadgeFormatter.resolutionBadge(VideoColumns.ARCHOS_DEFINITION_UNKNOWN))
    }

    @Test
    fun videoCodecNormalizesProbedAndGuessedValues() {
        assertEquals("AV1", VideoBadgeFormatter.normalizeVideoCodec("av01").first)
        assertEquals("HEVC", VideoBadgeFormatter.normalizeVideoCodec("H.265 / HEVC").first)
        assertEquals("HEVC", VideoBadgeFormatter.normalizeVideoCodec("x265").first)
        assertEquals("H.264", VideoBadgeFormatter.normalizeVideoCodec("H264").first)
        assertEquals("VP9", VideoBadgeFormatter.normalizeVideoCodec("vp9").first)
        assertEquals("MPEG-4", VideoBadgeFormatter.normalizeVideoCodec("XviD").first)
        assertNull(VideoBadgeFormatter.normalizeVideoCodec("unknown").first)
        assertNull(VideoBadgeFormatter.normalizeVideoCodec("   ").first)
    }

    @Test
    fun audioTracksParsesNovaJsonAndSelectsBestTrack() {
        val novaJson = """{ audiotracks:[ {format : "AAC",channels : "2.0 (Stereo)"},{format : "E-AC-3",channels : "5.1"},{format : "TrueHD",channels : "7.1"} ]}"""
        val best = VideoBadgeFormatter.selectBestAudioTrack(novaJson, "AC3")
        assertEquals("TrueHD 7.1", best?.badgeLabel)
        assertEquals(80, best?.channelsRank)
        assertEquals(5, best?.codecTier)
    }

    @Test
    fun audioFallsBackToGuessedCodecWhenUnprobed() {
        val best = VideoBadgeFormatter.selectBestAudioTrack(null, "DDP")
        assertEquals("EAC3", best?.badgeLabel)
        assertEquals(0, best?.channelsRank)
    }

    @Test
    fun technicalBadgesCombineResolutionVideoAudio3dAndVersionCount() {
        val profile = VideoBadgeFormatter.profileFromRaw(
            normalizedDefinition = VideoColumns.ARCHOS_DEFINITION_4K,
            calculatedVideoFormat = "HEVC",
            guessedVideoFormat = "H264",
            calculatedAudioFormat = """{ audiotracks:[ {format : "EAC3",channels : "6 channels"} ]}""",
            guessedAudioFormat = null,
            is3d = true,
            fileSize = 12_000_000_000L,
            localityRank = 1
        )
        assertEquals(
            listOf("UHD", "HEVC", "EAC3 5.1", "3D", "×2"),
            profile.toTechnicalBadges(versionCount = 2)
        )
    }

    @Test
    fun filenameFallbackExtractsCodecAndChannelsWhenDbColumnsAreEmpty() {
        val profile = VideoBadgeFormatter.profileFromRaw(
            normalizedDefinition = VideoColumns.ARCHOS_DEFINITION_4K,
            calculatedVideoFormat = null,
            guessedVideoFormat = null,
            calculatedAudioFormat = null,
            guessedAudioFormat = null,
            is3d = false,
            fileSize = 3_600_000_000L,
            localityRank = 1,
            filePath = "smb://192.168.0.10:445/download/Quasimodo.L.Ame.De.Paris.2026.2160p.Webrip.DV.HDR10.EAC3.Atmos.5.1.x265-Neostark.mkv"
        )
        assertEquals(listOf("UHD", "HEVC", "Atmos 5.1"), profile.toTechnicalBadges())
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

        val selected = VideoBadgeFormatter.selectBestCandidates(
            candidates = listOf(sdRow, otherMovie, uhdHevcRow, uhdAv1TrueHdRow),
            keySelector = { it.key },
            profileSelector = { it.profile }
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
