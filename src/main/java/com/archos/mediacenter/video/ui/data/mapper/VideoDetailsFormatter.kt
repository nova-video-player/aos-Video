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
package com.archos.mediacenter.video.ui.data.mapper

import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import com.archos.filecorelibrary.FileUtils
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.subtitlesmanager.ISO639codes
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager
import com.archos.mediacenter.video.info.VideoInfoCommonClass
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.data.AudioTrackInfo
import com.archos.mediacenter.video.ui.data.VideoBadgeFormatter
import com.archos.mediacenter.video.ui.model.AudioTrackSpec
import com.archos.mediacenter.video.ui.model.SubtitleTrackSpec
import com.archos.mediacenter.video.ui.model.VideoSubtitlesState
import com.archos.mediacenter.video.ui.model.VideoTechnicalSpecsState
import com.archos.mediacenter.video.utils.VideoMetadata
import com.archos.mediacenter.video.utils.VideoUtils
import com.archos.mediaprovider.video.VideoStore
import java.util.Locale

internal data class ResumeState(
    val canResumeLocal: Boolean,
    val canResumeRemote: Boolean,
    val localResumeLabel: String?,
    val remoteResumeLabel: String?,
    val hasDistinctResumePositions: Boolean,
    val progressFraction: Float
)

/** Pure label and track formatting. Probing and saving metadata belong to the repository. */
internal class VideoDetailsFormatter(private val appContext: Context) {
    fun buildTechnicalSpecs(
        video: Video,
        metadata: VideoMetadata?,
        isLoading: Boolean,
        isUnreachable: Boolean
    ): VideoTechnicalSpecsState {
        val fileName = video.filenameNonCryptic?.takeIf { it.isNotBlank() } ?: video.name.orEmpty()
        val parentPath = runCatching { VideoInfoCommonClass.getParentPath(video) }.getOrNull().orEmpty()
        val sizeBytes = metadata?.fileSize?.takeIf { it > 0L } ?: video.size
        val sizeLabel = formatSize(sizeBytes)

        if (metadata == null) {
            return VideoTechnicalSpecsState(
                isLoading = isLoading,
                isUnreachable = isUnreachable,
                fileName = fileName,
                parentPath = parentPath,
                fileSizeLabel = sizeLabel
            )
        }

        val videoSummary = if (metadata.videoTrack != null) {
            runCatching { VideoInfoCommonClass.getVideoTrackString(metadata, appContext.resources) }
                .getOrNull()
                .orEmpty()
                .trim()
        } else {
            ""
        }

        val hdrBadge = measuredHdrBadge(metadata.videoTrack?.colorTrc ?: 0)
        val audioTracks = buildAudioTrackSpecs(metadata)

        return VideoTechnicalSpecsState(
            isLoading = false,
            isUnreachable = isUnreachable,
            fileName = fileName,
            parentPath = parentPath,
            fileSizeLabel = sizeLabel,
            videoTrackSummary = videoSummary,
            hdrBadge = hdrBadge,
            audioTracks = audioTracks
        )
    }

    private fun buildAudioTrackSpecs(metadata: VideoMetadata): List<AudioTrackSpec> {
        val count = metadata.audioTrackNb
        if (count <= 0) return emptyList()
        val res = appContext.resources
        val result = ArrayList<AudioTrackSpec>(count)
        for (i in 0 until count) {
            val audio = metadata.getAudioTrack(i) ?: continue
            val parts = ArrayList<String>(7)
            val prefix = if (count > 1) "${i + 1}." else ""
            val trackName = ISO639codes.generateTrackName(
                appContext,
                audio.name,
                audio.language,
                null,
                audio.disposition,
                true
            )
            if (prefix.isNotEmpty()) parts.add(prefix)
            if (!trackName.isNullOrBlank()) parts.add(trackName)
            if (!audio.format.isNullOrBlank()) parts.add(audio.format)
            if (!audio.channels.isNullOrBlank()) parts.add(audio.channels)
            if (audio.bitRate > 0) parts.add("${audio.bitRate} kb/s")
            if (audio.sampleRate > 0) parts.add("${audio.sampleRate} Hz")
            if (audio.vbr) parts.add(res.getString(R.string.info_audio_vbr))
            val label = parts.joinToString(" · ")
            if (label.isNotBlank()) {
                result.add(AudioTrackSpec(key = "aud_$i", label = label))
            }
        }
        return result
    }

    fun buildSubtitlesState(
        video: Video,
        metadata: VideoMetadata?,
        externalSubs: List<SubtitleManager.SubtitleFile>,
        isLoading: Boolean
    ): VideoSubtitlesState {
        val embedded = ArrayList<SubtitleTrackSpec>()
        if (metadata != null) {
            var idx = 0
            for (n in 0 until metadata.subtitleTrackNb) {
                val sub = metadata.getSubtitleTrack(n) ?: continue
                // Exclude external tracks from embedded list (matches SubtitlesDetailsRowPresenter)
                if (sub.isExternal) continue
                idx += 1
                val trackName = ISO639codes.generateTrackName(
                    appContext,
                    sub.name,
                    sub.language,
                    VideoUtils.getSubtitleFormatLabel(appContext, sub.format),
                    sub.disposition,
                    true
                )
                val label = if (!trackName.isNullOrBlank()) "$idx. $trackName" else "$idx."
                embedded.add(SubtitleTrackSpec(key = "emb_$n", label = label))
            }
        }

        val external = externalSubs.mapIndexedNotNull { index, subFile ->
            val rawName = subFile.mName?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val displayName = rawName.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
            }
            SubtitleTrackSpec(key = "ext_${index}_$rawName", label = "${index + 1}. $displayName")
        }

