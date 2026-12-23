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

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DuplicateCleanupAdvisorTest {
    private val english = CleanupAudio("en", AudioTrackInfo("EAC3", 4, "5.1", 60))
    private val french = english.copy(language = "fr")
    private fun copy(id: Long, tier: Int, codec: Int = 4, size: Long = 50,
                     tracks: List<CleanupAudio> = listOf(english)): CopyAnalysis {
        val quality = VideoQualityProfile(null, tier, if (codec == 4) "HEVC" else "H.264",
            codec, tracks.firstOrNull()?.track, false, size, 1)
        return CopyAnalysis(id, size, quality, duration = 6_000_000, audio = tracks)
    }

    private val uhd = copy(1, 4)
    private val fhd = copy(2, 3)
    private val hd = copy(3, 2)
    private val sd = copy(4, 1)

    private fun advice(vararg copies: CopyAnalysis, policy: RetentionPolicy = RetentionPolicy.BALANCED,
                       tiers: Set<Int> = setOf(3, 4)) =
        DuplicateCleanupAdvisor.suggest(copies.toList(), RetentionSettings(policy, tiers))

    @Test fun balancedKeepsTwoTiersAndFallsBackBelowFullHd() {
        val result = advice(uhd, fhd, hd, sd, copy(5, 3, 2))
        assertEquals(setOf(1L, 2L), result.filterValues { it.decision == CleanupDecision.KEEP }.keys)
        assertEquals(setOf(3L, 4L, 5L), result.filterValues { it.decision == CleanupDecision.REMOVE }.keys)
        assertEquals(CleanupDecision.KEEP, advice(uhd, hd, sd)[3L]?.decision)
        assertEquals(CleanupDecision.REMOVE, advice(hd, sd)[4L]?.decision)
    }

    @Test fun policiesRespectCustomChoiceAndExplainDowngrades() {
        assertEquals(CleanupDecision.REMOVE, advice(uhd, fhd, policy = RetentionPolicy.HIGHEST)[2L]?.decision)
        assertEquals(CleanupDecision.KEEP, advice(uhd, fhd, hd, policy = RetentionPolicy.EACH)[3L]?.decision)
        val efficient = advice(uhd, fhd, policy = RetentionPolicy.STORAGE)
        assertEquals(CleanupDecision.KEEP, efficient[2L]?.decision)
        assertEquals(CleanupReason.HIGHER, efficient[1L]?.reason)
        assertEquals(CleanupDecision.KEEP, advice(fhd, hd, sd, policy = RetentionPolicy.CUSTOM, tiers = setOf(2))[3L]?.decision)
        assertTrue(advice(hd, sd, policy = RetentionPolicy.CUSTOM).values.all { it.decision == CleanupDecision.UNDECIDED })
    }

    @Test fun retentionPrefersMultilingualBetterAudioHevcAndSmallerTies() {
        val multi = copy(5, 3, 2, tracks = listOf(english, french))
        assertEquals(CleanupDecision.KEEP, advice(multi, fhd)[5L]?.decision)
        val better = english.copy(track = AudioTrackInfo("TrueHD", 5, "7.1", 80))
        assertEquals(CleanupDecision.KEEP, advice(fhd, copy(6, 3, 2, tracks = listOf(better)))[6L]?.decision)
        assertEquals(CleanupDecision.KEEP, advice(fhd, copy(5, 3, 2, 100))[2L]?.decision)
        assertEquals(CleanupDecision.KEEP, advice(fhd, copy(5, 3, size = 40))[5L]?.decision)
        assertEquals(CleanupDecision.KEEP, advice(fhd, copy(5, 3, 2).copy(hdr = "DV"))[5L]?.decision)
    }

    @Test fun warnOnUniqueContentAndNeverOfferTheLastCompleteFile() {
        val cases = listOf(
            hd.copy(resume = true) to CleanupReason.PROGRESS,
            hd.copy(edition = "extended") to CleanupReason.EDITION,
            hd.copy(duration = 4_000_000) to CleanupReason.RUNTIME,
            hd.copy(subtitles = setOf("fr")) to CleanupReason.SUBTITLES,
            hd.copy(external = true) to CleanupReason.SUBTITLES,
            hd.copy(hdr = "DV") to CleanupReason.HDR,
            hd.copy(audio = listOf(french)) to CleanupReason.AUDIO,
            hd.copy(hasExtras = true) to CleanupReason.AUDIO
        )
        for ((file, reason) in cases) assertEquals(CopyAdvice(CleanupDecision.REVIEW, reason), advice(fhd, file)[3L])
        assertFalse(DuplicateCleanupAdvisor.canDelete(listOf(fhd, hd), setOf(2L, 3L)))
        assertTrue(DuplicateCleanupAdvisor.canDelete(listOf(fhd, hd), setOf(3L)))
        assertFalse(DuplicateCleanupAdvisor.canDelete(listOf(fhd, hd), setOf(99L)))
    }

    @Test fun partialInformationNeverRecommendsRemovalOrCountsAsTheSurvivor() {
        listOf(hd.copy(quality = null), hd.copy(duration = 0), hd.copy(size = 0),
            hd.copy(audio = emptyList()), hd.copy(audio = listOf(english.copy(language = ""))),
            hd.copy(subtitles = setOf("")), hd.copy(problem = CleanupReason.UNREACHABLE)).forEach { partial ->
            assertEquals(CleanupDecision.UNDECIDED, advice(fhd, partial)[3L]?.decision)
            assertFalse(DuplicateCleanupAdvisor.canDelete(listOf(partial, fhd), setOf(3L)))
            assertFalse(DuplicateCleanupAdvisor.canDelete(listOf(partial, fhd), setOf(2L)))
        }
    }

    @Test fun oneIncompleteCopyDoesNotBlockComparisonOfOtherVerifiedFiles() {
        val partial = uhd.copy(problem = CleanupReason.METADATA)
        val copies = listOf(partial, fhd, hd)
        val actions = advice(partial, fhd, hd)
        assertEquals(CopyAdvice(CleanupDecision.UNDECIDED, CleanupReason.METADATA), actions[partial.id])
        assertEquals(CleanupDecision.KEEP, actions[fhd.id]?.decision)
        assertEquals(CleanupDecision.REMOVE, actions[hd.id]?.decision)
        assertTrue(DuplicateCleanupAdvisor.canDelete(copies, setOf(hd.id)))
        assertFalse(DuplicateCleanupAdvisor.canDelete(copies, setOf(hd.id, partial.id)))
        assertFalse(DuplicateCleanupAdvisor.canDelete(copies, setOf(hd.id, fhd.id)))
    }

    @Test fun deletionStopsWhenACopyChangesOrSurvivorGoesOffline() = runBlocking {
        val files = listOf(uhd, hd, sd)
        val removed = mutableListOf<Long>()
        val selected = linkedSetOf(3L, 4L)
        suspend fun remove(id: Long): Boolean { removed.add(id); return true }
        assertEquals(0, removeVerifiedCopies(files, selected, { id, _ -> id != sd.id }, ::remove))
        assertEquals(0, removeVerifiedCopies(files, setOf(1L, 3L, 4L), { _, _ -> true }, ::remove))
        assertEquals(0, removeVerifiedCopies(files, selected, { _, _ -> true }, { false }))
        assertTrue(removed.isEmpty())
        assertEquals(1, removeVerifiedCopies(files, selected, { _, deleting -> deleting || removed.isEmpty() }, ::remove))
        assertEquals(listOf(3L), removed)
        removed.clear()
        assertEquals(2, removeVerifiedCopies(files, selected, { _, _ -> true }, ::remove))
        assertEquals(listOf(3L, 4L), removed)
    }
}
