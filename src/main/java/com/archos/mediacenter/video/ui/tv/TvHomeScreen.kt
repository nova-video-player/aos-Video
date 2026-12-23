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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.HomeViewModel
import com.archos.mediacenter.video.ui.viewmodel.LibraryPaneController
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TvHomeScreen(
    uiState: HomeUiState,
    movies: LibraryPaneController<MovieViewTab>,
    tvShows: LibraryPaneController<TvShowViewTab>,
    animes: LibraryPaneController<AnimeViewTab>,
    focusStore: HomeViewModel? = null,
    onVideoClick: (HomeVideoItem) -> Unit,
    onNavigate: (HomeDestination) -> Unit
) {
    val restoredSection = remember(focusStore) {
        focusStore?.savedTvSectionName?.let { name ->
            TvHomeSection.entries.firstOrNull { it.name == name }
        }
    }
    val lastFocusedIdBySection = remember(focusStore) {
        HashMap<TvHomeSection, Long>().apply {
            focusStore?.savedTvItemIdBySection?.forEach { (k, v) ->
                TvHomeSection.entries.firstOrNull { it.name == k }?.let { put(it, v) }
            }
        }
    }
    val lastFocusedIndexBySection = remember(focusStore) {
        HashMap<TvHomeSection, Int>().apply {
            focusStore?.savedTvIndexBySection?.forEach { (k, v) ->
                TvHomeSection.entries.firstOrNull { it.name == k }?.let { put(it, v) }
            }
        }
    }
    val focusedItemIdState = remember(focusStore) {
        mutableStateOf(restoredSection?.let { lastFocusedIdBySection[it] })
    }
    var isVideoRowFocused by remember(focusStore) {
        mutableStateOf(
            restoredSection == null ||
                restoredSection == TvHomeSection.WATCHING ||
                restoredSection == TvHomeSection.LAST_ADDED ||
                restoredSection == TvHomeSection.LAST_PLAYED
        )
    }
    var isRailFocused by remember(focusStore) {
        mutableStateOf(!(focusStore?.savedTvFocusedInContent ?: false))
    }
    var activeSection by remember(focusStore) { mutableStateOf(restoredSection) }
    var initialFocusApplied by remember { mutableStateOf(false) }

    val rowListStates = remember {
        mapOf(
            TvHomeSection.WATCHING to LazyListState(),
            TvHomeSection.LAST_ADDED to LazyListState(),
            TvHomeSection.LAST_PLAYED to LazyListState()
        )
    }

    fun itemsForSection(section: TvHomeSection): List<HomeVideoItem> = when (section) {
        TvHomeSection.WATCHING -> uiState.watchingUpNext
        TvHomeSection.LAST_ADDED -> uiState.lastAdded
        TvHomeSection.LAST_PLAYED -> uiState.lastPlayed
        else -> emptyList()
    }

    fun resolveTargetIndex(section: TvHomeSection, items: List<HomeVideoItem>): Int =
        libraryGridTarget(items, lastFocusedIdBySection[section], lastFocusedIndexBySection[section] ?: 0)

    val itemsById = remember(uiState.watchingUpNext, uiState.lastAdded, uiState.lastPlayed) {
        HashMap<Long, HomeVideoItem>(
            uiState.watchingUpNext.size + uiState.lastAdded.size + uiState.lastPlayed.size
        ).apply {
            uiState.watchingUpNext.forEach { put(it.id, it) }
            uiState.lastAdded.forEach { put(it.id, it) }
            uiState.lastPlayed.forEach { put(it.id, it) }
        }
    }
    // Only fall back when the focused item is missing. Its artwork may legitimately be null.
    fun activeHero(): HomeVideoItem? =
        focusedItemIdState.value?.let { itemsById[it] } ?: uiState.firstAvailableItem

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val railFocusRequesters = remember {
        TvHomeSection.entries.associateWith { FocusRequester() }
    }
    val rowFocusRequesters = remember {
        TvHomeSection.entries.associateWith { FocusRequester() }
    }

    var returnTile by rememberSaveable { mutableStateOf<HomeDestination?>(null) }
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
        CategoryTile(HomeDestination.SETTINGS, stringResource(R.string.preferences), R.drawable.ic_cog_outline),
        CategoryTile(HomeDestination.RESCAN, stringResource(R.string.rescan_now),
            R.drawable.filetype_new_rescan, subtitle = stringResource(R.string.tv_network_rescan_hint)),
        CategoryTile(
            destination = HomeDestination.PRIVATE_MODE,
            title = if (uiState.isPrivateMode) {
                stringResource(R.string.private_mode_is_on)
            } else {
                stringResource(R.string.private_mode_is_off)
            },
            iconRes = if (uiState.isPrivateMode) R.drawable.ic_incognito else R.drawable.ic_incognito_off,
            tintWithTheme = uiState.isPrivateMode,
            badge = if (uiState.isPrivateMode) "ON" else null
        ),
        CategoryTile(HomeDestination.CLASSIC_UI, stringResource(R.string.modern_classic_ui), R.drawable.ic_tablet_cellphone)
    )

    val watchingTitle = stringResource(R.string.watching_up_next)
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

    fun isLibraryPaneSection(section: TvHomeSection): Boolean =
        section == TvHomeSection.MOVIES ||
            section == TvHomeSection.TV_SHOWS ||
            section == TvHomeSection.ANIMES

    // Track Home LazyColumn row indices (Movies, TV Shows, and Animes use dedicated 3D TvLibraryPane)
    val hasWatching = uiState.showWatchingUpNext && uiState.watchingUpNext.isNotEmpty()
    val hasLastAdded = uiState.showLastAdded && uiState.lastAdded.isNotEmpty()
    val hasLastPlayed = uiState.showLastPlayed && uiState.lastPlayed.isNotEmpty()
    var nextIdx = 0
    val watchingRowIndex = if (hasWatching) nextIdx++ else -1
    val lastAddedRowIndex = if (hasLastAdded) nextIdx++ else -1
    val lastPlayedRowIndex = if (hasLastPlayed) nextIdx++ else -1
    val filesRowIndex = nextIdx++
    val toolsRowIndex = nextIdx

    val defaultSection = when {
        hasWatching -> TvHomeSection.WATCHING
        hasLastAdded -> TvHomeSection.LAST_ADDED
        hasLastPlayed -> TvHomeSection.LAST_PLAYED
        else -> TvHomeSection.MOVIES
    }
    val currentSection = activeSection ?: defaultSection
    // LazyColumn can compose several rows at once. Only the selected row warms the cache.
    rowListStates[currentSection]?.let { row ->
        val items = itemsForSection(currentSection)
        PreloadHomeRow(listState, row, items)

        // A scrape can evict the focused file from a capped row. Capture its bookmark
        // before LazyRow disposes the card and Android moves focus to the rail.
        val previousId = lastFocusedIdBySection[currentSection]
        val wasInRow = initialFocusApplied && !isRailFocused
        LaunchedEffect(row, items) {
            if (!wasInRow || previousId == null || items.isEmpty()) return@LaunchedEffect
            val index = resolveTargetIndex(currentSection, items)
            if (items[index].id == previousId) return@LaunchedEffect
            if (row.layoutInfo.visibleItemsInfo.none { it.index == index }) row.scrollToItem(index)
            withFrameNanos { }
            if (activeSection == currentSection && lastFocusedIdBySection[currentSection] == previousId) {
                runCatching { rowFocusRequesters.getValue(currentSection).requestFocus() }
            }
        }
    }

    val sectionIndexMap = buildMap {
        if (watchingRowIndex >= 0) put(TvHomeSection.WATCHING, watchingRowIndex)
        if (lastAddedRowIndex >= 0) put(TvHomeSection.LAST_ADDED, lastAddedRowIndex)
        if (lastPlayedRowIndex >= 0) put(TvHomeSection.LAST_PLAYED, lastPlayedRowIndex)
        put(TvHomeSection.FILES, filesRowIndex)
        put(TvHomeSection.TOOLS, toolsRowIndex)
    }

    LaunchedEffect(uiState.isLoading, defaultSection) {
        if (!uiState.isLoading && !initialFocusApplied) {
            initialFocusApplied = true
            val targetSection = restoredSection?.takeIf {
                isLibraryPaneSection(it) || it in sectionIndexMap
            } ?: defaultSection
            val isVideoSec = targetSection == TvHomeSection.WATCHING ||
                targetSection == TvHomeSection.LAST_ADDED ||
                targetSection == TvHomeSection.LAST_PLAYED
            activeSection = targetSection
            isVideoRowFocused = isVideoSec

            if (isLibraryPaneSection(targetSection)) {
                val savedInGrid = when (targetSection) {
                    TvHomeSection.MOVIES -> movies.savedFocusInGrid
                    TvHomeSection.TV_SHOWS -> tvShows.savedFocusInGrid
                    TvHomeSection.ANIMES -> animes.savedFocusInGrid
                    else -> false
                }
                if (focusStore?.savedTvFocusedInContent == true && !savedInGrid) {
                    withFrameNanos { }
                    runCatching { rowFocusRequesters[targetSection]?.requestFocus() }
                } else if (focusStore?.savedTvFocusedInContent != true) {
                    withFrameNanos { }
                    runCatching { railFocusRequesters[targetSection]?.requestFocus() }
                }
            } else {
                val targetRowIndex = sectionIndexMap[targetSection] ?: 0
                val sectionItems = if (isVideoSec) itemsForSection(targetSection) else emptyList()
                val targetCardIndex = if (sectionItems.isNotEmpty()) {
                    resolveTargetIndex(targetSection, sectionItems)
                } else {
                    0
                }
                if (sectionItems.isNotEmpty()) {
                    focusedItemIdState.value = sectionItems[targetCardIndex].id
                }
                listState.scrollToItem(targetRowIndex)
                if (focusStore?.savedTvFocusedInContent == true) {
                    if (sectionItems.isNotEmpty()) {
                        rowListStates[targetSection]?.scrollToItem(targetCardIndex)
                    }
                    withFrameNanos { }
                    runCatching { rowFocusRequesters[targetSection]?.requestFocus() }
                } else {
                    withFrameNanos { }
                    runCatching { railFocusRequesters[targetSection]?.requestFocus() }
                }
            }
        }
    }

    LaunchedEffect(sectionIndexMap.keys, defaultSection, uiState.isLoading) {
        if (!uiState.isLoading && activeSection != null &&
            !isLibraryPaneSection(activeSection!!) &&
            activeSection !in sectionIndexMap
        ) {
            activeSection = defaultSection
            val fallbackItems = itemsForSection(defaultSection)
            if (fallbackItems.isNotEmpty()) {
                val targetIndex = resolveTargetIndex(defaultSection, fallbackItems)
                focusedItemIdState.value = fallbackItems[targetIndex].id
            }
        }
    }

    fun selectSection(section: TvHomeSection, enterRow: Boolean) {
        // A D-pad selection during startup takes precedence over the first row to load.
        if (uiState.isLoading) initialFocusApplied = true
        activeSection = section
        focusStore?.savedTvSectionName = section.name
        focusStore?.savedTvFocusedInContent = enterRow

        if (isLibraryPaneSection(section)) {
            isVideoRowFocused = false
            if (enterRow) {
                coroutineScope.launch {
                    withFrameNanos { }
                    runCatching { rowFocusRequesters[section]?.requestFocus() }
                }
            }
            return
        }

        val rowIndex = sectionIndexMap[section] ?: return
        val isVideoSection = section == TvHomeSection.WATCHING ||
            section == TvHomeSection.LAST_ADDED ||
            section == TvHomeSection.LAST_PLAYED
        isVideoRowFocused = isVideoSection
        val sectionItems = if (isVideoSection) itemsForSection(section) else emptyList()
        val targetIndex = if (sectionItems.isNotEmpty()) resolveTargetIndex(section, sectionItems) else 0
        if (sectionItems.isNotEmpty()) {
            val resolvedItem = sectionItems[targetIndex]
            focusedItemIdState.value = resolvedItem.id
            lastFocusedIdBySection[section] = resolvedItem.id
            lastFocusedIndexBySection[section] = targetIndex
            focusStore?.savedTvItemIdBySection?.put(section.name, resolvedItem.id)
            focusStore?.savedTvIndexBySection?.put(section.name, targetIndex)
        }
        coroutineScope.launch {
            listState.animateScrollToItem(rowIndex)
            if (enterRow) {
                if (sectionItems.isNotEmpty()) {
                    rowListStates[section]?.scrollToItem(targetIndex)
                }
                withFrameNanos { }
                runCatching { rowFocusRequesters[section]?.requestFocus() }
            }
        }
    }

    fun onVideoCardFocused(section: TvHomeSection, index: Int, item: HomeVideoItem) {
        focusedItemIdState.value = item.id
        lastFocusedIdBySection[section] = item.id
        lastFocusedIndexBySection[section] = index
        activeSection = section
        isVideoRowFocused = true
        focusStore?.savedTvSectionName = section.name
        focusStore?.savedTvFocusedInContent = true
        focusStore?.savedTvItemIdBySection?.put(section.name, item.id)
        focusStore?.savedTvIndexBySection?.put(section.name, index)
    }

    val topAlignOffsetPx = with(LocalDensity.current) { 46.dp.toPx() }
    val topRowBringIntoViewSpec = remember(topAlignOffsetPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float = offset - topAlignOffsetPx
        }
    }

    BackHandler(enabled = !isRailFocused) {
        runCatching { railFocusRequesters[currentSection]?.requestFocus() }
    }

    val density = LocalDensity.current
    val railShiftTargetPx = remember(density) {
        with(density) { (EXPANDED_RAIL_WIDTH - COLLAPSED_RAIL_WIDTH).toPx() }
    }
    val contentShiftState = animateFloatAsState(
        targetValue = if (isRailFocused) railShiftTargetPx else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "railContentShift"
    )
    val scrimAlphaState = animateFloatAsState(
        targetValue = if (isRailFocused) 0.18f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "railScrimAlpha"
    )
    val logoAlphaState = animateFloatAsState(
        targetValue = if (isRailFocused) 1f else 0.68f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "logoAlpha"
    )

    LaunchedEffect(uiState.hasAnyVideos) {
        if (uiState.hasAnyVideos) {
            val rowCount = (if (hasWatching) 1 else 0) + (if (hasLastAdded) 1 else 0) + (if (hasLastPlayed) 1 else 0)
            val itemCount = uiState.watchingUpNext.size + uiState.lastAdded.size + uiState.lastPlayed.size
            LauncherPerfTracer.markFirstHomeContent(rowCount = rowCount, itemCount = itemCount)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaTheme.colors.background)
    ) {
        // Layer 1: Content pane laid out at 896 dp (6 columns) and GPU-shifted right when rail opens
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = COLLAPSED_RAIL_WIDTH)
                .graphicsLayer { translationX = contentShiftState.value }
        ) {
            // Movies is the empty-library fallback. Composing its pane starts a grid
            // query, so wait for Home unless the user selected or restored a section.
            if (uiState.isLoading && activeSection == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = NovaTheme.colors.primary)
            } else if (isLibraryPaneSection(currentSection)) {
                when (currentSection) {
                    TvHomeSection.MOVIES -> TvLibraryPane(
                        title = stringResource(R.string.movies),
                        emptyMessage = stringResource(
                            if (movies.uiState.collectAsStateWithLifecycle().value.activeTab == MovieViewTab.COLLECTIONS) R.string.you_have_no_movie_collections
                            else R.string.you_have_no_movies
                        ),
                        tabs = remember {
                            listOf(
                                MovieViewTab.ALL to R.string.all_movies,
                                MovieViewTab.BY_YEAR to R.string.movies_by_year,
                                MovieViewTab.BY_ALPHA to R.string.movies_by_alpha,
                                MovieViewTab.BY_RATING to R.string.movies_by_rating,
                                MovieViewTab.BY_GENRE to R.string.movies_by_genre,
                                MovieViewTab.COLLECTIONS to R.string.movie_collections
                            )
                        },
                        controller = movies,
                        isRailExpanded = isRailFocused,
                        entryFocusRequester = rowFocusRequesters.getValue(TvHomeSection.MOVIES),
                        leftRailFocusRequester = railFocusRequesters[TvHomeSection.MOVIES],
                        onItemClick = { movie ->
                            focusStore?.savedTvSectionName = TvHomeSection.MOVIES.name
                            focusStore?.savedTvFocusedInContent = true
                            onVideoClick(movie)
                        },
                        onContentFocusChanged = { inContent ->
                            if (inContent) {
                                isRailFocused = false
                                focusStore?.savedTvSectionName = TvHomeSection.MOVIES.name
                                focusStore?.savedTvFocusedInContent = true
                            }
                        }
                    )

                    TvHomeSection.TV_SHOWS -> TvLibraryPane(
                        title = stringResource(R.string.all_tv_shows),
                        emptyMessage = stringResource(R.string.you_have_no_tv_shows),
                        tabs = remember {
                            listOf(
                                TvShowViewTab.ALL to R.string.all_tvshows,
                                TvShowViewTab.EPISODES_BY_DATE to R.string.episodes_by_date,
                                TvShowViewTab.BY_ALPHA to R.string.tvshows_by_alpha,
                                TvShowViewTab.BY_RATING to R.string.tvshows_by_rating,
                                TvShowViewTab.BY_GENRE to R.string.tvshows_by_genre
                            )
                        },
                        controller = tvShows,
                        isRailExpanded = isRailFocused,
                        entryFocusRequester = rowFocusRequesters.getValue(TvHomeSection.TV_SHOWS),
                        leftRailFocusRequester = railFocusRequesters[TvHomeSection.TV_SHOWS],
                        onItemClick = { item ->
                            focusStore?.savedTvSectionName = TvHomeSection.TV_SHOWS.name
                            focusStore?.savedTvFocusedInContent = true
                            onVideoClick(item)
                        },
                        onContentFocusChanged = { inContent ->
                            if (inContent) {
                                isRailFocused = false
                                focusStore?.savedTvSectionName = TvHomeSection.TV_SHOWS.name
                                focusStore?.savedTvFocusedInContent = true
                            }
                        }
                    )

                    TvHomeSection.ANIMES -> TvLibraryPane(
                        title = stringResource(R.string.animes),
                        emptyMessage = stringResource(
                            if (animes.uiState.collectAsStateWithLifecycle().value.activeTab == AnimeViewTab.COLLECTIONS) R.string.you_have_no_anime_collections
                            else R.string.you_have_no_animes
                        ),
                        tabs = remember {
                            listOf(
                                AnimeViewTab.ALL_MOVIES to R.string.all_animes,
                                AnimeViewTab.ALL_SHOWS to R.string.all_animeshows,
                                AnimeViewTab.BY_GENRE to R.string.animes_by_genre,
                                AnimeViewTab.BY_YEAR to R.string.animes_by_year,
                                AnimeViewTab.COLLECTIONS to R.string.anime_collections
                            )
                        },
                        controller = animes,
                        isRailExpanded = isRailFocused,
                        entryFocusRequester = rowFocusRequesters.getValue(TvHomeSection.ANIMES),
                        leftRailFocusRequester = railFocusRequesters[TvHomeSection.ANIMES],
                        onItemClick = { item ->
                            focusStore?.savedTvSectionName = TvHomeSection.ANIMES.name
                            focusStore?.savedTvFocusedInContent = true
                            onVideoClick(item)
                        },
                        onContentFocusChanged = { inContent ->
                            if (inContent) {
                                isRailFocused = false
                                focusStore?.savedTvSectionName = TvHomeSection.ANIMES.name
                                focusStore?.savedTvFocusedInContent = true
                            }
                        }
                    )

                    else -> Unit
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    AnimatedVisibility(
                        visible = isVideoRowFocused && uiState.hasAnyVideos,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        TvHeroBackdropLayer(
                            backdropModel = activeHero()?.backdropModel,
                            isRailExpanded = isRailFocused,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    AnimatedVisibility(
                        visible = isVideoRowFocused && uiState.hasAnyVideos,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        TvHeroHeader(item = activeHero())
                    }

            CompositionLocalProvider(LocalBringIntoViewSpec provides topRowBringIntoViewSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 64.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                if (hasWatching) {
                    val watchingTargetIndex = resolveTargetIndex(TvHomeSection.WATCHING, uiState.watchingUpNext)
                    item(key = "watching_up_next") {
                        TvVideoRow(
                            title = watchingTitle,
                            items = uiState.watchingUpNext,
                            rowListState = rowListStates.getValue(TvHomeSection.WATCHING),
                            targetFocusIndex = watchingTargetIndex,
                            rowFocusRequester = rowFocusRequesters[TvHomeSection.WATCHING],
                            leftFocusRequester = railFocusRequesters[TvHomeSection.WATCHING],
                            onFocus = { idx, item -> onVideoCardFocused(TvHomeSection.WATCHING, idx, item) },
                            onClick = onVideoClick
                        )
                    }
                }

                if (hasLastAdded) {
                    val lastAddedTargetIndex = resolveTargetIndex(TvHomeSection.LAST_ADDED, uiState.lastAdded)
                    item(key = "last_added") {
                        TvVideoRow(
                            title = lastAddedTitle,
                            items = uiState.lastAdded,
                            rowListState = rowListStates.getValue(TvHomeSection.LAST_ADDED),
                            targetFocusIndex = lastAddedTargetIndex,
                            rowFocusRequester = rowFocusRequesters[TvHomeSection.LAST_ADDED],
                            leftFocusRequester = railFocusRequesters[TvHomeSection.LAST_ADDED],
                            onFocus = { idx, item -> onVideoCardFocused(TvHomeSection.LAST_ADDED, idx, item) },
                            onClick = onVideoClick
                        )
                    }
                }

                if (hasLastPlayed) {
                    val lastPlayedTargetIndex = resolveTargetIndex(TvHomeSection.LAST_PLAYED, uiState.lastPlayed)
                    item(key = "last_played") {
                        TvVideoRow(
                            title = lastPlayedTitle,
                            items = uiState.lastPlayed,
                            rowListState = rowListStates.getValue(TvHomeSection.LAST_PLAYED),
                            targetFocusIndex = lastPlayedTargetIndex,
                            rowFocusRequester = rowFocusRequesters[TvHomeSection.LAST_PLAYED],
                            leftFocusRequester = railFocusRequesters[TvHomeSection.LAST_PLAYED],
                            onFocus = { idx, item -> onVideoCardFocused(TvHomeSection.LAST_PLAYED, idx, item) },
                            onClick = onVideoClick
                        )
                    }
                }

                item(key = "files_row") {
                    val count = focusStore?.duplicateCount?.collectAsStateWithLifecycle()?.value
                    val duplicates = CategoryTile(HomeDestination.DUPLICATES,
                        stringResource(R.string.duplicates_title), R.drawable.ic_duplicate_videos,
                        badge = count?.toString())
                    TvCategoryRow(
                        title = stringResource(R.string.leanback_browsing),
                        tiles = fileTiles + duplicates,
                        entryTile = returnTile,
                        rowFocusRequester = rowFocusRequesters[TvHomeSection.FILES],
                        leftFocusRequester = railFocusRequesters[TvHomeSection.FILES],
                        onFocus = {
                            activeSection = TvHomeSection.FILES
                            focusStore?.savedTvSectionName = TvHomeSection.FILES.name
                            focusStore?.savedTvFocusedInContent = true
                            returnTile = null
                            isVideoRowFocused = false
                        },
                        onClick = { destination ->
                            returnTile = destination
                            onNavigate(destination)
                        }
                    )
                }

                item(key = "tools_row") {
                    TvCategoryRow(
                        title = stringResource(R.string.preferences),
                        tiles = toolTiles,
                        rowFocusRequester = rowFocusRequesters[TvHomeSection.TOOLS],
                        leftFocusRequester = railFocusRequesters[TvHomeSection.TOOLS],
                        onFocus = {
                            activeSection = TvHomeSection.TOOLS
                            focusStore?.savedTvSectionName = TvHomeSection.TOOLS.name
                            focusStore?.savedTvFocusedInContent = true
                            isVideoRowFocused = false
                        },
                        onClick = onNavigate
                    )
                }
            }
            }
            }
                }
            }
        }

        // Layer 2: Soft depth scrim over content pane (draw-only, zero recomposition during animation)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = scrimAlphaState.value
                    if (alpha > 0.01f) {
                        drawRect(Color.Black.copy(alpha = alpha))
                    }
                }
        )

        // Layer 3: Slim 64 dp icon rail that expands smoothly as a 244 dp overlay on focus
        TvSidebarRail(
            isExpanded = isRailFocused,
            watchingLabel = if (hasWatching) watchingTitle else null,
            lastAddedLabel = if (hasLastAdded) lastAddedTitle else null,
            lastPlayedLabel = if (hasLastPlayed) lastPlayedTitle else null,
            showAnimes = uiState.showAnimesRow,
            activeSection = currentSection,
            railFocusRequesters = railFocusRequesters,
            rowFocusRequesters = rowFocusRequesters,
            onRailFocusChanged = { hasFocus ->
                isRailFocused = hasFocus
                if (hasFocus) {
                    focusStore?.savedTvFocusedInContent = false
                }
            },
            onSectionFocused = { section -> selectSection(section, enterRow = false) },
            onSectionClicked = { section -> selectSection(section, enterRow = true) },
            onSearch = { onNavigate(HomeDestination.SEARCH) },
            modifier = Modifier.align(Alignment.CenterStart)
        )

        // Layer 4: Fixed top-left Nova wordmark anchored in place as the rail collapses underneath it
        TvNovaWordmark(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 12.dp)
            .graphicsLayer { alpha = logoAlphaState.value })
    }
}

/** Keep the brand at the same size when navigating between Home and Search. */
@Composable
internal fun TvNovaWordmark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.leanback_title),
        contentDescription = "Nova Video Player",
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        colorFilter = ColorFilter.tint(NovaTheme.colors.onSurface),
        modifier = modifier.width(208.dp).height(46.dp)
    )
}
