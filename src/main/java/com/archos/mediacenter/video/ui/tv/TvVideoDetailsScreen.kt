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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.VideoDetailsUiState
import com.archos.mediacenter.video.ui.theme.NovaTheme

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvVideoDetailsScreen(
    uiState: VideoDetailsUiState,
    onPlayFromStart: () -> Unit,
    onResume: () -> Unit,
    onToggleWatched: () -> Unit,
    onDownloadSubtitles: () -> Unit,
    onOpenClassicDetails: () -> Unit
) {
    val colors = NovaTheme.colors
    val scrim = colors.scrim
    val context = LocalContext.current
    val primaryFocus = remember { FocusRequester() }

    LaunchedEffect(uiState.isLoading) {
        if (!uiState.isLoading) {
            runCatching { primaryFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        if (uiState.backdropModel != null) {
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
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to scrim.copy(alpha = 0.82f),
                                0.52f to scrim.copy(alpha = 0.50f),
                                0.82f to scrim.copy(alpha = 0.16f),
                                1.00f to scrim.copy(alpha = 0.08f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.55f to scrim.copy(alpha = 0.20f),
                                0.85f to scrim.copy(alpha = 0.72f),
                                1.00f to scrim
                            )
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Poster card
            Box(
                modifier = Modifier
                    .width(210.dp)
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
                            .padding(16.dp),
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
                            .padding(10.dp)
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

            // Right: Metadata + Actions
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = uiState.title,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.subtitle.isNotBlank()) {
                        Text(
                            text = uiState.subtitle,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textSecondary
                        )
                    }
                    uiState.badges.forEachIndexed { index, badge ->
                        val isResolution = index == 0 && (badge == "UHD" || badge == "FHD" || badge == "HD" || badge == "SD")
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (isResolution) {
                                        colors.primary
                                    } else {
                                        colors.surfaceVariant.copy(alpha = 0.88f)
                                    }
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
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

                if (uiState.genres.isNotBlank()) {
                    Text(
                        text = uiState.genres,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }

                if (uiState.plot.isNotBlank()) {
                    Text(
                        text = uiState.plot,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Primary Action Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.canResume) {
                        Button(
                            onClick = onResume,
                            modifier = Modifier.focusRequester(primaryFocus)
                        ) {
                            val label = uiState.resumeLabel?.let {
                                "${stringResource(R.string.resume)} ($it)"
                            } ?: stringResource(R.string.resume)
                            Text(text = label)
                        }
                        OutlinedButton(onClick = onPlayFromStart) {
                            Text(text = stringResource(R.string.play_from_beginning))
                        }
                    } else {
                        Button(
                            onClick = onPlayFromStart,
                            modifier = Modifier.focusRequester(primaryFocus)
                        ) {
                            Text(text = stringResource(R.string.play_selection))
                        }
                    }

                    OutlinedButton(onClick = onToggleWatched) {
                        Text(
                            text = if (uiState.isWatched) {
                                stringResource(R.string.mark_as_not_watched)
                            } else {
                                stringResource(R.string.mark_as_watched)
                            }
                        )
                    }
                }

                // Secondary Action Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onDownloadSubtitles) {
                        Text(text = stringResource(R.string.get_subtitles_on_drive))
                    }
                    OutlinedButton(onClick = onOpenClassicDetails) {
                        Text(text = stringResource(R.string.modern_classic_details))
                    }
                }

                if (uiState.director.isNotBlank() || uiState.actors.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    if (uiState.director.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.scrap_director)} ${uiState.director}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (uiState.actors.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.scrap_cast)} ${uiState.actors}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (uiState.filePath.isNotBlank()) {
                    val fileInfo = if (uiState.fileSizeLabel.isNotBlank()) {
                        "${uiState.filePath} (${uiState.fileSizeLabel})"
                    } else {
                        uiState.filePath
                    }
                    Text(
                        text = fileInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
