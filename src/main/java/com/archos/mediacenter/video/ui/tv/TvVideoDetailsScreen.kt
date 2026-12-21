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
package com.archos.mediacenter.video.ui.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.buildStyledCastText
import com.archos.mediacenter.video.ui.common.label
import com.archos.mediacenter.video.ui.common.playbackLabel
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.SubtitleTrackSpec
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.model.VideoKind
import com.archos.mediacenter.video.ui.model.VideoManagementAction
import com.archos.mediacenter.video.ui.model.VideoVersionItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvVideoDetailsScreen(
    uiState: VideoDetailsUiState,
    onPlay: (PlaybackMode) -> Unit,
    onSelectVersion: (Long) -> Unit,
    onNextEpisode: () -> Unit,
    onAllEpisodes: (Long) -> Unit,
    onRetryProbe: () -> Unit,
    onToggleWatched: () -> Unit,
    onDownloadSubtitles: () -> Unit,
    onChooseSubtitles: () -> Unit,
    onManage: (VideoManagementAction) -> Unit,
    onOpenTrailer: (String) -> Unit,
    onSelectPoster: (Long) -> Unit,
    onSelectBackdrop: (Long) -> Unit,
    onOpenWebLink: (String) -> Unit
) {
    val actions = uiState.actions
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val primaryActionFocus = remember { FocusRequester() }
    val nextEpisodeFocus = remember { FocusRequester() }
    val cancelDeleteFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var showMoreActions by remember { mutableStateOf(false) }
    var pendingDeleteConfirm by remember { mutableStateOf(false) }
    // Track whether the last videoId change was an explicit version switch (keep focus on version card)
    var lastVersionSwitchId by remember { mutableLongStateOf(-1L) }

    BackHandler(enabled = showMoreActions || pendingDeleteConfirm) {
        when {
            pendingDeleteConfirm -> pendingDeleteConfirm = false
            else -> showMoreActions = false
        }
    }

    LaunchedEffect(pendingDeleteConfirm) {
        if (pendingDeleteConfirm) {
            runCatching { cancelDeleteFocus.requestFocus() }
        }
    }

    LaunchedEffect(uiState.videoId, uiState.isLoading, uiState.focusNextEpisodeByDefault) {
        pendingDeleteConfirm = false
        if (!uiState.isLoading && !uiState.isMissing && uiState.videoId >= 0L) {
            if (lastVersionSwitchId == uiState.videoId) {
                lastVersionSwitchId = -1L
            } else {
                showMoreActions = false
                if (uiState.focusNextEpisodeByDefault && uiState.nextEpisode != null) {
                    runCatching { nextEpisodeFocus.requestFocus() }
                } else {
                    runCatching { primaryActionFocus.requestFocus() }
                }
                listState.scrollToItem(0)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            actions.primaryPlayback?.let {
                                onPlay(it)
                                return@onPreviewKeyEvent true
                            }
                        }
                        KeyEvent.KEYCODE_MENU -> {
                            showMoreActions = !showMoreActions
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                false
            }
    ) {
        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.primary)
            }
            return
        }

        if (uiState.isMissing) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.file_access_error),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textSecondary
                )
            }
            return
        }

        TvDetailsBackdropLayer(uiState.backdropModel, fadeToBackground = true)

    val coroutineScope = rememberCoroutineScope()
    val detailsBringIntoViewSpec = rememberDetailsBringIntoViewSpec()
    val rowBringIntoViewSpec = rememberDetailsRowBringIntoViewSpec()

    CompositionLocalProvider(LocalBringIntoViewSpec provides detailsBringIntoViewSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(top = TvStatusRowInset),
            contentPadding = PaddingValues(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Section 1: First-viewport Hero (Poster + Metadata + Badges + Primary Actions)
            item(key = "hero") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp)
                        .onFocusChanged { state ->
                            if (state.hasFocus &&
                                (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                            ) {
                                coroutineScope.launch { listState.animateScrollToItem(0) }
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Poster card
                    Box(
                        modifier = Modifier
                            .sharedPosterElement(key = "video_${uiState.videoId}", onlyWhenActive = true)
                            .width(196.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(10.dp))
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
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = uiState.title.ifBlank { "?" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (uiState.isWatched) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.watchedBadgeBackground)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "✓",
                                    color = colors.watchedBadgeText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (uiState.progressFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .background(colors.progressTrack)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(uiState.progressFraction)
                                        .height(5.dp)
                                        .background(colors.primary)
                                )
                            }
                        }
                    }

                    // Right column: Title, Episode line, Subtitle, Badges, Plot preview, Actions
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = uiState.title,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Dedicated episode code + episode title line
                        if (!uiState.episodeCode.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.primary.copy(alpha = 0.24f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = uiState.episodeCode,
                                        color = colors.onBackground,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (!uiState.episodeTitle.isNullOrBlank()) {
                                    Text(
                                        text = uiState.episodeTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.onBackground.copy(alpha = 0.92f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (uiState.subtitle.isNotBlank()) {
                            Text(
                                text = uiState.subtitle,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textSecondary
                            )
                        }

                        // Dedicated technical badges line
                        if (uiState.badges.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                uiState.badges.forEachIndexed { index, badge ->
                                    TvTechnicalBadgePill(
                                        label = badge,
                                        isAccent = index == 0 &&
                                            (badge == "UHD" || badge == "FHD" || badge == "HD" || badge == "SD")
                                    )
                                }
                            }
                        }

                        if (uiState.genres.isNotBlank()) {
                            Text(
                                text = uiState.genres,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (uiState.plot.isNotBlank()) {
                            Text(
                                text = uiState.plot,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Action Row 1: Primary Playback + Restart + Next Episode
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Keep the focus node mounted while the preview is replaced by the file.
                            actions.playback.ifEmpty { listOf(PlaybackMode.FROM_START) }.forEachIndexed { index, mode ->
                                TvDetailsActionButton(
                                    label = uiState.playbackLabel(mode),
                                    primary = index == 0,
                                    modifier = if (index == 0) Modifier.focusRequester(primaryActionFocus) else Modifier,
                                    onClick = { if (actions.primaryPlayback != null) onPlay(mode) }
                                )
                            }

                            actions.nextEpisode?.let { next ->
                                TvDetailsActionButton(
                                    label = "${stringResource(R.string.next_episode)} ${next.codeLabel}",
                                    primary = uiState.focusNextEpisodeByDefault,
                                    modifier = Modifier.focusRequester(nextEpisodeFocus),
                                    onClick = onNextEpisode
                                )
                            }
                        }

                        if (actions.primaryPlayback != null) FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            actions.showId?.let { showId ->
                                TvDetailsActionButton(
                                    label = stringResource(R.string.list_episodes),
                                    primary = false,
                                    onClick = { onAllEpisodes(showId) }
                                )
                            }
                            TvDetailsActionButton(
                                label = stringResource(
                                    if (uiState.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                                ),
                                primary = false,
                                onClick = onToggleWatched
                            )
                            TvDetailsActionButton(
                                label = stringResource(R.string.get_subtitles_online),
                                primary = false,
                                onClick = onDownloadSubtitles
                            )
                            if (actions.canChooseSubtitles) {
                                TvDetailsActionButton(
                                    label = stringResource(R.string.get_subtitles_on_drive),
                                    primary = false,
                                    onClick = onChooseSubtitles
                                )
                            }
                            TvDetailsActionButton(
                                label = if (showMoreActions) "✕" else "⋯",
                                primary = false,
                                onClick = {
                                    showMoreActions = !showMoreActions
                                    if (!showMoreActions) pendingDeleteConfirm = false
                                }
                            )
                        }

                        if (showMoreActions && actions.management.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                actions.management.forEach { action ->
                                    TvDetailsActionButton(
                                        label = action.label(),
                                        primary = false,
                                        onClick = {
                                            pendingDeleteConfirm = action == VideoManagementAction.DELETE
                                            if (!pendingDeleteConfirm) onManage(action)
                                        }
                                    )
                                }
                            }

                            // Safe 2-step Delete confirmation (Cancel focused by default, held OK blocked)
                            if (pendingDeleteConfirm && actions.canDelete) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surface.copy(alpha = 0.92f))
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = uiState.technicalSpecs.fileName.ifBlank { uiState.title },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onBackground,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (uiState.technicalSpecs.parentPath.isNotBlank()) {
                                            Text(
                                                text = uiState.technicalSpecs.parentPath,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TvDetailsActionButton(
                                                label = stringResource(android.R.string.cancel),
                                                primary = false,
                                                modifier = Modifier.focusRequester(cancelDeleteFocus),
                                                onClick = { pendingDeleteConfirm = false }
                                            )
                                            TvDetailsActionButton(
                                                label = stringResource(R.string.confirm_delete_short),
                                                primary = true,
                                                modifier = Modifier.onPreviewKeyEvent { keyEvent ->
                                                    keyEvent.nativeKeyEvent.repeatCount > 0 &&
                                                        (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                                            keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                                                },
                                                onClick = {
                                                    pendingDeleteConfirm = false
                                                    showMoreActions = false
                                                    onManage(VideoManagementAction.DELETE)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 2: Multi-Version Sources Row (only when multiple files share this title/episode)
            if (uiState.versions.size > 1) {
                item(key = "versions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${stringResource(R.string.video_sources)} (${uiState.versions.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            modifier = Modifier.padding(horizontal = 44.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoViewSpec) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = uiState.versions,
                                    key = { it.videoId }
                                ) { version ->
                                    TvVersionCard(
                                        version = version,
                                        onClick = {
                                            lastVersionSwitchId = version.videoId
                                            onSelectVersion(version.videoId)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 3: Technical Specs & Subtitles (Two-Column Glass Cards)
            item(key = "tech_and_subs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Left: File & Streams card (D-pad scrollable when many audio tracks are present)
                    TvDetailsGlassCard(
                        title = stringResource(R.string.info_tab_file),
                        maxContentHeight = 220.dp,
                        modifier = Modifier.weight(1.15f)
                    ) {
                        val specs = uiState.technicalSpecs
                        if (specs.fileName.isNotBlank()) {
                            Text(
                                text = specs.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (specs.parentPath.isNotBlank()) {
                            Text(
                                text = specs.parentPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (specs.fileSizeLabel.isNotBlank()) {
                            Text(
                                text = specs.fileSizeLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }

                        if (specs.isLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primary
                                )
                                Text(
                                    text = stringResource(R.string.info_processing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                        } else if (specs.isUnreachable) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.file_access_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                TvDetailsActionButton(
                                    label = stringResource(R.string.refresh),
                                    primary = false,
                                    onClick = onRetryProbe
                                )
                            }
                        }

                        if (specs.videoTrackSummary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.preferences_category_video),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                            Text(
                                text = buildString {
                                    append(specs.videoTrackSummary)
                                    specs.hdrBadge?.let { append("  ·  $it") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface
                            )
                        }

                        if (specs.audioTracks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.info_audio),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                            specs.audioTracks.forEach { track ->
                                Text(
                                    text = track.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurface
                                )
                            }
                        }
                    }

                    // Right: Subtitles card (2-column layout for >5 tracks + D-pad scrollable when tall)
                    TvDetailsGlassCard(
                        title = stringResource(R.string.info_subtitle),
                        maxContentHeight = 220.dp,
                        modifier = Modifier.weight(0.85f)
                    ) {
                        val subs = uiState.subtitles
                        if (subs.isLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primary
                                )
                                Text(
                                    text = stringResource(R.string.info_processing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                        } else if (subs.embeddedTracks.isEmpty() && subs.externalTracks.isEmpty()) {
                            Text(
                                text = stringResource(R.string.subtitles_wizard_no_files),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        } else {
                            if (subs.embeddedTracks.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.leanback_subtitles_integrated),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                TvSubtitleTracksGrid(tracks = subs.embeddedTracks)
                            }
                            if (subs.externalTracks.isNotEmpty()) {
                                if (subs.embeddedTracks.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                                Text(
                                    text = stringResource(R.string.leanback_subtitles_external),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                TvSubtitleTracksGrid(tracks = subs.externalTracks)
                            }
                        }
                    }
                }
            }

            // Section 4: Full Synopsis & Cast / Crew
            if (uiState.plot.isNotBlank() || uiState.director.isNotBlank() || uiState.actors.isNotBlank()) {
                item(key = "cast_and_plot") {
                    TvDetailsGlassCard(
                        title = stringResource(R.string.scrap_cast),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 44.dp)
                    ) {
                        if (uiState.plot.isNotBlank()) {
                            Text(
                                text = uiState.plot,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface
                            )
                        }
                        if (uiState.director.isNotBlank()) {
                            val directorLabel = stringResource(R.string.scrap_director).trimEnd(':', ' ')
                            val directorText = remember(directorLabel, uiState.director, colors) {
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = colors.textMuted, fontWeight = FontWeight.Medium)) {
                                        append("$directorLabel: ")
                                    }
                                    withStyle(SpanStyle(color = colors.onBackground, fontWeight = FontWeight.Medium)) {
                                        append(uiState.director)
                                    }
                                }
                            }
                            Text(
                                text = directorText,
                                style = MaterialTheme.typography.bodySmall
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
                    }
                }
            }

            // Section 5: Trailers
            if (uiState.trailers.isNotEmpty()) {
                item(key = "trailers") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.scrap_trailer),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            modifier = Modifier.padding(horizontal = 44.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoViewSpec) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(items = uiState.trailers, key = { it.key }) { trailer ->
                                    TvTrailerCard(
                                        trailer = trailer,
                                        onClick = { onOpenTrailer(trailer.url) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val isEpisode = uiState.kind == VideoKind.EPISODE || uiState.kind == VideoKind.ANIME_EPISODE
            groupArtwork(
                prefix = "",
                posters = uiState.posters,
                backdrops = uiState.backdrops,
                posterTitle = if (isEpisode) R.string.leanback_season_posters_header else R.string.leanback_posters_header,
                backdropTitle = if (isEpisode) R.string.leanback_tvshow_backdrops_header else R.string.leanback_backdrops_header,
                onSelectPoster = onSelectPoster,
                onSelectBackdrop = onSelectBackdrop
            )

            // Section 8: Web Links (TMDb / IMDb)
            if (uiState.webLinks.isNotEmpty()) {
                item(key = "web_links") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 44.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.leanback_weblinks_header),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.webLinks.forEach { link ->
                                TvDetailsActionButton(
                                    label = link.label,
                                    primary = false,
                                    onClick = { onOpenWebLink(link.url) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TvSubtitleTracksGrid(
    tracks: List<SubtitleTrackSpec>
) {
    val colors = NovaTheme.colors
    if (tracks.size <= 5) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            tracks.forEach { track ->
                Text(
                    text = track.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        val splitIndex = (tracks.size + 1) / 2
        val leftCol = tracks.subList(0, splitIndex)
        val rightCol = tracks.subList(splitIndex, tracks.size)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                leftCol.forEach { track ->
                    Text(
                        text = track.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                rightCol.forEach { track ->
                    Text(
                        text = track.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TvTechnicalBadgePill(
    label: String,
    isAccent: Boolean
) {
    val colors = NovaTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (isAccent) colors.primary else colors.surfaceVariant.copy(alpha = 0.88f)
            )
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            color = if (isAccent) colors.onPrimary else colors.onSurface,
            fontSize = 11.sp,
            fontWeight = if (isAccent) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TvVersionCard(
    version: VideoVersionItem,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (version.isSelected) {
                colors.primary.copy(alpha = 0.24f)
            } else {
                colors.surface.copy(alpha = 0.86f)
            },
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary.copy(alpha = 0.36f),
            focusedContentColor = colors.onBackground
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    width = if (version.isSelected) 2.dp else 1.dp,
                    color = if (version.isSelected) colors.primary else colors.textMuted.copy(alpha = 0.3f)
                )
            ),
            focusedBorder = Border(BorderStroke(2.dp, colors.focusBorder))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        modifier = Modifier.width(236.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = version.sourceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground
                )
                if (version.fileSizeLabel.isNotBlank()) {
                    Text(
                        text = version.fileSizeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
            if (version.badges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    version.badges.forEachIndexed { idx, badge ->
                        TvTechnicalBadgePill(
                            label = badge,
                            isAccent = idx == 0 &&
                                (badge == "UHD" || badge == "FHD" || badge == "HD" || badge == "SD")
                        )
                    }
                }
            }
        }
    }
}