        val scheme = video.fileUri?.scheme
        val canChoose = scheme == "file" || scheme == "smb"

        return VideoSubtitlesState(
            isLoading = isLoading,
            embeddedTracks = embedded,
            externalTracks = external,
            canChooseLocal = canChoose
        )
    }

    fun buildBadgesFromMetadata(
        video: Video,
        metadata: VideoMetadata,
        hdrBadge: String?
    ): List<String> {
        val videoTrack = metadata.videoTrack
        val width = metadata.videoWidth
        val height = metadata.videoHeight
        val def = when {
            width >= 3800 || height >= 2000 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K
            width >= 1800 || height >= 1000 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P
            width >= 1200 || height >= 700 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P
            width > 0 || height > 0 -> VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_SD
            else -> video.normalizedDefinition
        }
        val audioTracks = (0 until metadata.audioTrackNb).mapNotNull { i ->
            val a = metadata.getAudioTrack(i) ?: return@mapNotNull null
            val (codec, tier) = VideoBadgeFormatter.normalizeAudioCodec(a.format)
            val (ch, chRank) = VideoBadgeFormatter.normalizeChannels(a.channels)
            if (codec != null || ch != null) AudioTrackInfo(codec, tier, ch, chRank) else null
        }
        val bestAudio = audioTracks.maxWithOrNull(
            compareBy<AudioTrackInfo> { it.channelsRank }.thenBy { it.codecTier }
        )

        val badges = ArrayList<String>(5)
        VideoBadgeFormatter.resolutionBadge(def)?.let { badges.add(it) }
        VideoBadgeFormatter.normalizeVideoCodec(videoTrack?.format).first?.let { badges.add(it) }
        hdrBadge?.let { badges.add(it) }
        bestAudio?.badgeLabel?.let { badges.add(it) }
        if (video.is3D || (videoTrack?.s3dMode ?: 0) > 0) badges.add("3D")
        return badges
    }

    fun formatSize(sizeBytes: Long): String =
        if (sizeBytes > 0L) Formatter.formatShortFileSize(appContext, sizeBytes) else ""

    fun formatSourceLabel(uri: Uri?): String {
        if (uri == null) return "Local"
        if (FileUtils.isLocal(uri)) return "Local"
        return uri.scheme?.uppercase(Locale.US) ?: "Network"
    }

    companion object {
        /**
         * Measured HDR transfer characteristic (AVCOL_TRC_* from FFmpeg/avos):
         * 16 = SMPTE ST 2084 (PQ), 18 = ARIB STD-B67 (HLG).
         * Returns null when unmeasured (e.g. background retriever leaves colorTrc == 0).
         */
        internal fun measuredHdrBadge(colorTrc: Int): String? = when (colorTrc) {
            16 -> "PQ"
            18 -> "HLG"
            else -> null
        }

        internal fun resolveResumeState(
            localResumeMs: Int,
            remoteResumeMs: Int,
            durationMs: Int
        ): ResumeState {
            val validLocal = localResumeMs > 0 &&
                localResumeMs != PlayerActivity.LAST_POSITION_END &&
                (durationMs <= 0 || localResumeMs < durationMs)
            val validRemote = remoteResumeMs > 0 &&
                remoteResumeMs != PlayerActivity.LAST_POSITION_END &&
                (durationMs <= 0 || remoteResumeMs < durationMs)

            // Treat positions within 2 seconds of each other as equal
            val distinct = validLocal && validRemote && kotlin.math.abs(localResumeMs - remoteResumeMs) > 2_000

            val localLabel = if (validLocal) formatDuration(localResumeMs) else null
            val remoteLabel = if (validRemote) formatDuration(remoteResumeMs) else null

            val bestResume = when {
                validLocal && validRemote -> maxOf(localResumeMs, remoteResumeMs)
                validLocal -> localResumeMs
                validRemote -> remoteResumeMs
                else -> 0
            }
            val progress = if (durationMs > 0 && bestResume > 0) {
                (bestResume.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            return ResumeState(
                canResumeLocal = validLocal,
                canResumeRemote = validRemote,
                localResumeLabel = localLabel,
                remoteResumeLabel = remoteLabel,
                hasDistinctResumePositions = distinct,
                progressFraction = progress
            )
        }

        internal fun formatDuration(durationMs: Int): String {
            val totalMinutes = (durationMs / 60_000).coerceAtLeast(1)
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            return if (hours > 0) {
                String.format(Locale.US, "%dh %02dm", hours, minutes)
            } else {
                String.format(Locale.US, "%dm", minutes)
            }
        }
    }
}
