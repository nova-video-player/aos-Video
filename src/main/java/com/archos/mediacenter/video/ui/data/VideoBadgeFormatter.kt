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

import android.net.Uri
import com.archos.filecorelibrary.FileUtils
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediaprovider.video.VideoStore
import java.util.Locale

internal data class AudioTrackInfo(
    val codecLabel: String?,
    val codecTier: Int,
    val channelsLabel: String?,
    val channelsRank: Int
) {
    val badgeLabel: String?
        get() = when {
            codecLabel != null && channelsLabel != null -> "$codecLabel $channelsLabel"
            codecLabel != null -> codecLabel
            channelsLabel != null -> channelsLabel
            else -> null
        }
}

internal data class VideoQualityProfile(
    val resolutionBadge: String?,
    val resolutionRank: Int,
    val videoCodecBadge: String?,
    val videoCodecRank: Int,
    val bestAudio: AudioTrackInfo?,
    val is3d: Boolean,
    val fileSize: Long,
    val localityRank: Int
) {
    fun toTechnicalBadges(versionCount: Int = 1): List<String> {
        val badges = ArrayList<String>(5)
        resolutionBadge?.let { badges.add(it) }
        videoCodecBadge?.let { badges.add(it) }
        bestAudio?.badgeLabel?.let { badges.add(it) }
        if (is3d) badges.add("3D")
        if (versionCount > 1) badges.add("×$versionCount")
        return badges
    }
}

internal data class SelectedCandidate<T>(
    val payload: T,
    val profile: VideoQualityProfile,
    val versionCount: Int
)

internal object VideoBadgeFormatter {

    // Matches `{ format : "...", channels : "..." }` (with or without quotes around keys)
    private val AUDIO_TRACK_ENTRY_REGEX = Regex(
        """\{[^{}]*?"?format"?\s*:\s*"((?:\\.|[^"\\])*)"[^{}]*?"?channels"?\s*:\s*"((?:\\.|[^"\\])*)"[^{}]*\}""",
        RegexOption.IGNORE_CASE
    )
    private val AUDIO_TRACK_ENTRY_REVERSED_REGEX = Regex(
        """\{[^{}]*?"?channels"?\s*:\s*"((?:\\.|[^"\\])*)"[^{}]*?"?format"?\s*:\s*"((?:\\.|[^"\\])*)"[^{}]*\}""",
        RegexOption.IGNORE_CASE
    )
    private val CHANNEL_DECIMAL_REGEX = Regex("""(\d)\s*\.\s*(\d)""")
    private val CHANNEL_COUNT_REGEX = Regex("""\b([1-8])\s*(?:ch|channels?|canaux)?\b""", RegexOption.IGNORE_CASE)

