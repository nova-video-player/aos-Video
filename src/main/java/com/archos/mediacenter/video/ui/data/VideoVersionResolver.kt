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

import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.player.PlayerActivity

/** Selection and mapping run sequentially in one repository call. Only ties
 * and displayed badges need codec parsing. Keep the result across state updates. */
internal class SelectedCandidate<T>(
    val payload: T,
    private val profileSelector: (T) -> VideoQualityProfile,
    val versionCount: Int,
    val isWatched: Boolean
) {
    // Rendering can reuse a tie-break result without forcing a profile for every winner.
    var cachedProfile: VideoQualityProfile? = null
        private set

    val profile: VideoQualityProfile
        get() = cachedProfile ?: profileSelector(payload).also { cachedProfile = it }

    fun withState(count: Int, watched: Boolean): SelectedCandidate<T> =
        if (count == versionCount && watched == isWatched) this
        else SelectedCandidate(payload, profileSelector, count, watched).also { it.cachedProfile = cachedProfile }
}

internal object VideoVersionResolver {
    /**
     * Returns > 0 when [a] is higher quality than [b].
     * Priority:
     * 1. Resolution (UHD > FHD > HD > SD > Unknown)
     * 2. Audio channels (7.1 > 6.1 > 5.1 > 2.0 > 1.0 > Unknown)
     * 3. Audio codec tier (TrueHD/DTS-HD/FLAC/PCM > Atmos/EAC3/DTS > AC3 > AAC/Opus > MP3)
     * 4. Video codec (AV1 > HEVC > VP9 > H.264 > MPEG-4/MPEG-2/VC-1)
     * 5. File size (larger = higher bitrate tie-breaker)
     * 6. Source locality (Local > LAN > Slow remote)
     */
    fun compareQuality(a: VideoQualityProfile, b: VideoQualityProfile): Int {
        if (a.resolutionRank != b.resolutionRank) {
            return a.resolutionRank.compareTo(b.resolutionRank)
        }
        val audio = compareAudio(a, b)
        if (audio != 0) return audio

        if (a.videoCodecRank != b.videoCodecRank) {
            return a.videoCodecRank.compareTo(b.videoCodecRank)
        }
        if (a.fileSize != b.fileSize) {
            return a.fileSize.compareTo(b.fileSize)
        }
        return a.localityRank.compareTo(b.localityRank)
    }

    internal fun compareAudio(a: VideoQualityProfile, b: VideoQualityProfile): Int {
        val aCh = a.bestAudio?.channelsRank ?: 0
        val bCh = b.bestAudio?.channelsRank ?: 0
        if (aCh != bCh) return aCh.compareTo(bCh)

        val aAudio = a.bestAudio?.codecTier ?: 0
        val bAudio = b.bestAudio?.codecTier ?: 0
        return aAudio.compareTo(bAudio)
    }

    fun posterGroupKey(video: Video): String = when (video) {
        is Episode -> when {
            video.onlineId > 0 -> "ep_${video.onlineId}_${video.seasonNumber}_${video.episodeNumber}"
            !video.showName.isNullOrBlank() -> "ep_${video.showName}_${video.seasonNumber}_${video.episodeNumber}"
            else -> "id_${video.id}"
        }
        is Movie -> when {
            video.onlineId > 0 -> "mv_${video.onlineId}"
            video.movieId > 0 -> "mvid_${video.movieId}"
            else -> "id_${video.id}"
        }
        else -> "id_${video.id}"
    }

    fun <T> resolve(
        rows: List<T>,
        videoOf: (T) -> Video,
        keyOf: (Video) -> String = ::posterGroupKey
    ): List<SelectedCandidate<T>> = selectBestCandidates(
        candidates = rows,
        keySelector = { keyOf(videoOf(it)) },
        profileSelector = { VideoBadgeFormatter.profileOf(videoOf(it)) },
        videoOf = videoOf
    )

    /**
     * Preserve first occurrence order and rank each file once. Completion on any visible
     * copy wins. Otherwise resume the most recently played partial copy, including its
     * own badges and file ID. Explicit source selection bypasses this aggregation.
     */
    internal fun <T> selectBestCandidates(
        candidates: List<T>,
        keySelector: (T) -> String,
        profileSelector: (T) -> VideoQualityProfile,
        videoOf: (T) -> Video
    ): List<SelectedCandidate<T>> = selectVersions(
        candidates, keySelector, profileSelector,
        seen = { videoOf(it).isWatched },
        resume = { videoOf(it).resumeMs },
        lastPlayed = { videoOf(it).lastPlayed }
    )

    /** The grid has the same selection policy without constructing a playback Video. */
    internal fun <T, K> selectVersions(
        candidates: List<T>,
        keySelector: (T) -> K,
        profileSelector: (T) -> VideoQualityProfile,
        seen: (T) -> Boolean,
        resume: (T) -> Int,
        lastPlayed: (T) -> Long,
        resolutionRank: ((T) -> Int)? = null
    ): List<SelectedCandidate<T>> {
        val winners = LinkedHashMap<K, SelectedCandidate<T>>(candidates.size)
        val resumes = mutableMapOf<K, SelectedCandidate<T>>()
        for (row in candidates) {
            val key = keySelector(row)
            val previous = winners[key]
            val position = resume(row)
            val watched = previous?.isWatched == true || seen(row) || position == PlayerActivity.LAST_POSITION_END
            val count = (previous?.versionCount ?: 0) + 1
            val candidate = SelectedCandidate(row, profileSelector, count, watched)
            // Resolution is the first quality criterion. Avoid parsing audio tracks
            // and filename hints for a losing copy when dimensions decide the winner.
            winners[key] = if (previous == null) candidate else {
                val rank = resolutionRank?.let { it(row).compareTo(it(previous.payload)) } ?: 0
                if (rank > 0 || (rank == 0 && compareQuality(candidate.profile, previous.profile) > 0)) {
                    candidate
                } else {
                    previous.withState(count, watched)
                }
            }
            if (!watched && position > 0) {
                val last = resumes[key]?.let { lastPlayed(it.payload) }
                if (last == null || lastPlayed(row) > last) resumes[key] = candidate
            }
        }
        for ((key, partial) in resumes) {
            val winner = winners.getValue(key)
            if (!winner.isWatched) winners[key] = partial.withState(winner.versionCount, false)
        }
        return ArrayList(winners.values)
    }

    /**
     * Preserves [frozenOrderIds] while navigating versions so sorting never
     * silently reorders cards under the user's cursor; otherwise sorts by quality.
     */
    internal fun orderSiblingVersions(
        siblings: List<Video>,
        frozenOrderIds: List<Long>
    ): List<Video> {
        if (siblings.size <= 1) return siblings
        if (frozenOrderIds.isNotEmpty()) {
            val orderMap = frozenOrderIds.withIndex().associate { it.value to it.index }
            return siblings.sortedWith(
                compareBy<Video> { orderMap[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { VideoBadgeFormatter.profileOf(it).resolutionRank }
            )
        }
        return siblings.sortedWith { a, b ->
            compareQuality(
                VideoBadgeFormatter.profileOf(b),
                VideoBadgeFormatter.profileOf(a)
            )
        }
    }
}
