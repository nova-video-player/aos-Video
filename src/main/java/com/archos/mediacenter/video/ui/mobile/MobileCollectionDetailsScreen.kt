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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.HomeVideoItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.CollectionDetailsUiState
import com.archos.mediacenter.video.ui.theme.NovaTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MobileCollectionDetailsScreen(
    uiState: CollectionDetailsUiState,
    onBack: () -> Unit,
    onPlayResumeMovie: () -> Unit,
    onMovieClick: (Long) -> Unit,
    onToggleCollectionWatched: () -> Unit,
    onSelectArtwork: (Long, Boolean) -> Unit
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
                        Text("←")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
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

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "mobile_coll_hero") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .aspectRatio(2f / 3f)
                            .sharedPosterElement("collection_${uiState.collectionId}", onlyWhenActive = true)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceVariant)
                    ) {
                        if (uiState.posterModel != null) {
                            AsyncImage(
                                model = uiState.posterModel,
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
                            style = MaterialTheme.typography.headlineSmall,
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
                    }
                }
            }

            item(key = "mobile_coll_actions") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.resumeMovie?.let { movie ->
                        val prefix = stringResource(
                            if (movie.progressFraction > 0f) R.string.resume else R.string.play_selection
                        )
                        Button(
                            onClick = onPlayResumeMovie,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                        ) {
                            Text("$prefix · ${movie.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(enabled = !uiState.isLoadingMovies, onClick = onToggleCollectionWatched) {
                        Text(
                            stringResource(
                                if (uiState.isWatched) R.string.mark_as_not_watched else R.string.mark_as_watched
                            )
                        )
                    }
                }
            }

            if (uiState.plot.isNotBlank()) {
                item(key = "mobile_coll_plot") {
                    Text(
                        text = uiState.plot,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface
                    )
                }
            }

            if (uiState.actors.isNotBlank()) {
                item(key = "mobile_coll_cast") {
                    MobileDetailsCast(uiState.actors)
                }
            }

            items(uiState.movies, key = { "m_coll_movie_${it.videoId}" }) { movie ->
                val meta = buildList {
                    if (movie.durationLabel.isNotEmpty()) add(movie.durationLabel)
                    addAll(movie.technicalBadges)
                    if (movie.year > 0) add(movie.year.toString())
                    if (movie.rating > 0f) add(String.format(Locale.US, "★ %.1f", movie.rating))
                }.joinToString(" · ")
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onMovieClick(movie.videoId) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.surfaceVariant)
                        ) {
                            if (movie.posterModel != null) {
                                AsyncImage(
                                    model = movie.posterModel,
                                    contentDescription = movie.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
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
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                if (movie.isWatched) {
                                    Text("✓", color = colors.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                            }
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

            if (uiState.posters.isNotEmpty()) {
                item(key = "mobile_collection_posters") {
                    MobileDetailsArtworkRow(
                        title = stringResource(R.string.leanback_posters_header),
                        options = uiState.posters,
                        isBackdrop = false,
                        onSelect = { onSelectArtwork(it, false) }
                    )
                }
            }

            if (uiState.backdrops.isNotEmpty()) {
                item(key = "mobile_collection_backdrops") {
                    MobileDetailsArtworkRow(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileCollectionsScreen(
    anime: Boolean,
    items: List<HomeVideoItem>,
    loading: Boolean,
    hasError: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onClick: (HomeVideoItem) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (anime) R.string.anime_collections else R.string.movie_collections)) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (hasError) {
                TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.error) + " · " + stringResource(R.string.refresh))
                }
            }
            if (items.isEmpty() && !hasError) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (loading) CircularProgressIndicator()
                    else Text(
                        stringResource(if (anime) R.string.you_have_no_anime_collections else R.string.you_have_no_movie_collections)
                    )
                }
            } else if (items.isNotEmpty()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(116.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(items, key = { it.posterKey }) { item ->
                        MobilePosterCard(item, Modifier.fillMaxWidth(), onClick)
                    }
                }
            }
        }
    }
}
