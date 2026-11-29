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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileHomeScreen(
    uiState: HomeUiState,
    onVideoClick: (HomeVideoItem) -> Unit,
    onNavigate: (HomeDestination) -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nova),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                actions = {
                    TextButton(onClick = { onNavigate(HomeDestination.SEARCH) }) {
                        Text(text = stringResource(R.string.search_title))
                    }
                    TextButton(onClick = { onNavigate(HomeDestination.SETTINGS) }) {
                        Text(text = stringResource(R.string.preferences))
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = {},
                    label = { Text(text = "Home", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.MOVIES) },
                    icon = {},
                    label = { Text(text = stringResource(R.string.movies), maxLines = 1) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.TV_SHOWS) },
                    icon = {},
                    label = { Text(text = stringResource(R.string.all_tv_shows), maxLines = 1) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.NETWORK) },
                    icon = {},
                    label = { Text(text = stringResource(R.string.network_storage), maxLines = 1) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onNavigate(HomeDestination.FILES) },
                    icon = {},
                    label = { Text(text = stringResource(R.string.internal_storage), maxLines = 1) }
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
            item(key = "quick_chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { onNavigate(HomeDestination.ANIMES) },
                            label = { Text(stringResource(R.string.animes)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { onNavigate(HomeDestination.COLLECTIONS) },
                            label = { Text(stringResource(R.string.movie_collections)) }
                        )
                    }
                    if (uiState.nonScrapedCount > 0) {
                        item {
                            FilterChip(
                                selected = false,
                                onClick = { onNavigate(HomeDestination.NON_SCRAPED) },
                                label = {
                                    Text("${stringResource(R.string.non_scraped_videos)} (${uiState.nonScrapedCount})")
                                }
                            )
                        }
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { onNavigate(HomeDestination.CLASSIC_UI) },
                            label = { Text("Classic UI") }
                        )
                    }
                }
            }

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
                        title = stringResource(R.string.recently_added),
                        items = uiState.lastAdded,
                        onClick = onVideoClick
                    )
                }
            }

            if (uiState.showLastPlayed && uiState.lastPlayed.isNotEmpty()) {
                item(key = "last_played") {
                    MobileVideoRow(
                        title = stringResource(R.string.recently_played),
                        items = uiState.lastPlayed,
                        onClick = onVideoClick
                    )
                }
            }

            if (!uiState.isLoading && !uiState.hasAnyVideos) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No indexed videos yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Open Files or Network below to browse and play videos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }
                }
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
            color = MaterialTheme.colorScheme.onBackground,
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
                        surfaceColor = MaterialTheme.colorScheme.surfaceVariant,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                    )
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
        }
    }
}
