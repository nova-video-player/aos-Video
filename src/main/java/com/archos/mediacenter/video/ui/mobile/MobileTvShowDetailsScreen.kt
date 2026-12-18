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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.TvShowDetailsUiState
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.tv.buildStyledCastText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MobileTvShowDetailsScreen(
    uiState: TvShowDetailsUiState,
    onBack: () -> Unit,
    onPlayResumeEpisode: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onEpisodeClick: (Long) -> Unit,
    onToggleSeasonWatched: () -> Unit,
    onToggleShowWatched: () -> Unit,
    onOpenTrailer: (String) -> Unit,
    onSelectPoster: (Long) -> Unit,
    onSelectBackdrop: (Long) -> Unit,
    onOpenWebLink: (String) -> Unit
) {
    val colors = NovaTheme.colors

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                    containerColor = colors.surface,
                    titleContentColor = colors.onSurface
                )
            )
        }
    ) { paddingValues ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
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
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.file_access_error),
                    color = colors.textSecondary
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "mobile_show_hero") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(116.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceVariant)
                    ) {
                        if (uiState.activePosterModel != null) {
                            AsyncImage(
                                model = uiState.activePosterModel,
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
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground
                        )
                        if (uiState.subtitle.isNotBlank()) {
                            Text(
                                text = uiState.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                        if (uiState.genres.isNotBlank()) {
                            Text(
                                text = uiState.genres,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            }

            item(key = "mobile_show_actions") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.resumeEpisode?.let { ep ->
                        Button(
                            onClick = onPlayResumeEpisode,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                        ) {
                            Text(
                                if (ep.progressFraction > 0f) {
                                    "${stringResource(R.string.resume)} ${ep.codeLabel}"
                                } else {
                                    "${stringResource(R.string.play_selection)} ${ep.codeLabel}"
                                }
                            )
                        }
                    }
                    uiState.selectedSeason?.let { season ->
                        OutlinedButton(onClick = onToggleSeasonWatched) {
                            Text(
                                stringResource(
                                    if (season.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                                ) + " (S${season.seasonNumber})"
                            )
                        }
                    }
                    OutlinedButton(onClick = onToggleShowWatched) {
                        Text(
                            stringResource(
                                if (uiState.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                            )
                        )
                    }
                }
            }

            if (uiState.plot.isNotBlank()) {
                item(key = "mobile_show_plot") {
                    Text(
                        text = uiState.plot,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface
                    )
                }
            }

            if (uiState.actors.isNotBlank()) {
                item(key = "mobile_show_cast") {
                    val castLabel = stringResource(R.string.scrap_cast).trimEnd(':', ' ')
                    val styledCast = remember(castLabel, uiState.actors, colors) {
                        buildStyledCastText(
                            prefix = "$castLabel: ",
                            actors = uiState.actors,
                            actorColor = colors.onBackground,
                            roleColor = colors.textMuted
                        )
                    }
                    Text(text = styledCast, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (uiState.seasons.size > 1) {
                item(key = "mobile_seasons") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(uiState.seasons, key = { "m_season_${it.seasonNumber}" }) { season ->
                            val isSelected = season.seasonNumber == uiState.selectedSeasonNumber
                            val seasonPoster = season.posterModel ?: uiState.posterModel
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .width(76.dp)
                                    .clickable { onSelectSeason(season.seasonNumber) }
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colors.surfaceVariant,
                                    border = if (isSelected) {
                                        BorderStroke(2.dp, colors.primary)
                                    } else {
                                        BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.25f))
                                    },
                                    modifier = Modifier
                                        .width(72.dp)
                                        .aspectRatio(2f / 3f)
                                ) {
                                    if (seasonPoster != null) {
                                        AsyncImage(
                                            model = seasonPoster,
                                            contentDescription = "${stringResource(R.string.episode_season)} ${season.seasonNumber}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "S${season.seasonNumber}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.textMuted
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${stringResource(R.string.episode_season)} ${season.seasonNumber}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.primary else colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            items(uiState.episodes, key = { "m_ep_${it.videoId}" }) { ep ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEpisodeClick(ep.videoId) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(116.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceVariant)
                        ) {
                            if (ep.posterModel != null) {
                                AsyncImage(
                                    model = ep.posterModel,
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ep.codeLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textMuted
                                    )
                                }
                            }
                            if (ep.progressFraction > 0f && !ep.isWatched) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .background(colors.progressTrack)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ep.progressFraction)
                                            .height(3.dp)
                                            .background(colors.primary)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ep.codeLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary
                                )
                                Text(
                                    text = ep.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (ep.isWatched) {
                                    Text("✓", color = colors.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (ep.plot.isNotBlank()) {
                                Text(
                                    text = ep.plot,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.trailers.isNotEmpty()) {
                item(key = "mobile_show_trailers") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }
            }

            if (uiState.posters.isNotEmpty()) {
                item(key = "mobile_show_posters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.leanback_posters_header),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(uiState.posters, key = { "ms_poster_${it.id}" }) { option ->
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
                }
            }

            if (uiState.backdrops.isNotEmpty()) {
                item(key = "mobile_show_backdrops") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.leanback_tvshow_backdrops_header),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(uiState.backdrops, key = { "ms_backdrop_${it.id}" }) { option ->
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
                }
            }

            if (uiState.webLinks.isNotEmpty()) {
                item(key = "mobile_show_weblinks") {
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
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
