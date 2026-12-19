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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.archos.mediacenter.video.ui.model.CollectionDetailsUiState
import com.archos.mediacenter.video.ui.model.CollectionMovieItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvCollectionDetailsScreen(
    uiState: CollectionDetailsUiState,
    onPlayResumeMovie: () -> Unit,
    onMovieClick: (Long) -> Unit,
    onToggleCollectionWatched: () -> Unit,
    onSelectArtwork: (Long, Boolean) -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val primaryActionFocus = remember { FocusRequester() }
    val movieFocus = remember { FocusRequester() }
    var selectedMovieId by rememberSaveable(uiState.collectionId) { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val detailsBringIntoViewSpec = rememberDetailsBringIntoViewSpec(28.dp)

    LaunchedEffect(uiState.collectionId, uiState.isLoading, uiState.isLoadingMovies) {
        if (!uiState.isLoading && !uiState.isMissing && !uiState.isLoadingMovies && uiState.collectionId > 0L) {
            val index = uiState.movies.indexOfFirst { it.videoId == selectedMovieId }
            // The hero and section heading precede the movie cards.
            if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index + 2 }) {
                listState.scrollToItem(index + 2)
            }
            withFrameNanos { }
            // A refresh can remove the movie while the list is settling.
            runCatching { if (index >= 0) movieFocus.requestFocus() else primaryActionFocus.requestFocus() }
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

        TvDetailsBackdropLayer(backdropModel = uiState.backdropModel)

        CompositionLocalProvider(LocalBringIntoViewSpec provides detailsBringIntoViewSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Section 1: Collection Hero
                item(key = "collection_hero") {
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
                                .sharedPosterElement(
                                    key = "collection_${uiState.collectionId}",
                                    onlyWhenActive = true
                                )
                                .width(196.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            val posterRequest = remember(context, uiState.posterModel) {
                                uiState.posterModel?.let { model ->
                                    ImageRequest.Builder(context)
                                        .data(model)
                                        .size(320, 480)
                                        .scale(Scale.FILL)
                                        .crossfade(true)
                                        .build()
                                }
                            }
                            var posterFailed by remember(uiState.posterModel) { mutableStateOf(false) }
                            if (posterRequest != null && !posterFailed) {
                                AsyncImage(
                                    model = posterRequest,
                                    onError = { posterFailed = true },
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
                            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            TvDetailsPlotAndCast(uiState.plot, uiState.actors)

                            Spacer(modifier = Modifier.height(6.dp))

                            if (!uiState.isLoadingMovies) FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                uiState.resumeMovie?.let { movie ->
                                    val prefix = stringResource(
                                        if (movie.progressFraction > 0f) R.string.resume else R.string.play_selection
                                    )
                                    TvDetailsActionButton(
                                        label = "$prefix · ${movie.title}",
                                        primary = true,
                                        modifier = Modifier.focusRequester(primaryActionFocus),
                                        onClick = onPlayResumeMovie
                                    )
                                }

                                TvDetailsActionButton(
                                    label = stringResource(
                                        if (uiState.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                                    ),
                                    primary = false,
                                    modifier = if (uiState.resumeMovie == null) {
                                        Modifier.focusRequester(primaryActionFocus)
                                    } else {
                                        Modifier
                                    },
                                    onClick = onToggleCollectionWatched
                                )
                            }
                        }
                    }
                }

                // Section 2: Movies in the Saga
                if (uiState.isLoadingMovies && uiState.movies.isEmpty()) {
                    item(key = "collection_movies_loading") {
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
                } else if (uiState.movies.isNotEmpty()) {
                    item(key = "collection_movies_header") {
                        Text(
                            text = "${stringResource(R.string.movies)} (${uiState.movies.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            modifier = Modifier.padding(horizontal = 44.dp)
                        )
                    }

                    items(items = uiState.movies, key = { "coll_movie_${it.videoId}" }) { movie ->
                        TvCollectionMovieCard(
                            movie = movie,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 44.dp)
                                .then(if (movie.videoId == selectedMovieId) Modifier.focusRequester(movieFocus) else Modifier),
                            onClick = {
                                selectedMovieId = movie.videoId
                                onMovieClick(movie.videoId)
                            }
                        )
                    }
                }

                if (uiState.actors.isNotBlank()) {
                    item(key = "collection_cast") {
                        TvDetailsCastCard(uiState.actors)
                    }
                }

                if (uiState.posters.isNotEmpty()) {
                    item(key = "collection_posters") {
                        TvDetailsArtworkRow(
                            title = stringResource(R.string.leanback_posters_header),
                            options = uiState.posters,
                            isBackdrop = false,
                            onSelect = { onSelectArtwork(it, false) }
                        )
                    }
                }

                if (uiState.backdrops.isNotEmpty()) {
                    item(key = "collection_backdrops") {
                        TvDetailsArtworkRow(
                            title = stringResource(R.string.leanback_backdrops_header),
                            options = uiState.backdrops,
                            isBackdrop = true,
                            onSelect = { onSelectArtwork(it, true) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvCollectionMovieCard(
    movie: CollectionMovieItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    var imageFailed by remember(movie.posterModel) { mutableStateOf(false) }
    val posterRequest = remember(context, movie.posterModel) {
        movie.posterModel?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(160, 240)
                .scale(Scale.FILL)
                .allowRgb565(true)
                .crossfade(150)
                .build()
        }
    }

    val metaText = remember(movie.year, movie.rating, movie.durationLabel) {
        buildList {
            if (movie.year > 0) add(movie.year.toString())
            if (movie.rating > 0f) add(String.format(Locale.US, "★ %.1f", movie.rating))
            if (movie.durationLabel.isNotBlank()) add(movie.durationLabel)
        }.joinToString(" · ")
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
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surfaceVariant)
            ) {
                if (posterRequest != null && !imageFailed) {
                    AsyncImage(
                        model = posterRequest,
                        contentDescription = movie.title,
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
                            text = if (movie.year > 0) movie.year.toString() else "?",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textMuted
                        )
                    }
                }

                if (movie.isWatched) {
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

                if (movie.progressFraction > 0f && !movie.isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(colors.progressTrack)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(movie.progressFraction)
                                .height(3.dp)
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
                        text = movie.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (metaText.isNotBlank()) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textMuted
                        )
                    }
                }

                TvDetailsTechnicalBadges(
                    badges = movie.technicalBadges,
                    resolutionBadge = movie.resolutionBadge
                )

                if (movie.plot.isNotBlank()) {
                    Text(
                        text = movie.plot,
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