    private val FILENAME_VIDEO_PATTERNS: List<Pair<Regex, Pair<String, Int>>> = listOf(
        Regex("""(?:^|[.\-_\s\[\]()])(av1|av01)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("AV1" to 5),
        Regex("""(?:^|[.\-_\s\[\]()])(hevc|h\.?265|x265)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("HEVC" to 4),
        Regex("""(?:^|[.\-_\s\[\]()])(vp9)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("VP9" to 3),
        Regex("""(?:^|[.\-_\s\[\]()])(h\.?264|x264|avc1?)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("H.264" to 2),
        Regex("""(?:^|[.\-_\s\[\]()])(mpeg2|mp2v)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("MPEG-2" to 1),
        Regex("""(?:^|[.\-_\s\[\]()])(xvid|divx|mpeg4)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("MPEG-4" to 1),
        Regex("""(?:^|[.\-_\s\[\]()])(vc-?1)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("VC-1" to 1)
    )

    private val FILENAME_AUDIO_PATTERNS: List<Pair<Regex, Pair<String, Int>>> = listOf(
        Regex("""(?:^|[.\-_\s\[\]()])(truehd|true\.?hd)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("TrueHD" to 5),
        Regex("""(?:^|[.\-_\s\[\]()])(dts[\-.]?hd(?:[\-.]?ma)?|dts[\-.]?x)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("DTS-HD" to 5),
        Regex("""(?:^|[.\-_\s\[\]()])(flac)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("FLAC" to 5),
        Regex("""(?:^|[.\-_\s\[\]()])(lpcm|pcm)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("PCM" to 5),
        Regex("""(?:^|[.\-_\s\[\]()])(atmos)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("Atmos" to 4),
        Regex("""(?:^|[.\-_\s\[\]()])(e[\-.]?ac[\-.]?3|ddp|dd\+)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("EAC3" to 4),
        Regex("""(?:^|[.\-_\s\[\]()])(dts)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("DTS" to 4),
        Regex("""(?:^|[.\-_\s\[\]()])(ac[\-.]?3|dd5\.?1|dd2\.?0)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("AC3" to 3),
        Regex("""(?:^|[.\-_\s\[\]()])(opus)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("Opus" to 2),
        Regex("""(?:^|[.\-_\s\[\]()])(aac)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("AAC" to 2),
        Regex("""(?:^|[.\-_\s\[\]()])(mp3)(?:$|[.\-_\s\[\]()])""", RegexOption.IGNORE_CASE) to ("MP3" to 1)
    )

    private val FILENAME_CHANNELS_REGEX = Regex(
        """(?:^|[.\-_\s\[\]()])(?:dd|ddp|ac3|eac3|dts|aac)?(7\.1|6\.1|5\.1|5\.0|2\.1|2\.0|1\.0)(?:$|[.\-_\s\[\]()])""",
        RegexOption.IGNORE_CASE
    )

    fun resolutionBadge(normalizedDefinition: Int): String? = when (normalizedDefinition) {
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K -> "UHD"
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P -> "FHD"
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P -> "HD"
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_SD -> "SD"
        else -> null
    }

    fun resolutionRank(normalizedDefinition: Int): Int = when (normalizedDefinition) {
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K -> 4
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P -> 3
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P -> 2
        VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_SD -> 1
        else -> 0
    }

    fun normalizeVideoCodec(raw: String?): Pair<String?, Int> {
        val cleaned = cleanToken(raw) ?: return null to 0
        val lower = cleaned.lowercase(Locale.US)
        return when {
            lower.contains("av1") || lower.contains("av01") -> "AV1" to 5
            lower.contains("hevc") || lower.contains("h265") || lower.contains("h.265") ||
                lower.contains("x265") || lower == "265" -> "HEVC" to 4
            lower.contains("vp9") -> "VP9" to 3
            lower.contains("h264") || lower.contains("h.264") || lower.contains("x264") ||
                lower.contains("avc") || lower == "264" -> "H.264" to 2
            lower.contains("vp8") -> "VP8" to 1
            lower.contains("mpeg2") || lower.contains("mpeg-2") || lower.contains("mp2v") -> "MPEG-2" to 1
            lower.contains("mpeg4") || lower.contains("mpeg-4") || lower.contains("mp4v") ||
                lower.contains("xvid") || lower.contains("divx") -> "MPEG-4" to 1
            lower.contains("vc1") || lower.contains("vc-1") || lower.contains("wmv") -> "VC-1" to 1
            cleaned.length <= 10 -> cleaned.uppercase(Locale.US) to 1
            else -> null to 0
        }
    }

    fun normalizeAudioCodec(raw: String?): Pair<String?, Int> {
        val cleaned = cleanToken(raw) ?: return null to 0
        val lower = cleaned.lowercase(Locale.US)
        return when {
            lower.contains("truehd") || lower.contains("true-hd") || lower.contains("mlp") -> "TrueHD" to 5
            lower.contains("dts-hd") || lower.contains("dtshd") || lower.contains("dts:x") ||
                lower.contains("dts-x") || lower.contains("master audio") -> "DTS-HD" to 5
            lower.contains("flac") -> "FLAC" to 5
            lower.contains("pcm") || lower.contains("lpcm") -> "PCM" to 5
            lower.contains("atmos") -> "Atmos" to 4
            lower.contains("eac3") || lower.contains("e-ac-3") || lower.contains("e-ac3") ||
                lower.contains("ec-3") || lower.contains("ddp") || lower.contains("dd+") ||
                lower.contains("dolby digital plus") -> "EAC3" to 4
            lower.contains("dts") -> "DTS" to 4
            lower.contains("ac3") || lower.contains("ac-3") || lower.contains("a52") ||
                lower.contains("dolby digital") || lower == "dd" -> "AC3" to 3
            lower.contains("opus") -> "Opus" to 2
            lower.contains("aac") || lower.contains("mp4a") -> "AAC" to 2
            lower.contains("vorbis") -> "Vorbis" to 1
            lower.contains("mp3") || lower.contains("mpeg audio") || lower.contains("mp2") -> "MP3" to 1
            lower.contains("wma") -> "WMA" to 1
            cleaned.length <= 10 -> cleaned.uppercase(Locale.US) to 1
            else -> null to 0
        }
    }

    fun normalizeChannels(raw: String?): Pair<String?, Int> {
        val cleaned = cleanToken(raw) ?: return null to 0
        val lower = cleaned.lowercase(Locale.US)

        CHANNEL_DECIMAL_REGEX.find(lower)?.let { match ->
            val main = match.groupValues[1].toIntOrNull() ?: 0
            val lfe = match.groupValues[2].toIntOrNull() ?: 0
            val total = main + lfe
            val label = "$main.$lfe"
            return label to (total * 10)
        }

        if (lower.contains("stereo")) return "2.0" to 20
        if (lower.contains("mono")) return "1.0" to 10
        if (lower.contains("quad")) return "4.0" to 40

        CHANNEL_COUNT_REGEX.find(lower)?.let { match ->
            return when (match.groupValues[1].toIntOrNull()) {
                8 -> "7.1" to 80
                7 -> "6.1" to 70
                6 -> "5.1" to 60
                5 -> "5.0" to 50
                4 -> "4.0" to 40
                3 -> "2.1" to 30
                2 -> "2.0" to 20
                1 -> "1.0" to 10
                else -> null to 0
            }
        }
        return null to 0
    }

    fun selectBestAudioTrack(
        calculatedAudioFormat: String?,
        guessedAudioFormat: String?
    ): AudioTrackInfo? {
        val parsed = parseCalculatedAudioTracks(calculatedAudioFormat)
        val bestParsed = parsed.maxWithOrNull(
            compareBy<AudioTrackInfo> { it.channelsRank }.thenBy { it.codecTier }
        )
        if (bestParsed != null && bestParsed.badgeLabel != null) {
            return bestParsed
        }

        val (guessedCodec, guessedTier) = normalizeAudioCodec(guessedAudioFormat)
        val (guessedCh, guessedChRank) = normalizeChannels(guessedAudioFormat)
        if (guessedCodec == null && guessedCh == null) return null
        return AudioTrackInfo(
            codecLabel = guessedCodec,
            codecTier = guessedTier,
            channelsLabel = guessedCh,
            channelsRank = guessedChRank
        )
    }

    internal fun parseCalculatedAudioTracks(raw: String?): List<AudioTrackInfo> {
        if (raw.isNullOrBlank()) return emptyList()
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) {
            val (codec, tier) = normalizeAudioCodec(trimmed)
            val (ch, chRank) = normalizeChannels(trimmed)
            return if (codec != null || ch != null) {
                listOf(AudioTrackInfo(codec, tier, ch, chRank))
            } else {
                emptyList()
            }
        }

        val tracks = ArrayList<AudioTrackInfo>()
        AUDIO_TRACK_ENTRY_REGEX.findAll(trimmed).forEach { match ->
            val fmt = unescapeJson(match.groupValues[1])
            val chRaw = unescapeJson(match.groupValues[2])
            val (codec, tier) = normalizeAudioCodec(fmt)
            val (ch, chRank) = normalizeChannels(chRaw)
            if (codec != null || ch != null) {
                tracks.add(AudioTrackInfo(codec, tier, ch, chRank))
            }
        }
        if (tracks.isEmpty()) {
            AUDIO_TRACK_ENTRY_REVERSED_REGEX.findAll(trimmed).forEach { match ->
                val chRaw = unescapeJson(match.groupValues[1])
                val fmt = unescapeJson(match.groupValues[2])
                val (codec, tier) = normalizeAudioCodec(fmt)
                val (ch, chRank) = normalizeChannels(chRaw)
                if (codec != null || ch != null) {
                    tracks.add(AudioTrackInfo(codec, tier, ch, chRank))
                }
            }
        }
        return tracks
    }

    fun extractVideoCodecFromFileName(filePath: String?): Pair<String?, Int> {
        val fileName = filePath?.substringAfterLast('/')?.substringAfterLast('\\') ?: return null to 0
        for ((regex, result) in FILENAME_VIDEO_PATTERNS) {
            if (regex.containsMatchIn(fileName)) return result
        }
        return null to 0
    }

    fun extractAudioFromFileName(filePath: String?): AudioTrackInfo? {
        val fileName = filePath?.substringAfterLast('/')?.substringAfterLast('\\') ?: return null
        var codecLabel: String? = null
        var codecTier = 0
        for ((regex, result) in FILENAME_AUDIO_PATTERNS) {
            if (regex.containsMatchIn(fileName)) {
                codecLabel = result.first
                codecTier = result.second
                break
            }
        }
        val chMatch = FILENAME_CHANNELS_REGEX.find(fileName)?.groupValues?.getOrNull(1)
        val (chLabel, chRank) = normalizeChannels(chMatch)
        if (codecLabel == null && chLabel == null) return null
        return AudioTrackInfo(
            codecLabel = codecLabel,
            codecTier = codecTier,
            channelsLabel = chLabel,
            channelsRank = chRank
        )
    }

    fun profileFromRaw(
        normalizedDefinition: Int,
        calculatedVideoFormat: String?,
        guessedVideoFormat: String?,
        calculatedAudioFormat: String?,
        guessedAudioFormat: String?,
        is3d: Boolean,
        fileSize: Long,
        localityRank: Int,
        filePath: String? = null
    ): VideoQualityProfile {
        val (videoCodec, videoRank) = normalizeVideoCodec(calculatedVideoFormat)
            .let { if (it.first != null) it else normalizeVideoCodec(guessedVideoFormat) }
            .let { if (it.first != null) it else extractVideoCodecFromFileName(filePath) }
        val rawAudio = selectBestAudioTrack(
            calculatedAudioFormat = calculatedAudioFormat,
            guessedAudioFormat = guessedAudioFormat
        )
        val fileAudio = if (rawAudio == null || rawAudio.channelsLabel == null || rawAudio.codecLabel == null) {
            extractAudioFromFileName(filePath)
        } else {
            null
        }
        val bestAudio = when {
            rawAudio == null -> fileAudio
            fileAudio == null -> rawAudio
            else -> AudioTrackInfo(
                codecLabel = rawAudio.codecLabel ?: fileAudio.codecLabel,
                codecTier = if (rawAudio.codecLabel != null) rawAudio.codecTier else fileAudio.codecTier,
                channelsLabel = rawAudio.channelsLabel ?: fileAudio.channelsLabel,
                channelsRank = if (rawAudio.channelsLabel != null) rawAudio.channelsRank else fileAudio.channelsRank
            )
        }
        return VideoQualityProfile(
            resolutionBadge = resolutionBadge(normalizedDefinition),
            resolutionRank = resolutionRank(normalizedDefinition),
            videoCodecBadge = videoCodec,
            videoCodecRank = videoRank,
            bestAudio = bestAudio,
            is3d = is3d,
            fileSize = fileSize,
            localityRank = localityRank
        )
    }

    fun profileOf(video: Video): VideoQualityProfile = profileFromRaw(
        normalizedDefinition = video.normalizedDefinition,
        calculatedVideoFormat = video.calculatedVideoFormat,
        guessedVideoFormat = video.guessedVideoFormat,
        calculatedAudioFormat = video.calculatedBestAudioFormat,
        guessedAudioFormat = video.guessedAudioFormat,
        is3d = video.is3D,
        fileSize = video.size,
        localityRank = localityRank(video.fileUri),
        filePath = video.filePath
    )

    fun localityRank(uri: Uri?): Int {
        if (uri == null) return 0
        return when {
            FileUtils.isLocal(uri) -> 2
            !FileUtils.isSlowRemote(uri) -> 1
            else -> 0
        }
    }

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
        val aCh = a.bestAudio?.channelsRank ?: 0
        val bCh = b.bestAudio?.channelsRank ?: 0
        if (aCh != bCh) return aCh.compareTo(bCh)

        val aAudio = a.bestAudio?.codecTier ?: 0
        val bAudio = b.bestAudio?.codecTier ?: 0
        if (aAudio != bAudio) return aAudio.compareTo(bAudio)

        if (a.videoCodecRank != b.videoCodecRank) {
            return a.videoCodecRank.compareTo(b.videoCodecRank)
        }
        if (a.fileSize != b.fileSize) {
            return a.fileSize.compareTo(b.fileSize)
        }
        return a.localityRank.compareTo(b.localityRank)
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

    /**
     * Groups [candidates] by [keySelector], preserving the first-seen order of each group,
     * while picking the highest-quality candidate according to [compareQuality] and
     * tracking how many file versions belong to that group.
     */
    fun <T> selectBestCandidates(
        candidates: List<T>,
        keySelector: (T) -> String,
        profileSelector: (T) -> VideoQualityProfile
    ): List<SelectedCandidate<T>> {
        if (candidates.isEmpty()) return emptyList()
        val winners = LinkedHashMap<String, SelectedCandidate<T>>(candidates.size)
        for (candidate in candidates) {
            val key = keySelector(candidate)
            val profile = profileSelector(candidate)
            val existing = winners[key]
            if (existing == null) {
                winners[key] = SelectedCandidate(
                    payload = candidate,
                    profile = profile,
                    versionCount = 1
                )
            } else {
                val best = if (compareQuality(profile, existing.profile) > 0) {
                    SelectedCandidate(
                        payload = candidate,
                        profile = profile,
                        versionCount = existing.versionCount + 1
                    )
                } else {
                    existing.copy(versionCount = existing.versionCount + 1)
                }
                winners[key] = best
            }
        }
        return ArrayList(winners.values)
    }

    private fun cleanToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.equals("unknown", ignoreCase = true) ||
            trimmed.equals("null", ignoreCase = true) ||
            trimmed == "0"
        ) {
            return null
        }
        return trimmed
    }

    private fun unescapeJson(value: String): String =
        value.replace("\\\"", "\"").replace("\\\\", "\\")
}
