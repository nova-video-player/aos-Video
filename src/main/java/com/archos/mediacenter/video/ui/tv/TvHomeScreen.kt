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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvHomeScreen(
    uiState: HomeUiState,
    onVideoClick: (HomeVideoItem) -> Unit,
    onNavigate: (HomeDestination) -> Unit
) {
    var focusedItem by remember { mutableStateOf<HomeVideoItem?>(null) }
    val heroItem = focusedItem ?: uiState.firstAvailableItem

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TvSidebarRail(
            nonScrapedCount = uiState.nonScrapedCount,
            onNavigate = onNavigate
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "hero") {
                TvHeroHeader(item = heroItem)
            }

            if (uiState.showWatchingUpNext && uiState.watchingUpNext.isNotEmpty()) {
                item(key = "watching_up_next") {
                    TvVideoRow(
                        title = stringResource(R.string.watching_up_next),
                        items = uiState.watchingUpNext,
                        onFocus = { focusedItem = it },
                        onClick = onVideoClick
                    )
                }
            }

            if (uiState.showLastAdded && uiState.lastAdded.isNotEmpty()) {
                item(key = "last_added") {
                    TvVideoRow(
                        title = stringResource(R.string.recently_added),
                        items = uiState.lastAdded,
                        onFocus = { focusedItem = it },
                        onClick = onVideoClick
                    )
                }
            }

            if (uiState.showLastPlayed && uiState.lastPlayed.isNotEmpty()) {
                item(key = "last_played") {
                    TvVideoRow(
                        title = stringResource(R.string.recently_played),
                        items = uiState.lastPlayed,
                        onFocus = { focusedItem = it },
                        onClick = onVideoClick
                    )
                }
            }

            if (!uiState.isLoading && !uiState.hasAnyVideos) {
                item(key = "empty") {
                    TvEmptyLibraryState(onNavigate = onNavigate)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSidebarRail(
    nonScrapedCount: Int,
    onNavigate: (HomeDestination) -> Unit
) {
    Column(
        modifier = Modifier
            .width(228.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "NOVA",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        TvRailItem(
            label = stringResource(R.string.movies),
            onClick = { onNavigate(HomeDestination.MOVIES) }
        )
        TvRailItem(
            label = stringResource(R.string.all_tv_shows),
            onClick = { onNavigate(HomeDestination.TV_SHOWS) }
        )
        TvRailItem(
            label = stringResource(R.string.animes),
            onClick = { onNavigate(HomeDestination.ANIMES) }
        )
        TvRailItem(
            label = stringResource(R.string.movie_collections),
            onClick = { onNavigate(HomeDestination.COLLECTIONS) }
        )
        if (nonScrapedCount > 0) {
            TvRailItem(
                label = "${stringResource(R.string.non_scraped_videos)} ($nonScrapedCount)",
                onClick = { onNavigate(HomeDestination.NON_SCRAPED) }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        TvRailItem(
            label = stringResource(R.string.network_storage),
            onClick = { onNavigate(HomeDestination.NETWORK) }
        )
        TvRailItem(
            label = stringResource(R.string.internal_storage),
            onClick = { onNavigate(HomeDestination.FILES) }
        )
        TvRailItem(
            label = stringResource(R.string.search_title),
            onClick = { onNavigate(HomeDestination.SEARCH) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        TvRailItem(
            label = stringResource(R.string.preferences),
            onClick = { onNavigate(HomeDestination.SETTINGS) }
        )
        TvRailItem(
            label = "Classic UI",
            onClick = { onNavigate(HomeDestination.CLASSIC_UI) }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvRailItem(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            focusedContainerColor = MaterialTheme.colorScheme.secondary,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvHeroHeader(item: HomeVideoItem?) {
    val bgColor = MaterialTheme.colorScheme.background
    val context = LocalContext.current

    val heroHeight = if (item?.backdropModel != null || !item?.plot.isNullOrBlank()) {
        210.dp
    } else {
        110.dp
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
    ) {
        if (item?.backdropModel != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.backdropModel)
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
                            colors = listOf(
                                bgColor.copy(alpha = 0.96f),
                                bgColor.copy(alpha = 0.70f),
                                bgColor.copy(alpha = 0.25f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                bgColor.copy(alpha = 0.45f),
                                bgColor
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.72f)
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (item != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.resolutionBadge?.let { badge ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badge,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD0DAE8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.plot.isNotBlank()) {
                    Text(
                        text = item.plot,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB4C0D0),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.nova),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvVideoRow(
    title: String,
    items: List<HomeVideoItem>,
    onFocus: (HomeVideoItem) -> Unit,
    onClick: (HomeVideoItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 28.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(items = items, key = { it.id }) { item ->
                TvPosterCard(
                    item = item,
                    onFocus = { onFocus(item) },
                    onClick = { onClick(item) }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvPosterCard(
    item: HomeVideoItem,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.width(132.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Card(
            onClick = onClick,
            shape = CardDefaults.shape(shape = RoundedCornerShape(8.dp)),
            scale = CardDefaults.scale(focusedScale = 1.07f),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(2.dp, Color.White),
                    shape = RoundedCornerShape(8.dp)
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { state ->
                    if (state.isFocused) onFocus()
                }
        ) {
            PosterArtwork(
                item = item,
                surfaceColor = MaterialTheme.colorScheme.surfaceVariant,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxSize()
            )
        }

        Text(
            text = item.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvEmptyLibraryState(
    onNavigate: (HomeDestination) -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "No indexed videos yet",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Browse local or network folders from the left rail to start watching or indexing your library.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvRailItem(
                label = stringResource(R.string.network_storage),
                onClick = { onNavigate(HomeDestination.NETWORK) }
            )
        }
    }
}
