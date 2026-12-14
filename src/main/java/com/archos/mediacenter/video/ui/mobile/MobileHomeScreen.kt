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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.CategoryTileArtwork
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileHomeScreen(
    uiState: HomeUiState,
    onVideoClick: (HomeVideoItem) -> Unit,
    onNavigate: (HomeDestination) -> Unit
) {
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
        CategoryTile(HomeDestination.CLASSIC_UI, stringResource(R.string.modern_classic_ui), R.drawable.ic_tablet_cellphone, tintWithTheme = true)
    )

    val lastAddedTitle = if (uiState.isSmartRecentlyRows) {
        stringResource(R.string.new_and_unwatched)
    } else {
        stringResource(R.string.recently_added)
    }
    val lastPlayedTitle = if (uiState.isSmartRecentlyRows) {
        stringResource(R.string.keep_watching)
    } else {
        stringResource(R.string.recently_played)
    }

    val colors = NovaTheme.colors
    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = colors.onPrimary,
        selectedTextColor = colors.onSurface,
        indicatorColor = colors.primary,
        unselectedIconColor = colors.textSecondary,
        unselectedTextColor = colors.textSecondary
    )

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nova),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    titleContentColor = colors.onSurface,
                    actionIconContentColor = colors.onSurface
                ),
                actions = {
                    TextButton(
                        onClick = { onNavigate(HomeDestination.SEARCH) },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface)
                    ) {
                        Text(text = stringResource(R.string.search_title))
                    }
                    IconButton(onClick = { onNavigate(HomeDestination.SETTINGS) }) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_cog_outline),
                            contentDescription = stringResource(R.string.preferences),
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = colors.surface
            ) {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    colors = navItemColors,
                    icon = {
                        Icon(
                            painter = painterResource(id = R.drawable.filetype_new_playlist),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = { Text(text = "Home", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.ALL_MOVIES) },
                    colors = navItemColors,
                    icon = {
                        Icon(
                            painter = painterResource(id = R.drawable.filetype_new_video),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = { Text(text = stringResource(R.string.movies), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.ALL_TV_SHOWS) },
                    colors = navItemColors,
                    icon = {
                        Icon(
                            painter = painterResource(id = R.drawable.filetype_new_video_poster),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = { Text(text = stringResource(R.string.all_tv_shows), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.NETWORK) },
                    colors = navItemColors,
                    icon = {
                        Icon(
                            painter = painterResource(id = R.drawable.filetype_new_server),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = { Text(text = stringResource(R.string.network_storage), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.FILES) },
                    colors = navItemColors,
                    icon = {
                        Icon(
                            painter = painterResource(id = R.drawable.filetype_new_folder),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    label = { Text(text = stringResource(R.string.internal_storage), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (uiState.showWatchingUpNext && uiState.watchingUpNext.isNotEmpty()) {
                item(key = "watching_up_next") {
                    MobileVideoRow(
                        title = stringResource(R.string.watching_up_next),
                        items = uiState.watchingUpNext,
                        onClick = onVideoClick
                    )
                }
            }

            if (uiState.showLastAdded && uiState.lastAdded.isNotEmpty()) {
                item(key = "last_added") {
                    MobileVideoRow(
                        title = lastAddedTitle,
                        items = uiState.lastAdded,
                        onClick = onVideoClick
                    )
                }
            }

            if (uiState.showLastPlayed && uiState.lastPlayed.isNotEmpty()) {
                item(key = "last_played") {
                    MobileVideoRow(
                        title = lastPlayedTitle,
                        items = uiState.lastPlayed,
                        onClick = onVideoClick
                    )
                }
            }

            item(key = "movies_row") {
                MobileCategoryRow(
                    title = stringResource(R.string.movies),
                    tiles = movieTiles,
                    onClick = onNavigate
                )
            }

            item(key = "tvshows_row") {
                MobileCategoryRow(
                    title = stringResource(R.string.all_tv_shows),
                    tiles = tvShowTiles,
                    onClick = onNavigate
                )
            }

            if (uiState.showAnimesRow) {
                item(key = "animes_row") {
                    MobileCategoryRow(
                        title = stringResource(R.string.animes),
                        tiles = animeTiles,
                        onClick = onNavigate
                    )
                }
            }

            item(key = "files_row") {
                MobileCategoryRow(
                    title = stringResource(R.string.leanback_browsing),
                    tiles = fileTiles,
                    onClick = onNavigate
                )
            }

            item(key = "tools_row") {
                MobileCategoryRow(
                    title = stringResource(R.string.preferences),
                    tiles = toolTiles,
                    onClick = onNavigate
                )
            }
        }
    }
}

@Composable
private fun MobileCategoryRow(
    title: String,
    tiles: List<CategoryTile>,
    onClick: (HomeDestination) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = NovaTheme.colors.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items = tiles, key = { it.destination.name }) { tile ->
                CategoryTileArtwork(
                    tile = tile,
                    modifier = Modifier
                        .width(152.dp)
                        .height(96.dp)
                        .clickable { onClick(tile.destination) }
                )
            }
        }
    }
}

@Composable
private fun MobileVideoRow(
    title: String,
    items: List<HomeVideoItem>,
    onClick: (HomeVideoItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = NovaTheme.colors.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items = items, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .width(118.dp)
                        .clickable { onClick(item) },
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    PosterArtwork(
                        item = item,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                    )
                    Text(
                        text = item.title,
                        color = NovaTheme.colors.onBackground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            color = NovaTheme.colors.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
