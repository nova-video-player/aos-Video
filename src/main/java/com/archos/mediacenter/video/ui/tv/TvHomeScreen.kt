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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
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
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Scale
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.CategoryTileArtwork
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibraryPaneUiState
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.MoviesUiState
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.AnimesViewModel
import com.archos.mediacenter.video.ui.viewmodel.HomeViewModel
import com.archos.mediacenter.video.ui.viewmodel.MoviesViewModel
import com.archos.mediacenter.video.ui.viewmodel.TvShowsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val COLLAPSED_RAIL_WIDTH = 64.dp
private val EXPANDED_RAIL_WIDTH = 244.dp
private const val HERO_BACKDROP_WIDTH_PX = 960
private const val HERO_BACKDROP_HEIGHT_PX = 540

private enum class TvHomeSection {
    WATCHING,
    LAST_ADDED,
    LAST_PLAYED,
    MOVIES,
    TV_SHOWS,
    ANIMES,
    FILES,
    TOOLS
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TvHomeScreen(
    uiState: HomeUiState,
    moviesUiState: MoviesUiState,
    moviesViewModel: MoviesViewModel,
    tvShowsUiState: LibraryPaneUiState<TvShowViewTab>,
    tvShowsViewModel: TvShowsViewModel,
    animesUiState: LibraryPaneUiState<AnimeViewTab>,
    animesViewModel: AnimesViewModel,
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

    fun resolveTargetIndex(section: TvHomeSection, items: List<HomeVideoItem>): Int {
        if (items.isEmpty()) return 0
        val savedId = lastFocusedIdBySection[section]
        if (savedId != null) {
            val idx = items.indexOfFirst { it.id == savedId }
            if (idx >= 0) return idx
        }
        val savedIndex = lastFocusedIndexBySection[section] ?: 0
        return savedIndex.coerceIn(0, items.lastIndex)
    }

    val itemsById = remember(uiState.watchingUpNext, uiState.lastAdded, uiState.lastPlayed) {
        HashMap<Long, HomeVideoItem>(
            uiState.watchingUpNext.size + uiState.lastAdded.size + uiState.lastPlayed.size
        ).apply {
            uiState.watchingUpNext.forEach { put(it.id, it) }
            uiState.lastAdded.forEach { put(it.id, it) }
            uiState.lastPlayed.forEach { put(it.id, it) }
        }
    }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val railFocusRequesters = remember {
        TvHomeSection.entries.associateWith { FocusRequester() }
    }
    val rowFocusRequesters = remember {
        TvHomeSection.entries.associateWith { FocusRequester() }
    }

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
        CategoryTile(HomeDestination.RESCAN, stringResource(R.string.rescan), R.drawable.filetype_new_rescan),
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
                    TvHomeSection.MOVIES -> moviesViewModel.savedFocusInGrid
                    TvHomeSection.TV_SHOWS -> tvShowsViewModel.savedFocusInGrid
                    TvHomeSection.ANIMES -> animesViewModel.savedFocusInGrid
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

    LaunchedEffect(sectionIndexMap.keys, defaultSection) {
        if (activeSection != null &&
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

    var pendingRailLoadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun selectSection(section: TvHomeSection, enterRow: Boolean) {
        activeSection = section
        focusStore?.savedTvSectionName = section.name
        focusStore?.savedTvFocusedInContent = enterRow

        pendingRailLoadJob?.cancel()
        if (isLibraryPaneSection(section)) {
            isVideoRowFocused = false
            val triggerLoad: () -> Unit = {
                when (section) {
                    TvHomeSection.MOVIES -> moviesViewModel.ensureLoaded()
                    TvHomeSection.TV_SHOWS -> tvShowsViewModel.ensureLoaded()
                    TvHomeSection.ANIMES -> animesViewModel.ensureLoaded()
                    else -> Unit
                }
            }
            if (enterRow) {
                triggerLoad()
                coroutineScope.launch {
                    withFrameNanos { }
                    runCatching { rowFocusRequesters[section]?.requestFocus() }
                }
            } else {
                pendingRailLoadJob = coroutineScope.launch {
                    kotlinx.coroutines.delay(150L)
                    triggerLoad()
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
            if (isLibraryPaneSection(currentSection)) {
                when (currentSection) {
                    TvHomeSection.MOVIES -> TvLibraryPane(
                        title = stringResource(R.string.movies),
                        emptyMessage = stringResource(
                            if (moviesUiState.activeTab == MovieViewTab.COLLECTIONS) R.string.you_have_no_movie_collections
                            else R.string.you_have_no_movies
                        ),
                        tabs = remember {
                            listOf(
                                MovieViewTab.ALL to R.string.all_movies,
                                MovieViewTab.BY_GENRE to R.string.movies_by_genre,
                                MovieViewTab.BY_YEAR to R.string.movies_by_year,
                                MovieViewTab.BY_RATING to R.string.movies_by_rating,
                                MovieViewTab.BY_ALPHA to R.string.movies_by_alpha,
                                MovieViewTab.COLLECTIONS to R.string.movie_collections
                            )
                        },
                        activeTab = moviesUiState.activeTab,
                        buckets = moviesUiState.buckets,
                        selectedBucketId = moviesUiState.selectedBucketId,
                        items = moviesUiState.movies,
                        isLoadingItems = moviesUiState.isLoadingMovies,
                        isRailExpanded = isRailFocused,
                        savedItemId = moviesViewModel.savedFocusedMovieId,
                        savedItemIndex = moviesViewModel.savedFocusedMovieIndex,
                        savedFocusInGrid = moviesViewModel.savedFocusInGrid,
                        onEnsureLoaded = { moviesViewModel.ensureLoaded() },
                        onSaveGridFocus = { id, idx, inGrid ->
                            moviesViewModel.savedFocusedMovieId = id
                            moviesViewModel.savedFocusedMovieIndex = idx
                            moviesViewModel.savedFocusInGrid = inGrid
                        },
                        entryFocusRequester = rowFocusRequesters.getValue(TvHomeSection.MOVIES),
                        leftRailFocusRequester = railFocusRequesters[TvHomeSection.MOVIES],
                        onSelectTab = { tab, immediate -> moviesViewModel.selectTab(tab, immediate = immediate) },
                        onSelectBucket = { bucket, immediate -> moviesViewModel.selectBucket(bucket, immediate = immediate) },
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
                                TvShowViewTab.BY_GENRE to R.string.tvshows_by_genre,
                                TvShowViewTab.BY_RATING to R.string.tvshows_by_rating,
                                TvShowViewTab.BY_ALPHA to R.string.tvshows_by_alpha,
                                TvShowViewTab.EPISODES_BY_DATE to R.string.episodes_by_date
                            )
                        },
                        activeTab = tvShowsUiState.activeTab,
                        buckets = tvShowsUiState.buckets,
                        selectedBucketId = tvShowsUiState.selectedBucketId,
                        items = tvShowsUiState.items,
                        isLoadingItems = tvShowsUiState.isLoadingItems,
                        isRailExpanded = isRailFocused,
                        savedItemId = tvShowsViewModel.savedFocusedItemId,
                        savedItemIndex = tvShowsViewModel.savedFocusedItemIndex,
                        savedFocusInGrid = tvShowsViewModel.savedFocusInGrid,
                        onEnsureLoaded = { tvShowsViewModel.ensureLoaded() },
                        onSaveGridFocus = { id, idx, inGrid ->
                            tvShowsViewModel.savedFocusedItemId = id
                            tvShowsViewModel.savedFocusedItemIndex = idx
                            tvShowsViewModel.savedFocusInGrid = inGrid
                        },
                        entryFocusRequester = rowFocusRequesters.getValue(TvHomeSection.TV_SHOWS),
                        leftRailFocusRequester = railFocusRequesters[TvHomeSection.TV_SHOWS],
                        onSelectTab = { tab, immediate -> tvShowsViewModel.selectTab(tab, immediate = immediate) },
                        onSelectBucket = { bucket, immediate -> tvShowsViewModel.selectBucket(bucket, immediate = immediate) },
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
                            if (animesUiState.activeTab == AnimeViewTab.COLLECTIONS) R.string.you_have_no_anime_collections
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
                        activeTab = animesUiState.activeTab,
                        buckets = animesUiState.buckets,
                        selectedBucketId = animesUiState.selectedBucketId,
                        items = animesUiState.items,
                        isLoadingItems = animesUiState.isLoadingItems,
                        isRailExpanded = isRailFocused,
                        savedItemId = animesViewModel.savedFocusedItemId,
                        savedItemIndex = animesViewModel.savedFocusedItemIndex,
                        savedFocusInGrid = animesViewModel.savedFocusInGrid,
                        onEnsureLoaded = { animesViewModel.ensureLoaded() },
                        onSaveGridFocus = { id, idx, inGrid ->
                            animesViewModel.savedFocusedItemId = id
                            animesViewModel.savedFocusedItemIndex = idx
                            animesViewModel.savedFocusInGrid = inGrid
                        },
                        entryFocusRequester = rowFocusRequesters.getValue(TvHomeSection.ANIMES),
                        leftRailFocusRequester = railFocusRequesters[TvHomeSection.ANIMES],
                        onSelectTab = { tab, immediate -> animesViewModel.selectTab(tab, immediate = immediate) },
                        onSelectBucket = { bucket, immediate -> animesViewModel.selectBucket(bucket, immediate = immediate) },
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
                        val activeBackdrop = focusedItemIdState.value?.let { id -> itemsById[id]?.backdropModel }
                            ?: uiState.firstAvailableItem?.backdropModel
                        TvHeroBackdropLayer(
                            backdropModel = activeBackdrop,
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
                        val activeHero = focusedItemIdState.value?.let { id -> itemsById[id] }
                            ?: uiState.firstAvailableItem
                        TvHeroHeader(item = activeHero)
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
                    TvCategoryRow(
                        title = stringResource(R.string.leanback_browsing),
                        tiles = fileTiles,
                        rowFocusRequester = rowFocusRequesters[TvHomeSection.FILES],
                        leftFocusRequester = railFocusRequesters[TvHomeSection.FILES],
                        onFocus = {
                            activeSection = TvHomeSection.FILES
                            isVideoRowFocused = false
                        },
                        onClick = onNavigate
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
        Image(
            painter = painterResource(id = R.drawable.leanback_title),
            contentDescription = "Nova Video Player",
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            colorFilter = ColorFilter.tint(NovaTheme.colors.onSurface),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 18.dp, top = 12.dp)
                .width(208.dp)
                .height(46.dp)
                .graphicsLayer { alpha = logoAlphaState.value }
        )

        // Layer 5: Top-right clock & scanning/scraping spinwheel
        TvStatusOverlay(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 20.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSidebarRail(
    isExpanded: Boolean,
    watchingLabel: String?,
    lastAddedLabel: String?,
    lastPlayedLabel: String?,
    showAnimes: Boolean,
    activeSection: TvHomeSection,
    railFocusRequesters: Map<TvHomeSection, FocusRequester>,
    rowFocusRequesters: Map<TvHomeSection, FocusRequester>,
    onRailFocusChanged: (Boolean) -> Unit,
    onSectionFocused: (TvHomeSection) -> Unit,
    onSectionClicked: (TvHomeSection) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val labelAlphaState = animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "railLabelAlpha"
    )

    Column(
        modifier = modifier
            .width(if (isExpanded) EXPANDED_RAIL_WIDTH else COLLAPSED_RAIL_WIDTH)
            .fillMaxHeight()
            .background(NovaTheme.colors.surface.copy(alpha = if (isExpanded) 0.96f else 0.88f))
            .onFocusChanged { onRailFocusChanged(it.hasFocus) }
            .verticalScroll(rememberScrollState())
            .padding(
                start = 8.dp,
                end = 8.dp,
                top = 66.dp,
                bottom = 14.dp
            ),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        TvRailItem(
            iconRes = R.drawable.android29_ic_menu_search_mtrl_alpha,
            label = stringResource(R.string.search_title),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = false,
            focusRequester = null,
            rightFocusRequester = rowFocusRequesters[activeSection],
            onEnterRow = { onSectionClicked(activeSection) },
            onFocused = null,
            onClick = onSearch
        )

        Spacer(modifier = Modifier.height(6.dp))

        watchingLabel?.let { label ->
            TvRailItem(
                iconRes = R.drawable.button_icon_play,
                label = label,
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.WATCHING,
                focusRequester = railFocusRequesters[TvHomeSection.WATCHING],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.WATCHING],
                onFocused = { onSectionFocused(TvHomeSection.WATCHING) },
                onClick = { onSectionClicked(TvHomeSection.WATCHING) }
            )
        }
        lastAddedLabel?.let { label ->
            TvRailItem(
                iconRes = R.drawable.filetype_new_video,
                label = label,
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.LAST_ADDED,
                focusRequester = railFocusRequesters[TvHomeSection.LAST_ADDED],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.LAST_ADDED],
                onFocused = { onSectionFocused(TvHomeSection.LAST_ADDED) },
                onClick = { onSectionClicked(TvHomeSection.LAST_ADDED) }
            )
        }
        lastPlayedLabel?.let { label ->
            TvRailItem(
                iconRes = R.drawable.category_video_played,
                label = label,
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.LAST_PLAYED,
                focusRequester = railFocusRequesters[TvHomeSection.LAST_PLAYED],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.LAST_PLAYED],
                onFocused = { onSectionFocused(TvHomeSection.LAST_PLAYED) },
                onClick = { onSectionClicked(TvHomeSection.LAST_PLAYED) }
            )
        }
        TvRailItem(
            iconRes = R.drawable.category_video_movie,
            label = stringResource(R.string.movies),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.MOVIES,
            focusRequester = railFocusRequesters[TvHomeSection.MOVIES],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.MOVIES],
            onFocused = { onSectionFocused(TvHomeSection.MOVIES) },
            onClick = { onSectionClicked(TvHomeSection.MOVIES) }
        )
        TvRailItem(
            iconRes = R.drawable.category_video_tvshow,
            label = stringResource(R.string.all_tv_shows),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.TV_SHOWS,
            focusRequester = railFocusRequesters[TvHomeSection.TV_SHOWS],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.TV_SHOWS],
            onFocused = { onSectionFocused(TvHomeSection.TV_SHOWS) },
            onClick = { onSectionClicked(TvHomeSection.TV_SHOWS) }
        )
        if (showAnimes) {
            TvRailItem(
                iconRes = R.drawable.ic_nav_animation,
                label = stringResource(R.string.animes),
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.ANIMES,
                focusRequester = railFocusRequesters[TvHomeSection.ANIMES],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.ANIMES],
                onFocused = { onSectionFocused(TvHomeSection.ANIMES) },
                onClick = { onSectionClicked(TvHomeSection.ANIMES) }
            )
        }
        TvRailItem(
            iconRes = R.drawable.filetype_new_server,
            label = stringResource(R.string.leanback_browsing),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.FILES,
            focusRequester = railFocusRequesters[TvHomeSection.FILES],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.FILES],
            onFocused = { onSectionFocused(TvHomeSection.FILES) },
            onClick = { onSectionClicked(TvHomeSection.FILES) }
        )
        TvRailItem(
            iconRes = R.drawable.ic_cog_outline,
            label = stringResource(R.string.preferences),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.TOOLS,
            focusRequester = railFocusRequesters[TvHomeSection.TOOLS],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.TOOLS],
            onFocused = { onSectionFocused(TvHomeSection.TOOLS) },
            onClick = { onSectionClicked(TvHomeSection.TOOLS) }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvRailItem(
    iconRes: Int,
    label: String,
    isExpanded: Boolean,
    labelAlphaState: State<Float>,
    isSelected: Boolean,
    focusRequester: FocusRequester?,
    rightFocusRequester: FocusRequester?,
    onEnterRow: (() -> Unit)? = null,
    onFocused: (() -> Unit)?,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    var itemModifier: Modifier = Modifier.fillMaxWidth()
    if (focusRequester != null) {
        itemModifier = itemModifier.focusRequester(focusRequester)
    }
    if (rightFocusRequester != null) {
        val enterAction = onEnterRow ?: onClick
        itemModifier = itemModifier
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                    enterAction()
                    true
                } else {
                    false
                }
            }
            .focusProperties { right = rightFocusRequester }
    }
    if (onFocused != null) {
        itemModifier = itemModifier.onFocusChanged { state ->
            if (state.isFocused) onFocused()
        }
    }
    val iconTint = if (isSelected) colors.onBackground else colors.onSurface.copy(alpha = 0.78f)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) {
                colors.secondary.copy(alpha = 0.28f)
            } else {
                Color.Transparent
            },
            contentColor = iconTint,
            focusedContainerColor = colors.secondary,
            focusedContentColor = colors.onSecondary
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        modifier = itemModifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isSelected) colors.primary else Color.Transparent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = Modifier.size(20.dp)
            )
            if (isExpanded) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer { alpha = labelAlphaState.value }
                )
            }
        }
    }
}

