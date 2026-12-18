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
package com.archos.mediacenter.video.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.model.VideoKind
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.tv.buildStyledCastText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MobileVideoDetailsScreen(
    uiState: VideoDetailsUiState,
    onBack: () -> Unit,
    onPlay: (PlaybackMode) -> Unit,
    onSelectVersion: (Long) -> Unit,
    onNextEpisode: () -> Unit,
    onAllEpisodes: (Long) -> Unit,
    onRetryProbe: () -> Unit,
    onToggleWatched: () -> Unit,
    onDownloadSubtitles: () -> Unit,
    onChooseSubtitles: () -> Unit,
    onAddToList: () -> Unit,
    onScrap: () -> Unit,
    onUnscrap: () -> Unit,
    onIndex: () -> Unit,
    onUnindex: () -> Unit,
    onDelete: () -> Unit,
    onOpenTrailer: (String) -> Unit,
    onSelectPoster: (Long) -> Unit,
    onSelectBackdrop: (Long) -> Unit,
    onOpenWebLink: (String) -> Unit,
    onOpenClassicDetails: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val bgColor = MaterialTheme.colorScheme.background
    var confirmDeleteDialog by remember(uiState.videoId) { mutableStateOf(false) }

    if (confirmDeleteDialog && uiState.canDelete) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDialog = false },
            title = { Text(stringResource(R.string.delete)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(uiState.technicalSpecs.fileName.ifBlank { uiState.title })
                    if (uiState.technicalSpecs.parentPath.isNotBlank()) {
                        Text(
                            text = uiState.technicalSpecs.parentPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteDialog = false
                        onDelete()
                    }
                ) {
                    Text(stringResource(R.string.confirm_delete_short))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    Scaffold(
        containerColor = bgColor,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.title.ifBlank { "Nova Video Player" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(
                            text = "←",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 20.sp
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = colors.primary)
            }
            return@Scaffold
        }

        if (uiState.isMissing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.file_access_error),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textSecondary
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            if (uiState.backdropModel != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(uiState.backdropModel)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, bgColor)
                                )
                            )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (uiState.posterModel != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(uiState.posterModel)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = uiState.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = uiState.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (!uiState.episodeCode.isNullOrBlank()) {
                            Text(
                                text = listOfNotNull(uiState.episodeCode, uiState.episodeTitle)
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onBackground
                            )
                        }
                        if (uiState.subtitle.isNotBlank()) {
                            Text(
                                text = uiState.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                            )
                        }
                        if (uiState.badges.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                uiState.badges.forEachIndexed { index, badge ->
                                    val isResolution = index == 0 &&
                                        (badge == "UHD" || badge == "FHD" || badge == "HD" || badge == "SD")
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                if (isResolution) {
                                                    colors.primary
                                                } else {
                                                    colors.surfaceVariant.copy(alpha = 0.9f)
                                                }
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = badge,
                                            color = if (isResolution) colors.onPrimary else colors.onSurface,
                                            fontSize = 11.sp,
                                            fontWeight = if (isResolution) FontWeight.Bold else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        if (uiState.genres.isNotBlank()) {
                            Text(
                                text = uiState.genres,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                // Primary playback buttons
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        uiState.hasDistinctResumePositions -> {
                            Button(
                                onClick = { onPlay(PlaybackMode.LOCAL_RESUME) },
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                            ) {
                                Text("${stringResource(R.string.resume)} (${uiState.localResumeLabel})")
                            }
                            OutlinedButton(onClick = { onPlay(PlaybackMode.REMOTE_RESUME) }) {
                                Text("${stringResource(R.string.remote_resume)} (${uiState.remoteResumeLabel})")
                            }
                            OutlinedButton(onClick = { onPlay(PlaybackMode.FROM_START) }) {
                                Text(stringResource(R.string.play_from_beginning))
                            }
                        }
                        uiState.canResumeRemote && !uiState.canResumeLocal -> {
                            Button(
                                onClick = { onPlay(PlaybackMode.REMOTE_RESUME) },
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                            ) {
                                Text("${stringResource(R.string.remote_resume)} (${uiState.remoteResumeLabel})")
                            }
                            OutlinedButton(onClick = { onPlay(PlaybackMode.FROM_START) }) {
                                Text(stringResource(R.string.play_from_beginning))
                            }
                        }
                        uiState.canResumeLocal -> {
                            Button(
                                onClick = { onPlay(PlaybackMode.DEFAULT) },
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                            ) {
                                Text("${stringResource(R.string.resume)} (${uiState.localResumeLabel})")
                            }
                            OutlinedButton(onClick = { onPlay(PlaybackMode.FROM_START) }) {
                                Text(stringResource(R.string.play_from_beginning))
                            }
                        }
                        else -> {
                            Button(
                                onClick = { onPlay(PlaybackMode.FROM_START) },
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                            ) {
                                Text(stringResource(R.string.play_selection))
                            }
                        }
                    }
                    uiState.nextEpisode?.let { next ->
                        OutlinedButton(onClick = onNextEpisode) {
                            Text("${stringResource(R.string.next_episode)} ${next.codeLabel}")
                        }
                    }
                }

                // Secondary actions
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.showId > 0L) {
                        OutlinedButton(onClick = { onAllEpisodes(uiState.showId) }) {
                            Text(stringResource(R.string.list_episodes))
                        }
                    }
                    OutlinedButton(onClick = onToggleWatched) {
                        Text(
                            stringResource(
                                if (uiState.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                            )
                        )
                    }
                    OutlinedButton(onClick = onDownloadSubtitles) {
                        Text(stringResource(R.string.get_subtitles_online))
                    }
                    if (uiState.subtitles.canChooseLocal) {
                        OutlinedButton(onClick = onChooseSubtitles) {
                            Text(stringResource(R.string.get_subtitles_on_drive))
                        }
                    }
                    if (uiState.canAddToList) {
                        OutlinedButton(onClick = onAddToList) {
                            Text(stringResource(R.string.add_to_list))
                        }
                    }
                    if (uiState.canScrap) {
                        OutlinedButton(onClick = onScrap) {
                            Text(stringResource(R.string.leanback_scrap))
                        }
                    }
                    if (uiState.canUnscrap) {
                        OutlinedButton(onClick = onUnscrap) {
                            Text(stringResource(R.string.leanback_unscrap))
                        }
                    }
                    if (uiState.canIndex) {
                        OutlinedButton(onClick = onIndex) {
                            Text(stringResource(R.string.video_browser_index_file))
                        }
                    }
                    if (uiState.canUnindex) {
                        OutlinedButton(onClick = onUnindex) {
                            Text(stringResource(R.string.video_browser_unindex_file))
                        }
                    }
                    if (uiState.canDelete) {
                        OutlinedButton(onClick = { confirmDeleteDialog = true }) {
                            Text(stringResource(R.string.delete))
                        }
                    }
                    OutlinedButton(onClick = onOpenClassicDetails) {
                        Text("Classic Details")
                    }
                }

                // Multi-version selector
                if (uiState.versions.size > 1) {
                    Text(
                        text = "${stringResource(R.string.video_sources)} (${uiState.versions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(uiState.versions, key = { it.videoId }) { version ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (version.isSelected) {
                                    colors.primary.copy(alpha = 0.2f)
                                } else {
                                    colors.surface
                                },
                                border = BorderStroke(
                                    width = if (version.isSelected) 2.dp else 1.dp,
                                    color = if (version.isSelected) colors.primary else colors.textMuted.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .width(200.dp)
                                    .clickable { onSelectVersion(version.videoId) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = listOf(version.sourceLabel, version.fileSizeLabel)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onBackground
                                    )
                                    if (version.badges.isNotEmpty()) {
                                        Text(
                                            text = version.badges.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // File & Streams card
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val specs = uiState.technicalSpecs
                        Text(
                            text = stringResource(R.string.info_tab_file),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground
                        )
                        if (specs.fileName.isNotBlank()) {
                            Text(text = specs.fileName, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (specs.parentPath.isNotBlank()) {
                            Text(
                                text = specs.parentPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                        if (specs.isLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(text = stringResource(R.string.info_processing), style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (specs.isUnreachable) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.file_access_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                                TextButton(onClick = onRetryProbe) {
                                    Text(stringResource(R.string.refresh))
                                }
                            }
                        }
                        if (specs.videoTrackSummary.isNotBlank()) {
                            Text(
                                text = buildString {
                                    append(specs.videoTrackSummary)
                                    specs.hdrBadge?.let { append(" · $it") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface
                            )
                        }
                        specs.audioTracks.forEach { track ->
                            Text(
                                text = track.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface
                            )
                        }
                    }
                }

                // Subtitles card
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val subs = uiState.subtitles
                        Text(
                            text = stringResource(R.string.info_subtitle),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground
                        )
                        subs.embeddedTracks.forEach { track ->
                            Text(text = track.label, style = MaterialTheme.typography.bodySmall)
                        }
                        subs.externalTracks.forEach { track ->
                            Text(text = track.label, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!subs.isLoading && subs.embeddedTracks.isEmpty() && subs.externalTracks.isEmpty()) {
                            Text(
                                text = stringResource(R.string.subtitles_wizard_no_files),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                if (uiState.plot.isNotBlank()) {
                    Text(
                        text = uiState.plot,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (uiState.director.isNotBlank()) {
                    val directorLabel = stringResource(R.string.scrap_director).trimEnd(':', ' ')
                    Text(
                        text = "$directorLabel: ${uiState.director}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                if (uiState.actors.isNotBlank()) {
                    val castLabel = stringResource(R.string.scrap_cast).trimEnd(':', ' ')
                    val styledCast = remember(castLabel, uiState.actors, colors) {
                        buildStyledCastText(
                            prefix = "$castLabel: ",
                            actors = uiState.actors,
                            actorColor = colors.onBackground,
                            roleColor = colors.textMuted
                        )
                    }
                    Text(
                        text = styledCast,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (uiState.trailers.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.scrap_trailer),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.trailers.forEach { trailer ->
                            OutlinedButton(onClick = { onOpenTrailer(trailer.url) }) {
                                Text("▶ ${trailer.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                if (uiState.posters.isNotEmpty()) {
                    val isEpisode = uiState.kind == VideoKind.EPISODE || uiState.kind == VideoKind.ANIME_EPISODE
                    Text(
                        text = stringResource(
                            if (isEpisode) R.string.leanback_season_posters_header else R.string.leanback_posters_header
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(uiState.posters, key = { "m_poster_${it.id}" }) { option ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    width = if (option.isSelected) 2.dp else 1.dp,
                                    color = if (option.isSelected) colors.primary else colors.textMuted.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(2f / 3f)
                                    .clickable { onSelectPoster(option.id) }
                            ) {
                                AsyncImage(
                                    model = option.previewModel,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                if (uiState.backdrops.isNotEmpty()) {
                    val isEpisode = uiState.kind == VideoKind.EPISODE || uiState.kind == VideoKind.ANIME_EPISODE
                    Text(
                        text = stringResource(
                            if (isEpisode) R.string.leanback_tvshow_backdrops_header else R.string.leanback_backdrops_header
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(uiState.backdrops, key = { "m_backdrop_${it.id}" }) { option ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    width = if (option.isSelected) 2.dp else 1.dp,
                                    color = if (option.isSelected) colors.primary else colors.textMuted.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier
                                    .width(180.dp)
                                    .aspectRatio(16f / 9f)
                                    .clickable { onSelectBackdrop(option.id) }
                            ) {
                                AsyncImage(
                                    model = option.previewModel,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                if (uiState.webLinks.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.leanback_weblinks_header),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.webLinks.forEach { link ->
                            OutlinedButton(onClick = { onOpenWebLink(link.url) }) {
                                Text(link.label)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
