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

import androidx.compose.runtime.Immutable

enum class VideoKind {
    MOVIE,
    EPISODE,
    ANIME_MOVIE,
    ANIME_EPISODE,
    UNSCRAPED
}

enum class PlaybackMode {
    DEFAULT,
    LOCAL_RESUME,
    REMOTE_RESUME,
    FROM_START
}

@Immutable
data class VideoVersionItem(
    val videoId: Long,
    val sourceLabel: String,
    val badges: List<String>,
    val fileSizeLabel: String,
    val isSelected: Boolean
)

@Immutable
data class AudioTrackSpec(
    val key: String,
    val label: String
)

@Immutable
data class SubtitleTrackSpec(
    val key: String,
    val label: String
)

@Immutable
data class VideoTechnicalSpecsState(
    val isLoading: Boolean = false,
    val isUnreachable: Boolean = false,
    val fileName: String = "",
    val parentPath: String = "",
    val fileSizeLabel: String = "",
    val videoTrackSummary: String = "",
    val hdrBadge: String? = null,
    val audioTracks: List<AudioTrackSpec> = emptyList()
)

@Immutable
data class VideoSubtitlesState(
    val isLoading: Boolean = false,
    val embeddedTracks: List<SubtitleTrackSpec> = emptyList(),
    val externalTracks: List<SubtitleTrackSpec> = emptyList(),
    val canChooseLocal: Boolean = false
)

@Immutable
data class NextEpisodeInfo(
    val videoId: Long,
    val codeLabel: String,
    val title: String
)

@Immutable
data class TrailerItem(
    val key: String,
    val name: String,
    val site: String,
    val url: String
)

@Immutable
data class ArtworkOption(
    val id: Long,
    val previewModel: Any,
    val fullModel: Any = previewModel,
    val isSelected: Boolean
)

@Immutable
data class WebLinkItem(
    val label: String,
    val url: String
)

@Immutable
data class VideoPreviewSeed(
    val videoId: Long,
    val title: String,
    val subtitle: String,
    val plot: String,
    val posterModel: Any?,
    val backdropModel: Any?,
    val resolutionBadge: String? = null,
    val technicalBadges: List<String> = emptyList()
)

@Immutable
data class VideoDetailsUiState(
    val isLoading: Boolean = true,
    val isMissing: Boolean = false,
    val videoId: Long = -1L,
    val kind: VideoKind = VideoKind.UNSCRAPED,
    val title: String = "",
    val episodeCode: String? = null,
    val episodeTitle: String? = null,
    val subtitle: String = "",
    val plot: String = "",
    val durationLabel: String = "",
    val localResumeLabel: String? = null,
    val remoteResumeLabel: String? = null,
    val hasDistinctResumePositions: Boolean = false,
    val progressFraction: Float = 0f,
    val canResumeLocal: Boolean = false,
    val canResumeRemote: Boolean = false,
    val isWatched: Boolean = false,
    val posterModel: Any? = null,
    val backdropModel: Any? = null,
    val badges: List<String> = emptyList(),
    val director: String = "",
    val actors: String = "",
    val genres: String = "",
    val showId: Long = -1L,
    val nextEpisode: NextEpisodeInfo? = null,
    val focusNextEpisodeByDefault: Boolean = false,
    val versions: List<VideoVersionItem> = emptyList(),
    val technicalSpecs: VideoTechnicalSpecsState = VideoTechnicalSpecsState(),
    val subtitles: VideoSubtitlesState = VideoSubtitlesState(),
    val filePath: String = "",
    val fileSizeLabel: String = "",
    val isIndexed: Boolean = false,
    val hasScraperData: Boolean = false,
    val canDelete: Boolean = false,
    val trailers: List<TrailerItem> = emptyList(),
    val posters: List<ArtworkOption> = emptyList(),
    val backdrops: List<ArtworkOption> = emptyList(),
    val webLinks: List<WebLinkItem> = emptyList()
) {
    val canResume: Boolean
        get() = canResumeLocal || canResumeRemote

    val resumeLabel: String?
        get() = localResumeLabel ?: remoteResumeLabel

    val canScrap: Boolean
        get() = isIndexed && !hasScraperData

    val canUnscrap: Boolean
        get() = isIndexed && hasScraperData

    val canAddToList: Boolean
        get() = isIndexed && hasScraperData

    val canIndex: Boolean
        get() = !isIndexed

    val canUnindex: Boolean
        get() = isIndexed
}
