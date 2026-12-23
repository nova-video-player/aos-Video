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

import kotlin.math.abs

internal enum class RetentionPolicy { BALANCED, HIGHEST, STORAGE, EACH, CUSTOM }

internal data class RetentionSettings(
    val policy: RetentionPolicy = RetentionPolicy.BALANCED,
    val tiers: Set<Int> = setOf(4, 3)
)

internal enum class CleanupDecision { KEEP, REMOVE, REVIEW, UNDECIDED }
internal enum class CleanupReason {
    PREFERRED, LOWER, ALTERNATIVE, PROGRESS, EDITION, RUNTIME, AUDIO, SUBTITLES, HDR,
    HIGHER, STEREO_3D, UNREACHABLE, METADATA, LANGUAGES, NO_MATCH, READ_ONLY, CHANGED
}

internal data class CopyAdvice(val decision: CleanupDecision, val reason: CleanupReason)
internal data class CleanupAudio(val language: String, val track: AudioTrackInfo)
internal data class CopyAnalysis(
    val id: Long,
    val size: Long,
    val quality: VideoQualityProfile? = null,
    val duration: Int = 0,
    val audio: List<CleanupAudio> = emptyList(),
    val subtitles: Set<String> = emptySet(),
    val hdr: String? = null,
    val edition: String = "",
    val resume: Boolean = false,
    val hasExtras: Boolean = false,
    val writable: Boolean = true,
    val problem: CleanupReason? = null,
    val external: Boolean = false
) {
    val tier get() = quality?.resolutionRank ?: 0
    val languages = audio.map { it.language }.filter { it.isNotBlank() }.toSet()
    val missing: CleanupReason? get() = problem ?: when {
        tier == 0 || size <= 0 || duration <= 0 || quality?.videoCodecBadge == null ||
            audio.isEmpty() || audio.any { it.track.codecLabel == null || it.track.channelsRank <= 0 } ->
            CleanupReason.METADATA
        audio.any { it.language.isBlank() } || "" in subtitles -> CleanupReason.LANGUAGES
        else -> null
    }
}

/** Rank complete copies within each requested tier, then check what a removal would lose.
 * Playback's resume, locality and large-file preferences must never select a deletion. */
internal object DuplicateCleanupAdvisor {
    private val preferred = Comparator<CopyAnalysis> { a, b ->
        val left = requireNotNull(a.quality)
        val right = requireNotNull(b.quality)
        compareValuesBy(a, b, { it.languages.size }, { it.audio.size }).takeIf { it != 0 }
            ?: VideoVersionResolver.compareAudio(left, right).takeIf { it != 0 }
            ?: compareValuesBy(a, b, { hdrRank(it.hdr) }, { it.quality?.videoCodecRank }, { -it.size }, { -it.id })
    }

    private fun hdrRank(hdr: String?) = when (hdr) {
        "DV" -> 3
        "HDR10+" -> 2
        null -> 0
        else -> 1
    }

    fun suggest(copies: List<CopyAnalysis>, settings: RetentionSettings): Map<Long, CopyAdvice> {
        val known = copies.filter { it.missing == null }
        val byTier = known.groupBy { it.tier }
        val highest = byTier.keys.maxOrNull()
        val tiers = when (settings.policy) {
            RetentionPolicy.BALANCED -> listOfNotNull(4, byTier.keys.filter { it < 4 }.maxOrNull()).toSet()
            RetentionPolicy.HIGHEST -> setOfNotNull(highest)
            RetentionPolicy.STORAGE -> setOfNotNull(if (3 in byTier) 3 else highest)
            RetentionPolicy.EACH -> byTier.keys
            RetentionPolicy.CUSTOM -> settings.tiers
        }
        val keepers = (byTier.keys intersect tiers).map { tier ->
            val versions = byTier.getValue(tier)
            val efficient = if (settings.policy == RetentionPolicy.STORAGE && tier == 3)
                versions.filter { it.quality?.videoCodecBadge == "HEVC" } else emptyList()
            efficient.ifEmpty { versions }.maxWith(preferred)
        }
        return copies.associate { file ->
            val missing = file.missing
            val advice = when {
                missing != null -> CopyAdvice(CleanupDecision.UNDECIDED, missing)
                keepers.isEmpty() -> CopyAdvice(CleanupDecision.UNDECIDED, CleanupReason.NO_MATCH)
                file in keepers -> CopyAdvice(CleanupDecision.KEEP, CleanupReason.PREFERRED)
                else -> {
                    val ordered = keepers.sortedBy { abs(it.tier - file.tier) }
                    val replacement = ordered.firstOrNull { risk(file, it) == null }
                    if (replacement == null) CopyAdvice(CleanupDecision.REVIEW, checkNotNull(risk(file, ordered.first())))
                    else CopyAdvice(CleanupDecision.REMOVE,
                        if (replacement.tier > file.tier) CleanupReason.LOWER else CleanupReason.ALTERNATIVE)
                }
            }
            file.id to advice
        }
    }

    private fun risk(file: CopyAnalysis, kept: CopyAnalysis): CleanupReason? = when {
        !file.writable -> CleanupReason.READ_ONLY
        file.resume -> CleanupReason.PROGRESS
        file.edition != kept.edition -> CleanupReason.EDITION
        abs(file.duration - kept.duration) > minOf(90_000, minOf(file.duration, kept.duration) / 50) ->
            CleanupReason.RUNTIME
        file.quality?.is3d != kept.quality?.is3d -> CleanupReason.STEREO_3D
        file.hasExtras || file.audio.size > kept.audio.size || file.audio.any { original ->
            kept.audio.none { it.language == original.language &&
                it.track.channelsRank >= original.track.channelsRank && it.track.codecTier >= original.track.codecTier }
        } -> CleanupReason.AUDIO
        file.external || !kept.subtitles.containsAll(file.subtitles) -> CleanupReason.SUBTITLES
        file.hdr != null && file.hdr != kept.hdr -> CleanupReason.HDR
        file.tier > kept.tier -> CleanupReason.HIGHER
        else -> null
    }

    fun canDelete(copies: List<CopyAnalysis>, selected: Set<Long>): Boolean =
        selected.isNotEmpty() && selected.all { id -> copies.any { it.id == id && it.writable && it.missing == null } } &&
            copies.any { it.id !in selected && it.missing == null }
}
