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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Scale
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.EpisodeRowItem
import com.archos.mediacenter.video.ui.model.SeasonInfo
import com.archos.mediacenter.video.ui.model.TvShowDetailsUiState
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvShowDetailsScreen(
    uiState: TvShowDetailsUiState,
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
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val scrim = colors.scrim
    val primaryActionFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    var artworkPreviewIsBackdrop by remember { mutableStateOf<Boolean?>(null) }
    var artworkPreviewIndex by remember { mutableStateOf(0) }

    BackHandler(enabled = artworkPreviewIsBackdrop != null) {
        artworkPreviewIsBackdrop = null
    }

    LaunchedEffect(uiState.showId, uiState.isLoading, uiState.isLoadingEpisodes) {
        artworkPreviewIsBackdrop = null
        if (!uiState.isLoading && !uiState.isMissing && !uiState.isLoadingEpisodes && uiState.showId > 0L) {
            listState.scrollToItem(0)
            withFrameNanos { }
            runCatching { primaryActionFocus.requestFocus() }
        }
    }

    val detailsBringIntoViewSpec = remember(density) {
        val marginPx = with(density) { 28.dp.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val trailingEdge = offset + size
                if (offset >= 0f && trailingEdge <= containerSize - marginPx) {
                    return 0f
                }
                if (offset < marginPx) {
                    return offset - marginPx
                }
                if (trailingEdge > containerSize - marginPx) {
                    return (trailingEdge - (containerSize - marginPx))
                        .coerceAtMost(offset - marginPx)
                }
                return 0f
            }
        }
    }

    val rowBringIntoViewSpec = remember(density) {
        val marginPx = with(density) { 44.dp.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val trailingEdge = offset + size
                if (offset < marginPx) {
                    return offset - marginPx
                }
                if (trailingEdge > containerSize - marginPx) {
                    return (trailingEdge - (containerSize - marginPx))
                        .coerceAtMost(offset - marginPx)
                }
                return 0f
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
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

        val backdropRequest = remember(context, uiState.backdropModel) {
            uiState.backdropModel?.let { model ->
                ImageRequest.Builder(context)
                    .data(model)
                    .size(960, 540)
                    .scale(Scale.FILL)
                    .allowRgb565(true)
                    .crossfade(250)
                    .build()
            }
        }
        if (backdropRequest != null) {
            AsyncImage(
                model = backdropRequest,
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
                                0.00f to scrim.copy(alpha = 0.14f),
                                0.50f to scrim.copy(alpha = 0.24f),
                                0.82f to scrim.copy(alpha = 0.72f),
                                1.00f to scrim.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
        }

        CompositionLocalProvider(LocalBringIntoViewSpec provides detailsBringIntoViewSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Section 1: Show Hero
                item(key = "show_hero") {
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
                        Box(
                            modifier = Modifier
                                .sharedPosterElement(key = "tvshow_${uiState.showId}", onlyWhenActive = true)
                                .width(196.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            val posterRequest = remember(context, uiState.activePosterModel) {
                                uiState.activePosterModel?.let { model ->
                                    ImageRequest.Builder(context)
                                        .data(model)
                                        .size(320, 480)
                                        .scale(Scale.FILL)
                                        .crossfade(true)
                                        .build()
                                }
                            }
                            if (posterRequest != null) {
                                AsyncImage(
                                    model = posterRequest,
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
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uiState.title,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (uiState.subtitle.isNotBlank()) {
                                Text(
                                    text = uiState.subtitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textSecondary
                                )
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
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                uiState.resumeEpisode?.let { ep ->
                                    val playLabel = if (ep.progressFraction > 0f) {
                                        "${stringResource(R.string.resume)} ${ep.codeLabel}"
                                    } else {
                                        "${stringResource(R.string.play_selection)} ${ep.codeLabel}"
                                    }
                                    TvShowActionButton(
                                        label = playLabel,
                                        primary = true,
                                        modifier = Modifier.focusRequester(primaryActionFocus),
                                        onClick = onPlayResumeEpisode
                                    )
                                }

                                uiState.selectedSeason?.let { season ->
                                    TvShowActionButton(
                                        label = stringResource(
                                            if (season.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                                        ) + " (S${season.seasonNumber})",
                                        primary = false,
                                        modifier = if (uiState.resumeEpisode == null) {
                                            Modifier.focusRequester(primaryActionFocus)
                                        } else {
                                            Modifier
                                        },
                                        onClick = onToggleSeasonWatched
                                    )
                                }

                                TvShowActionButton(
                                    label = stringResource(
                                        if (uiState.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                                    ),
                                    primary = false,
                                    onClick = onToggleShowWatched
                                )
                            }
                        }
                    }
                }

                // Section 2: Season Poster Selector Row
                if (uiState.seasons.size > 1) {
                    item(key = "seasons") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoViewSpec) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(items = uiState.seasons, key = { "season_${it.seasonNumber}" }) { season ->
                                    TvSeasonPosterCard(
                                        season = season,
                                        fallbackPosterModel = uiState.posterModel,
                                        isSelected = season.seasonNumber == uiState.selectedSeasonNumber,
                                        onClick = { onSelectSeason(season.seasonNumber) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 3: Episodes for Selected Season
                if (uiState.isLoadingEpisodes && uiState.episodes.isEmpty()) {
                    item(key = "episodes_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 44.dp, vertical = 24.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            CircularProgressIndicator(
                                color = colors.primary,
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(24.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                } else if (uiState.episodes.isNotEmpty()) {
                    item(key = "episodes_header") {
                        val seasonLabel = uiState.selectedSeasonNumber?.let { num ->
                            "${stringResource(R.string.episode_season)} $num (${uiState.episodes.size})"
                        } ?: stringResource(R.string.list_episodes)
                        Text(
                            text = seasonLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            modifier = Modifier.padding(horizontal = 44.dp)
                        )
                    }

                    items(items = uiState.episodes, key = { "ep_${it.videoId}" }) { episode ->
                        TvEpisodeCard(
                            episode = episode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 44.dp),
                            onClick = { onEpisodeClick(episode.videoId) }
                        )
                    }
                }

                // Section 4: Cast & Studios
                if (uiState.actors.isNotBlank() || uiState.studios.isNotBlank()) {
                    item(key = "show_cast") {
                        Surface(
                            onClick = {},
                            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = colors.surface.copy(alpha = 0.78f),
                                contentColor = colors.onSurface,
                                focusedContainerColor = colors.surface.copy(alpha = 0.90f),
                                focusedContentColor = colors.onBackground
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.16f))),
                                focusedBorder = Border(BorderStroke(1.5.dp, colors.focusBorder.copy(alpha = 0.75f)))
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 44.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.scrap_cast),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground
                                )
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
                                if (uiState.studios.isNotBlank()) {
                                    Text(
                                        text = uiState.studios,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textMuted
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 5: Trailers
                if (uiState.trailers.isNotEmpty()) {
                    item(key = "show_trailers") {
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

                // Section 6: Show Posters
                if (uiState.posters.isNotEmpty()) {
                    item(key = "show_posters") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.leanback_posters_header),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                modifier = Modifier.padding(horizontal = 44.dp)
                            )
                            CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoViewSpec) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(items = uiState.posters, key = { "show_poster_${it.id}" }) { option ->
                                        val idx = uiState.posters.indexOf(option).coerceAtLeast(0)
                                        TvArtworkOptionCard(
                                            option = option,
                                            isBackdrop = false,
                                            onClick = { onSelectPoster(option.id) },
                                            onLongClick = {
                                                artworkPreviewIndex = idx
                                                artworkPreviewIsBackdrop = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 7: Show Backdrops
                if (uiState.backdrops.isNotEmpty()) {
                    item(key = "show_backdrops") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.leanback_tvshow_backdrops_header),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                modifier = Modifier.padding(horizontal = 44.dp)
                            )
                            CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoViewSpec) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(items = uiState.backdrops, key = { "show_backdrop_${it.id}" }) { option ->
                                        val idx = uiState.backdrops.indexOf(option).coerceAtLeast(0)
                                        TvArtworkOptionCard(
                                            option = option,
                                            isBackdrop = true,
                                            onClick = { onSelectBackdrop(option.id) },
                                            onLongClick = {
                                                artworkPreviewIndex = idx
                                                artworkPreviewIsBackdrop = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 8: Web Links
                if (uiState.webLinks.isNotEmpty()) {
                    item(key = "show_weblinks") {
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
                                    TvShowActionButton(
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

        artworkPreviewIsBackdrop?.let { isBackdrop ->
            val options = if (isBackdrop) uiState.backdrops else uiState.posters
            if (options.isNotEmpty()) {
                TvArtworkLightbox(
                    options = options,
                    currentIndex = artworkPreviewIndex.coerceIn(0, options.lastIndex),
                    isBackdrop = isBackdrop,
                    onIndexChange = { artworkPreviewIndex = it },
                    onApply = { option ->
                        if (isBackdrop) onSelectBackdrop(option.id) else onSelectPoster(option.id)
                        artworkPreviewIsBackdrop = null
                    },
                    onDismiss = { artworkPreviewIsBackdrop = null }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSeasonPosterCard(
    season: SeasonInfo,
    fallbackPosterModel: Any?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val posterModel = season.posterModel ?: fallbackPosterModel
    var imageFailed by remember(posterModel) { mutableStateOf(false) }
    val posterRequest = remember(context, posterModel) {
        posterModel?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(160, 240)
                .scale(Scale.FILL)
                .allowRgb565(true)
                .crossfade(150)
                .build()
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.width(82.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceVariant,
                contentColor = colors.onSurface,
                focusedContainerColor = colors.surfaceVariant,
                focusedContentColor = colors.onBackground
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (isSelected) {
                    Border(BorderStroke(2.dp, colors.primary))
                } else {
                    Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.25f)))
                },
                focusedBorder = Border(BorderStroke(2.dp, colors.focusBorder))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier
                .width(78.dp)
                .aspectRatio(2f / 3f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (posterRequest != null && !imageFailed) {
                    AsyncImage(
                        model = posterRequest,
                        contentDescription = "${stringResource(R.string.episode_season)} ${season.seasonNumber}",
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "S${season.seasonNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textMuted
                        )
                    }
                }

                if (season.isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.watchedBadgeBackground)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "✓",
                            color = colors.watchedBadgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Text(
            text = "${stringResource(R.string.episode_season)} ${season.seasonNumber}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) colors.primary else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (season.watchedCount > 0 && !season.isWatched) {
                "${season.watchedCount}/${season.episodeCount}E"
            } else {
                "${season.episodeCount}E"
            },
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TvEpisodeCard(
    episode: EpisodeRowItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    var imageFailed by remember(episode.posterModel) { mutableStateOf(false) }
    val previewRequest = remember(context, episode.posterModel) {
        episode.posterModel?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(320, 180)
                .scale(Scale.FILL)
                .allowRgb565(true)
                .crossfade(150)
                .build()
        }
    }

    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = 0.78f),
            contentColor = colors.onSurface,
            focusedContainerColor = colors.surface.copy(alpha = 0.94f),
            focusedContentColor = colors.onBackground
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.16f))),
            focusedBorder = Border(BorderStroke(2.dp, colors.focusBorder))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 16:9 Episode preview thumbnail
            Box(
                modifier = Modifier
                    .width(160.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceVariant)
            ) {
                if (previewRequest != null && !imageFailed) {
                    AsyncImage(
                        model = previewRequest,
                        contentDescription = episode.title,
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = episode.codeLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.textMuted
                        )
                    }
                }

                if (episode.isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.watchedBadgeBackground)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "✓",
                            color = colors.watchedBadgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (episode.progressFraction > 0f && !episode.isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(colors.progressTrack)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(episode.progressFraction)
                                .height(4.dp)
                                .background(colors.primary)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = episode.codeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary
                    )
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (episode.durationLabel.isNotBlank()) {
                        Text(
                            text = episode.durationLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textMuted
                        )
                    }
                }

                if (episode.technicalBadges.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        episode.technicalBadges.forEachIndexed { idx, badge ->
                            val isPrimary = idx == 0 && badge == episode.resolutionBadge
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (isPrimary) colors.primary else colors.surfaceVariant.copy(alpha = 0.88f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = badge,
                                    color = if (isPrimary) colors.onPrimary else colors.onSurface,
                                    fontSize = 10.sp,
                                    fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                if (episode.plot.isNotBlank()) {
                    Text(
                        text = episode.plot,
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvShowActionButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(24.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) colors.primary else colors.surface.copy(alpha = 0.85f),
            contentColor = if (primary) colors.onPrimary else colors.onSurface,
            focusedContainerColor = if (primary) colors.onBackground else colors.secondary,
            focusedContentColor = if (primary) colors.background else colors.onSecondary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (primary) {
                Border.None
            } else {
                Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.4f)))
            },
            focusedBorder = Border(BorderStroke(2.dp, colors.focusBorder))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
        )
    }
}
