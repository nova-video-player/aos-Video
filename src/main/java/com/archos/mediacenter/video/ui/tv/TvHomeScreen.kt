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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.CategoryTileArtwork
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvHomeScreen(
    uiState: HomeUiState,
    onVideoClick: (HomeVideoItem) -> Unit,
    onNavigate: (HomeDestination) -> Unit
) {
    var focusedItem by remember { mutableStateOf<HomeVideoItem?>(null) }
    val heroItem = focusedItem ?: uiState.firstAvailableItem
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val movieTiles = listOf(
        CategoryTile(HomeDestination.ALL_MOVIES, stringResource(R.string.all_movies), R.drawable.movies_banner, isBanner = true),
        CategoryTile(HomeDestination.MOVIES_BY_GENRE, stringResource(R.string.movies_by_genre), R.drawable.genres_banner, isBanner = true),
        CategoryTile(HomeDestination.MOVIES_BY_YEAR, stringResource(R.string.movies_by_year), R.drawable.years_banner_2026, isBanner = true),
        CategoryTile(HomeDestination.MOVIES_BY_RATING, stringResource(R.string.movies_by_rating), R.drawable.ratings_banner, isBanner = true),
        CategoryTile(HomeDestination.MOVIES_BY_ALPHA, stringResource(R.string.movies_by_alpha), R.drawable.movies_banner, isBanner = true),
        CategoryTile(HomeDestination.COLLECTIONS, stringResource(R.string.movie_collections), R.drawable.movies_banner, isBanner = true)
    )

    val tvShowTiles = listOf(
        CategoryTile(HomeDestination.ALL_TV_SHOWS, stringResource(R.string.all_tvshows), R.drawable.movies_banner, isBanner = true),
        CategoryTile(HomeDestination.TVSHOWS_BY_GENRE, stringResource(R.string.tvshows_by_genre), R.drawable.genres_banner, isBanner = true),
        CategoryTile(HomeDestination.TVSHOWS_BY_RATING, stringResource(R.string.tvshows_by_rating), R.drawable.ratings_banner, isBanner = true),
        CategoryTile(HomeDestination.EPISODES_BY_DATE, stringResource(R.string.episodes_by_date), R.drawable.years_banner_2026, isBanner = true),
        CategoryTile(HomeDestination.TVSHOWS_BY_ALPHA, stringResource(R.string.tvshows_by_alpha), R.drawable.movies_banner, isBanner = true)
    )

    val animeTiles = listOf(
        CategoryTile(HomeDestination.ALL_ANIMES, stringResource(R.string.all_animes), R.drawable.movies_banner, isBanner = true),
        CategoryTile(HomeDestination.ALL_ANIME_SHOWS, stringResource(R.string.all_animeshows), R.drawable.movies_banner, isBanner = true),
        CategoryTile(HomeDestination.ANIMES_BY_GENRE, stringResource(R.string.animes_by_genre), R.drawable.genres_banner, isBanner = true),
        CategoryTile(HomeDestination.ANIMES_BY_YEAR, stringResource(R.string.animes_by_year), R.drawable.years_banner_2026, isBanner = true),
        CategoryTile(HomeDestination.ANIME_COLLECTIONS, stringResource(R.string.anime_collections), R.drawable.movies_banner, isBanner = true)
    )

    val fileTiles = buildList {
        add(CategoryTile(HomeDestination.NETWORK, stringResource(R.string.network_storage), R.drawable.filetype_new_server))
        add(CategoryTile(HomeDestination.FILES, stringResource(R.string.internal_storage), R.drawable.filetype_new_folder))
        add(CategoryTile(HomeDestination.VIDEO_LISTS, stringResource(R.string.video_lists), R.drawable.filetype_new_playlist))
        if (uiState.nonScrapedCount > 0) {
            add(
                CategoryTile(
                    destination = HomeDestination.NON_SCRAPED,
                    title = stringResource(R.string.non_scraped_videos),
                    iconRes = R.drawable.filetype_new_unscraped_video,
                    badge = uiState.nonScrapedCount.toString()
                )
            )
        }
    }

    val toolTiles = listOf(
        CategoryTile(HomeDestination.SETTINGS, stringResource(R.string.preferences), R.drawable.ic_cog_outline, tintWithTheme = true),
        CategoryTile(HomeDestination.RESCAN, stringResource(R.string.rescan), R.drawable.filetype_new_rescan),
        CategoryTile(
            destination = HomeDestination.PRIVATE_MODE,
            title = if (uiState.isPrivateMode) {
                stringResource(R.string.private_mode_is_on)
            } else {
                stringResource(R.string.private_mode_is_off)
            },
            iconRes = if (uiState.isPrivateMode) R.drawable.ic_incognito else R.drawable.ic_incognito_off,
            tintWithTheme = true,
            badge = if (uiState.isPrivateMode) "ON" else null
        ),
        CategoryTile(HomeDestination.CLASSIC_UI, "Classic UI", R.drawable.ic_tablet_cellphone, tintWithTheme = true)
    )

    // Track row indices so the left rail smoothly jumps to each section
    val hasWatching = uiState.showWatchingUpNext && uiState.watchingUpNext.isNotEmpty()
    val hasLastAdded = uiState.showLastAdded && uiState.lastAdded.isNotEmpty()
    val hasLastPlayed = uiState.showLastPlayed && uiState.lastPlayed.isNotEmpty()
    var nextIdx = 1 // 0 = hero
    if (hasWatching) nextIdx++
    if (hasLastAdded) nextIdx++
    if (hasLastPlayed) nextIdx++
    val moviesRowIndex = nextIdx++
    val tvShowsRowIndex = nextIdx++
    val animesRowIndex = if (uiState.showAnimesRow) nextIdx++ else -1
    val filesRowIndex = nextIdx++
    val toolsRowIndex = nextIdx

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaTheme.colors.background)
    ) {
        TvSidebarRail(
            showAnimes = uiState.showAnimesRow,
            onJumpToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
            onJumpToMovies = { coroutineScope.launch { listState.animateScrollToItem(moviesRowIndex) } },
            onJumpToTvShows = { coroutineScope.launch { listState.animateScrollToItem(tvShowsRowIndex) } },
            onJumpToAnimes = {
                if (animesRowIndex >= 0) {
                    coroutineScope.launch { listState.animateScrollToItem(animesRowIndex) }
                }
            },
            onJumpToFiles = { coroutineScope.launch { listState.animateScrollToItem(filesRowIndex) } },
            onJumpToTools = { coroutineScope.launch { listState.animateScrollToItem(toolsRowIndex) } },
            onSearch = { onNavigate(HomeDestination.SEARCH) },
            onSettings = { onNavigate(HomeDestination.SETTINGS) },
            onClassicUi = { onNavigate(HomeDestination.CLASSIC_UI) }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            item(key = "hero") {
                TvHeroHeader(item = heroItem)
            }

            if (hasWatching) {
                item(key = "watching_up_next") {
                    TvVideoRow(
                        title = stringResource(R.string.watching_up_next),
                        items = uiState.watchingUpNext,
                        onFocus = { focusedItem = it },
                        onClick = onVideoClick
                    )
                }
            }

            if (hasLastAdded) {
                item(key = "last_added") {
                    TvVideoRow(
                        title = stringResource(R.string.recently_added),
                        items = uiState.lastAdded,
                        onFocus = { focusedItem = it },
                        onClick = onVideoClick
                    )
                }
            }

            if (hasLastPlayed) {
                item(key = "last_played") {
                    TvVideoRow(
                        title = stringResource(R.string.recently_played),
                        items = uiState.lastPlayed,
                        onFocus = { focusedItem = it },
                        onClick = onVideoClick
                    )
                }
            }

            item(key = "movies_row") {
                TvCategoryRow(
                    title = stringResource(R.string.movies),
                    tiles = movieTiles,
                    onClick = onNavigate
                )
            }

            item(key = "tvshows_row") {
                TvCategoryRow(
                    title = stringResource(R.string.all_tv_shows),
                    tiles = tvShowTiles,
                    onClick = onNavigate
                )
            }

            if (uiState.showAnimesRow) {
                item(key = "animes_row") {
                    TvCategoryRow(
                        title = stringResource(R.string.animes),
                        tiles = animeTiles,
                        onClick = onNavigate
                    )
                }
            }

            item(key = "files_row") {
                TvCategoryRow(
                    title = stringResource(R.string.leanback_browsing),
                    tiles = fileTiles,
                    onClick = onNavigate
                )
            }

            item(key = "tools_row") {
                TvCategoryRow(
                    title = stringResource(R.string.preferences),
                    tiles = toolTiles,
                    onClick = onNavigate
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSidebarRail(
    showAnimes: Boolean,
    onJumpToTop: () -> Unit,
    onJumpToMovies: () -> Unit,
    onJumpToTvShows: () -> Unit,
    onJumpToAnimes: () -> Unit,
    onJumpToFiles: () -> Unit,
    onJumpToTools: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onClassicUi: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .fillMaxHeight()
            .background(NovaTheme.colors.surface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "NOVA",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = NovaTheme.colors.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        TvRailItem(
            label = stringResource(R.string.recently_added),
            onClick = onJumpToTop
        )
        TvRailItem(
            label = stringResource(R.string.movies),
            onClick = onJumpToMovies
        )
        TvRailItem(
            label = stringResource(R.string.all_tv_shows),
            onClick = onJumpToTvShows
        )
        if (showAnimes) {
            TvRailItem(
                label = stringResource(R.string.animes),
                onClick = onJumpToAnimes
            )
        }
        TvRailItem(
            label = stringResource(R.string.leanback_browsing),
            onClick = onJumpToFiles
        )

        Spacer(modifier = Modifier.height(10.dp))

        TvRailItem(
            label = stringResource(R.string.search_title),
            onClick = onSearch
        )
        TvRailItem(
            label = stringResource(R.string.preferences),
            onClick = onSettings
        )
        TvRailItem(
            label = stringResource(R.string.rescan),
            onClick = onJumpToTools
        )
        TvRailItem(
            label = "Classic UI",
            onClick = onClassicUi
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvRailItem(
    label: String,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = colors.onSurface.copy(alpha = 0.85f),
            focusedContainerColor = colors.secondary,
            focusedContentColor = colors.onSecondary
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
    val colors = NovaTheme.colors
    val scrim = colors.scrim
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
                                scrim.copy(alpha = 0.96f),
                                scrim.copy(alpha = 0.70f),
                                scrim.copy(alpha = 0.25f)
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
                                scrim.copy(alpha = 0.45f),
                                scrim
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
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.resolutionBadge?.let { badge ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.primary)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badge,
                                color = colors.onPrimary,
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
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.plot.isNotBlank()) {
                    Text(
                        text = item.plot,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.nova),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground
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
            color = NovaTheme.colors.onBackground,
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
private fun TvCategoryRow(
    title: String,
    tiles: List<CategoryTile>,
    onClick: (HomeDestination) -> Unit
) {
    val colors = NovaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            modifier = Modifier.padding(horizontal = 28.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items = tiles, key = { it.destination.name }) { tile ->
                Card(
                    onClick = { onClick(tile.destination) },
                    shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp)),
                    scale = CardDefaults.scale(focusedScale = 1.06f),
                    border = CardDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(2.dp, colors.focusBorder),
                            shape = RoundedCornerShape(10.dp)
                        )
                    ),
                    modifier = Modifier
                        .width(172.dp)
                        .height(102.dp)
                ) {
                    CategoryTileArtwork(
                        tile = tile,
                        modifier = Modifier.fillMaxSize()
                    )
                }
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
    val colors = NovaTheme.colors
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
                    border = BorderStroke(2.dp, colors.focusBorder),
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
                modifier = Modifier.fillMaxSize()
            )
        }

        Text(
            text = item.title,
            color = colors.onBackground,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                color = colors.textSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