@Composable
internal fun TvHeroBackdropLayer(
    backdropModel: Any?,
    isRailExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    val background = NovaTheme.colors.background
    val context = LocalContext.current

    val backdropScaleState = animateFloatAsState(
        targetValue = if (isRailExpanded) 1.0f else 1.04f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "heroBackdropScale"
    )

    var debouncedBackdrop by remember { mutableStateOf(backdropModel) }
    LaunchedEffect(backdropModel) {
        if (debouncedBackdrop == null || backdropModel == null) {
            debouncedBackdrop = backdropModel
        } else if (debouncedBackdrop != backdropModel) {
            delay(150L)
            debouncedBackdrop = backdropModel
        }
    }

    val backdropRequest = remember(context, debouncedBackdrop) {
        debouncedBackdrop?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(HERO_BACKDROP_WIDTH_PX, HERO_BACKDROP_HEIGHT_PX)
                .scale(Scale.FILL)
                .allowRgb565(true)
                .crossfade(160)
                .build()
        }
    }
    val horizontalFadeBrush = remember(background) {
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.00f to background,
                0.16f to background.copy(alpha = 0.78f),
                0.40f to background.copy(alpha = 0.28f),
                0.66f to Color.Transparent,
                1.00f to Color.Transparent
            )
        )
    }
    val verticalFadeBrush = remember(background) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.Transparent,
                0.46f to Color.Transparent,
                0.74f to background.copy(alpha = 0.62f),
                0.90f to background.copy(alpha = 0.90f),
                1.00f to background
            )
        )
    }

    Box(modifier = modifier) {
        if (backdropRequest != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(0.74f)
                    .fillMaxHeight(0.68f)
                    .clipToBounds()
            ) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = backdropScaleState.value
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawRect(horizontalFadeBrush)
                            drawRect(verticalFadeBrush)
                        }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvHeroHeader(
    item: HomeVideoItem?,
    compact: Boolean = false
) {
    val colors = NovaTheme.colors
    val heroHeight = if (item?.backdropModel != null || !item?.plot.isNullOrBlank()) {
        if (compact) 174.dp else 210.dp
    } else {
        if (compact) 96.dp else 110.dp
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.58f)
                .padding(horizontal = 28.dp, vertical = if (compact) 12.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
        ) {
            if (item != null) {
                Text(
                    text = item.title,
                    style = if (compact) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val heroBadges = item.technicalBadges.ifEmpty {
                    listOfNotNull(item.resolutionBadge)
                }
                if (item.subtitle.isNotBlank() || heroBadges.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        heroBadges.forEachIndexed { badgeIndex, badge ->
                            val isPrimaryBadge = badgeIndex == 0 && badge == item.resolutionBadge
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (isPrimaryBadge) {
                                            colors.primary
                                        } else {
                                            colors.surfaceVariant.copy(alpha = 0.88f)
                                        }
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = badge,
                                    color = if (isPrimaryBadge) colors.onPrimary else colors.onSurface,
                                    fontSize = 11.sp,
                                    fontWeight = if (isPrimaryBadge) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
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
    rowListState: LazyListState,
    targetFocusIndex: Int,
    rowFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onFocus: (Int, HomeVideoItem) -> Unit,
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
            state = rowListState,
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(items = items, key = { _, item -> item.id }) { index, item ->
                TvPosterCard(
                    item = item,
                    rowFocusRequester = if (index == targetFocusIndex) rowFocusRequester else null,
                    leftFocusRequester = if (index == 0) leftFocusRequester else null,
                    onFocus = { onFocus(index, item) },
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
    rowFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onFocus: () -> Unit,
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
            itemsIndexed(items = tiles, key = { _, tile -> tile.destination.name }) { index, tile ->
                var isFocused by remember { mutableStateOf(false) }
                var cardModifier: Modifier = Modifier
                    .width(172.dp)
                    .height(102.dp)
                if (index == 0 && rowFocusRequester != null) {
                    cardModifier = cardModifier.focusRequester(rowFocusRequester)
                }
                if (index == 0 && leftFocusRequester != null) {
                    cardModifier = cardModifier.focusProperties { left = leftFocusRequester }
                }
                if (isFocused) {
                    cardModifier = cardModifier
                        .graphicsLayer {
                            scaleX = 1.05f
                            scaleY = 1.05f
                        }
                        .border(2.dp, colors.focusBorder, RoundedCornerShape(10.dp))
                }
                Box(
                    modifier = cardModifier
                        .clip(RoundedCornerShape(10.dp))
                        .onFocusChanged { state ->
                            isFocused = state.isFocused
                            if (state.isFocused) onFocus()
                        }
                        .clickable { onClick(tile.destination) }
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

@Composable
private fun TvPosterCard(
    item: HomeVideoItem,
    rowFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    var cardModifier: Modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(2f / 3f)
    if (rowFocusRequester != null) {
        cardModifier = cardModifier.focusRequester(rowFocusRequester)
    }
    if (leftFocusRequester != null) {
        cardModifier = cardModifier.focusProperties { left = leftFocusRequester }
    }
    if (isFocused) {
        cardModifier = cardModifier
            .graphicsLayer {
                scaleX = 1.06f
                scaleY = 1.06f
            }
            .border(2.dp, colors.focusBorder, RoundedCornerShape(8.dp))
    }
    Column(
        modifier = Modifier.width(132.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = cardModifier
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) onFocus()
                }
                .clickable(onClick = onClick)
        ) {
            PosterArtwork(
                item = item,
                modifier = Modifier
                    .sharedPosterElement(
                        key = item.posterKey,
                        onlyWhenActive = true,
                        forceActive = isFocused
                    )
                    .fillMaxSize()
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
