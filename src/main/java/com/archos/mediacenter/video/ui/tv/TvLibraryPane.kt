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

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.data.VideoBadgeFormatter
import com.archos.mediacenter.video.ui.model.EpisodePeriod
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieBadgeInput
import com.archos.mediacenter.video.ui.model.LibrarySort
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.LIBRARY_FOCUS_DEBOUNCE_MS
import com.archos.mediacenter.video.ui.viewmodel.LibraryPaneController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

internal const val LIBRARY_GRID_COLUMNS = 6
private const val HERO_SETTLE_MS = 180L

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> TvLibraryPane(
    title: String,
    emptyMessage: String,
    tabs: List<Pair<T, Int>>,
    controller: LibraryPaneController<T>,
    isRailExpanded: Boolean = false,
    entryFocusRequester: FocusRequester,
    leftRailFocusRequester: FocusRequester?,
    onItemClick: (HomeVideoItem) -> Unit,
    onContentFocusChanged: (Boolean) -> Unit
) {
    val state by controller.uiState.collectAsStateWithLifecycle()
    val activeTab = state.activeTab
    val nativeGrid = nativePosterGridAvailable()
    val buckets = state.buckets
    // A week and a year may share the same latest episode ID. Reset scroll and focus on regroup.
    val groupKey = if (controller.groupsEpisodes(activeTab)) state.episodePeriod else activeTab
    val selectedBucketId = state.selectedBucketId
    val items = state.items
    val isLoadingItems = state.isLoadingItems
    val savedItemId = controller.savedFocusedItemId
    val savedItemIndex = controller.savedFocusedItemIndex
    val savedFocusInGrid = controller.savedFocusInGrid
    fun onSaveGridFocus(itemId: Long?, index: Int, inGrid: Boolean) {
        controller.savedFocusedItemId = itemId
        controller.savedFocusedItemIndex = index
        controller.savedFocusInGrid = inGrid
    }

    val colors = NovaTheme.colors
    val gridState = key(state.episodePeriod) { rememberLazyListState() }
    val nativeScrolling = remember(groupKey, selectedBucketId, items.isEmpty()) { mutableStateOf(false) }
    val gridTargetFocusRequester = remember { FocusRequester() }
    var focusedRowKey by remember(title, groupKey, selectedBucketId) { mutableStateOf<String?>(null) }
    val focusedItemIdState = remember(title, groupKey, selectedBucketId) { mutableStateOf(savedItemId) }
    // Keep the focus outline, click target and Back bookmark live. Only the hero waits.
    // A new focus cancels both the timer and any wait for the grid to finish scrolling.
    val heroItemId = remember(focusedItemIdState) { mutableStateOf(savedItemId) }
    LaunchedEffect(focusedItemIdState, gridState, nativeScrolling) {
        snapshotFlow { focusedItemIdState.value }.collectLatest { id ->
            if (id != heroItemId.value) {
                delay(HERO_SETTLE_MS)
                snapshotFlow { if (nativeGrid) nativeScrolling.value else gridState.isScrollInProgress }.first { !it }
                heroItemId.value = id
            }
        }
    }
    // Read this only in the hero and the click handler. Badge completion must never
    // replace the grid or move focus while the user is holding a direction key.
    val readyBadges = remember(controller) { mutableStateOf<ReadyBadges?>(null) }
    val markPosterFocus = remember(controller, groupKey, selectedBucketId) {
        LauncherPerfTracer.firstPosterFocusTimer()
    }
    val focusPoster: (Int, HomeVideoItem) -> Unit = { index, item ->
        markPosterFocus()
        focusedItemIdState.value = item.id
        onSaveGridFocus(item.id, index, true)
    }
    val itemsById = remember(items) {
        HashMap<Long, HomeVideoItem>(items.size).apply {
            items.forEach { put(it.id, it) }
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.deactivate() }
    }
    LaunchedEffect(controller, isRailExpanded) {
        if (isRailExpanded) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
        controller.ensureLoaded()
    }

    val targetItemIndex = remember(items, savedItemId, savedItemIndex) {
        libraryGridTarget(items, savedItemId, savedItemIndex)
    }

    val defaultHeroItem = remember(items, targetItemIndex) {
        items.getOrNull(targetItemIndex) ?: items.firstOrNull()
    }

    // The grid and bucket cache keep the same lightweight objects. Only the hero
    // and click handler observe the focused movie's optional synopsis and artwork.
    val readyHero = remember(heroItemId, isLoadingItems) { mutableStateOf<HomeVideoItem?>(null) }
    val readySource = remember(heroItemId, isLoadingItems) { mutableStateOf<HomeVideoItem?>(null) }
    val hero = remember(heroItemId, itemsById, defaultHeroItem, readyHero) {
        derivedStateOf {
            val item = itemsById[heroItemId.value] ?: defaultHeroItem
            readyHero.value?.takeIf { it.id == item?.id } ?: item
        }
    }
    LaunchedEffect(heroItemId, items, isLoadingItems) {
        val load = controller.loadMovieHero ?: return@LaunchedEffect
        if (isLoadingItems) return@LaunchedEffect
        snapshotFlow { heroItemId.value }.collectLatest { id ->
            val item = itemsById[id] ?: defaultHeroItem
            if (item?.deferredMovieHero == true && readySource.value !== item) {
                val resolved = load(item)
                readySource.value = item
                readyHero.value = resolved
            }
        }
    }
    val openPoster: (Int, HomeVideoItem) -> Unit = { index, item ->
        focusedItemIdState.value = item.id
        onSaveGridFocus(item.id, index, true)
        val current = hero.value?.takeIf { it.id == item.id } ?: item
        onItemClick(current.withReadyBadges(readyBadges.value))
    }

    LaunchedEffect(isLoadingItems, items, title, nativeGrid) {
        if (nativeGrid || isLoadingItems || items.isEmpty() || !savedFocusInGrid) return@LaunchedEffect
        val row = targetItemIndex / LIBRARY_GRID_COLUMNS
        // A rescan can move a poster to a different lazy item. Leave live focus
        // alone when the same row survives, including when a preview grows.
        if (focusedRowKey != null) {
            if (isRailExpanded) return@LaunchedEffect
            val sameRow = focusedRowKey == items[row * LIBRARY_GRID_COLUMNS].posterKey
            if (sameRow && savedItemId == items[targetItemIndex].id && savedItemIndex == targetItemIndex) {
                return@LaunchedEffect
            }
        }
        // Removing the old row can temporarily give focus to a tab. Use the
        // pre-refresh bookmark unless the user has moved to another poster.
        fun movedToAnotherPoster() = controller.savedFocusInGrid && controller.savedFocusedItemId != savedItemId
        if (movedToAnotherPoster()) return@LaunchedEffect
        if (focusedRowKey == null || gridState.layoutInfo.visibleItemsInfo.none { it.index == row }) {
            gridState.scrollToItem(row)
        }
        withFrameNanos { }
        if (!movedToAnotherPoster()) {
            runCatching { gridTargetFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .onFocusChanged { state ->
                if (state.hasFocus) onContentFocusChanged(true)
            }
    ) {
        // Top-right cinematic backdrop spilling softly behind the tabs and top poster row
        TvLibraryBackdropSlot(
            hero = hero,
            readyHero = readyHero,
            isRailExpanded = isRailExpanded,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Unified cinematic hero metadata anchored at the top (isolated scope so grid never recomposes on focus move)
            TvLibraryHeroSlot(
                readyBadges = readyBadges,
                hero = hero
            )

        Spacer(modifier = Modifier.height(6.dp))

        val bucketFocusRequester = remember { FocusRequester() }
        // Keep the active tab mounted when Back restores the grid before the rail receives focus.
        val tabsState = rememberLazyListState(
            initialFirstVisibleItemIndex = tabs.indexOfFirst { it.first == activeTab }.coerceAtLeast(0)
        )
        LazyRow(
            state = tabsState,
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(items = tabs, key = { _, pair -> pair.first.toString() }) { index, (tab, labelRes) ->
                val isSelected = activeTab == tab
                val baseLabel = stringResource(labelRes)
                val tabLabel = when {
                    !isSelected || !controller.isDirect(tab) -> baseLabel
                    state.confirmedItemCount != null -> "$baseLabel (${state.confirmedItemCount})"
                    isLoadingItems -> "$baseLabel (…)"
                    else -> baseLabel
                }
                var chipModifier: Modifier = Modifier
                if (isSelected) {
                    chipModifier = chipModifier.focusRequester(entryFocusRequester)
                    // Enter the filter whose posters are shown, even if another chip is closer.
                    if (buckets.isNotEmpty()) {
                        chipModifier = chipModifier.focusProperties { down = bucketFocusRequester }
                    }
                }
                if (index == 0 && leftRailFocusRequester != null) {
                    chipModifier = chipModifier.focusProperties { left = leftRailFocusRequester }
                }
                val grouping = isSelected && controller.groupsEpisodes(tab)
                val hasMenu = grouping || (isSelected && controller.sortFor(tab) != null)
                Box(if (hasMenu) Modifier.toolbarMenuAnchor() else Modifier) {
                    var expanded by remember { mutableStateOf(false) }
                    TvLibraryChip(
                        label = tabLabel,
                        isSelected = isSelected,
                        menuIcon = when {
                            !hasMenu || isRailExpanded -> null
                            grouping -> R.drawable.orb_list
                            else -> R.drawable.orb_sort
                        },
                        modifier = chipModifier.onFocusChanged { focus ->
                            if (focus.isFocused) {
                                controller.savedFocusInGrid = false
                                controller.selectTab(tab, false)
                            }
                        },
                        onClick = {
                            controller.savedFocusInGrid = false
                            if (hasMenu && !state.hasError) expanded = true
                            else controller.selectTab(tab, true)
                        }
                    )
                    if (expanded && grouping) TvToolbarChoiceMenu(
                        title = stringResource(R.string.episode_group_by),
                        choices = EpisodePeriod.entries,
                        compact = true,
                        current = state.episodePeriod,
                        label = { stringResource(it.label) },
                        dismiss = { expanded = false },
                        choose = {
                            expanded = false
                            controller.selectEpisodePeriod(it)
                        }
                    ) else if (expanded && hasMenu) TvToolbarChoiceMenu(
                        title = stringResource(R.string.sort_mode),
                        choices = controller.sortChoices(tab),
                        compact = true,
                        current = checkNotNull(controller.sortFor(tab)),
                        label = { stringResource(it.label) },
                        dismiss = { expanded = false },
                        choose = {
                            expanded = false
                            controller.selectSort(it)
                        }
                    )
                }
            }
        }

        val retryFocusRequester = remember { FocusRequester() }

        // Dimension 2b: Secondary sub-filter chips when a grouped tab has buckets
        if (buckets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            // Cached tabs can switch without removing this row. Start each at its own selection.
            val bucketState = key(groupKey) {
                rememberLazyListState(
                    initialFirstVisibleItemIndex = buckets.indexOfFirst { it.id == selectedBucketId }.coerceAtLeast(0)
                )
            }
            LazyRow(
                state = bucketState,
                contentPadding = PaddingValues(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = buckets,
                    key = { _, bucket -> "${groupKey}_${bucket.id}" }
                ) { index, bucket ->
                    val isSelected = (selectedBucketId ?: buckets.firstOrNull()?.id) == bucket.id
                    var bucketModifier: Modifier = Modifier.focusProperties { up = entryFocusRequester }
                    if (isSelected) bucketModifier = bucketModifier.focusRequester(bucketFocusRequester)
                    if (index == 0 && leftRailFocusRequester != null) {
                        bucketModifier = bucketModifier.focusProperties { left = leftRailFocusRequester }
                    }
                    TvLibraryChip(
                        label = "${bucket.label} (${bucket.count})",
                        isSelected = isSelected,
                        compact = true,
                        modifier = bucketModifier.onFocusChanged { state ->
                            if (state.isFocused) {
                                controller.savedFocusInGrid = false
                                controller.selectBucket(bucket, false)
                            }
                        },
                        onClick = {
                            controller.savedFocusInGrid = false
                            controller.selectBucket(bucket, true)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (state.hasError) {
            TvLibraryChip(
                label = stringResource(R.string.error) + " · " + stringResource(R.string.refresh),
                isSelected = false,
                modifier = Modifier.padding(horizontal = 28.dp).focusRequester(retryFocusRequester),
                onClick = {
                    controller.retry()
                    // The button disappears immediately, so give focus back to the active tab.
                    entryFocusRequester.requestFocus()
                }
            )
        }

        // Keep the bookmark in poster coordinates. Only the lazy list uses row indices.
        when {
            isLoadingItems && items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        color = colors.primary,
                        strokeWidth = 3.dp
                    )
                }
            }
            state.hasError && items.isEmpty() -> Unit
            items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textMuted
                    )
                }
            }
            // File, show and collection IDs belong to separate namespaces. Give each
            // selection its own adapter, focus history and pending preload requests.
            // A whole-grid reorder can move every card. Start the new order with a single
            // submission instead of diffing thousands of moves. Normal refreshes still diff.
            nativeGrid -> key(groupKey, selectedBucketId, state.appliedSort) {
                TvNativePosterGrid(
                    items = items,
                    restoreIndex = targetItemIndex.takeIf { savedFocusInGrid && !isRailExpanded && !isLoadingItems },
                    above = when {
                        state.hasError -> retryFocusRequester
                        buckets.isNotEmpty() -> bucketFocusRequester
                        else -> entryFocusRequester
                    },
                    rail = leftRailFocusRequester,
                    onScroll = { nativeScrolling.value = it },
                    onFocus = focusPoster,
                    onClick = openPoster,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
            else -> {
                LazyColumn(
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = 28.dp,
                        end = 28.dp,
                        bottom = 34.dp
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(
                        count = (items.size + LIBRARY_GRID_COLUMNS - 1) / LIBRARY_GRID_COLUMNS,
                        key = { row -> items[row * LIBRARY_GRID_COLUMNS].posterKey }
                    ) { row ->
                        TvLibraryPosterRow(items, row) { index, item ->
                            val isTarget = index == targetItemIndex
                            val isFirstColumn = index % LIBRARY_GRID_COLUMNS == 0
                            TvLibraryGridCard(
                                item = item,
                                focusRequester = if (isTarget) gridTargetFocusRequester else null,
                                leftFocusRequester = if (isFirstColumn) leftRailFocusRequester else null,
                                isLastPoster = index == items.lastIndex,
                                // Up must still reach a retry button or bucket row when one is present.
                                upFocusRequester = if (index < LIBRARY_GRID_COLUMNS && buckets.isEmpty() && !state.hasError) {
                                    entryFocusRequester
                                } else null,
                                onFocus = {
                                    focusedRowKey = items[row * LIBRARY_GRID_COLUMNS].posterKey
                                    focusPoster(index, item)
                                },
                                onClick = { openPoster(index, item) }
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

// Compose the full row when D-pad navigation looks beyond the viewport. Otherwise
// focus can land on the first poster composed instead of staying in the same column.
@Composable
private fun TvLibraryPosterRow(
    items: List<HomeVideoItem>,
    row: Int,
    card: @Composable (Int, HomeVideoItem) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(LIBRARY_GRID_COLUMNS) { column ->
            val index = row * LIBRARY_GRID_COLUMNS + column
            val item = items.getOrNull(index)
            if (item == null) {
                // Reserve missing columns without creating focus targets.
                Spacer(Modifier.weight(1f))
            } else {
                key(item.posterKey) {
                    Box(Modifier.weight(1f)) { card(index, item) }
                }
            }
        }
    }
}

private val EpisodePeriod.label: Int
    get() = when (this) {
        EpisodePeriod.WEEK -> R.string.date_view_week
        EpisodePeriod.MONTH -> R.string.date_view_month
        EpisodePeriod.YEAR -> R.string.date_view_year
    }

private val LibrarySort.label: Int
    get() = when (this) {
        LibrarySort.TITLE_ASC -> R.string.library_sort_title_asc
        LibrarySort.TITLE_DESC -> R.string.library_sort_title_desc
        LibrarySort.ADDED -> R.string.library_sort_added
        LibrarySort.RELEASE_DESC -> R.string.library_sort_release_desc
        LibrarySort.RELEASE_ASC -> R.string.library_sort_release_asc
        LibrarySort.RATING -> R.string.library_sort_rating
        LibrarySort.DURATION -> R.string.library_sort_duration
        LibrarySort.PREMIERE_DESC -> R.string.library_sort_premiere_desc
        LibrarySort.PREMIERE_ASC -> R.string.library_sort_premiere_asc
        LibrarySort.EPISODE_COUNT -> R.string.library_sort_episode_count
        LibrarySort.DEFAULT -> R.string.library_sort_default
        LibrarySort.LAST_YEAR -> R.string.library_sort_last_year
        LibrarySort.FIRST_YEAR -> R.string.library_sort_first_year
        LibrarySort.MOVIE_COUNT -> R.string.library_sort_movie_count
    }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvLibraryChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    menuIcon: Int? = null,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(18.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) {
                colors.secondary.copy(alpha = 0.35f)
            } else {
                colors.surface
            },
            contentColor = if (isSelected) {
                colors.onBackground
            } else {
                colors.onSurface.copy(alpha = 0.8f)
            },
            focusedContainerColor = colors.secondary,
            focusedContentColor = colors.onSecondary
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        // Focus arrives before the rail collapses and makes the icon visible.
        modifier = modifier.onFocusChanged { focused = it.isFocused }
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 12.dp else 14.dp,
                vertical = if (compact) 6.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (menuIcon != null) {
                Icon(
                    painter = painterResource(menuIcon),
                    contentDescription = stringResource(
                        if (menuIcon == R.drawable.orb_list) R.string.episode_group_by else R.string.sort_mode
                    ),
                    modifier = Modifier.size(16.dp),
                    tint = LocalContentColor.current.copy(alpha = if (focused) 1f else .7f)
                )
            }
        }
    }
}

@Composable
private fun TvLibraryGridCard(
    item: HomeVideoItem,
    focusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    isLastPoster: Boolean,
    upFocusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    var cardModifier: Modifier = Modifier.fillMaxWidth()
    if (focusRequester != null) {
        cardModifier = cardModifier.focusRequester(focusRequester)
    }
    if (leftFocusRequester != null || upFocusRequester != null || isLastPoster) {
        cardModifier = cardModifier.focusProperties {
            if (leftFocusRequester != null) left = leftFocusRequester
            if (upFocusRequester != null) up = upFocusRequester
            // The nearest poster past a partial row can be diagonally above it.
            if (isLastPoster) end = FocusRequester.Cancel
        }
    }
    var posterModifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
    if (isFocused) {
        posterModifier = posterModifier
            .graphicsLayer {
                scaleX = 1.05f
                scaleY = 1.05f
            }
            .border(2.5.dp, colors.focusBorder, RoundedCornerShape(8.dp))
    }

    // Include both captions and the row spacing in the bounds scrolled into view.
    // Leave room above for the poster zoom and below for the last line of text.
    Column(
        modifier = cardModifier
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .clickable(onClick = onClick)
            .padding(top = 6.dp, bottom = 10.dp)
    ) {
        Box(modifier = posterModifier) {
            PosterArtwork(
                item = item,
                clipCorners = true,
                modifier = Modifier.fillMaxSize().sharedPosterElement(item.posterKey, onlyWhenActive = true)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// A compact movie initially carries its poster as the navigation fallback.
// Keep the previous backdrop until the lookup completes, even if the lookup
// returns the original item because the movie has no separate artwork.
internal fun libraryBackdrop(hero: HomeVideoItem?, readyHero: HomeVideoItem?): Any? =
    if (hero?.deferredMovieHero == true) readyHero?.backdropModel else hero?.backdropModel

@Composable
private fun TvLibraryBackdropSlot(
    hero: State<HomeVideoItem?>,
    readyHero: State<HomeVideoItem?>,
    isRailExpanded: Boolean,
    modifier: Modifier = Modifier
) {
    TvHeroBackdropLayer(
        backdropModel = libraryBackdrop(hero.value, readyHero.value),
        isLibraryGrid = true,
        isRailExpanded = isRailExpanded,
        modifier = modifier
    )
}

private data class ReadyBadges(val input: MovieBadgeInput, val labels: List<String>)

private fun HomeVideoItem.withReadyBadges(ready: ReadyBadges?): HomeVideoItem =
    if (ready != null && ready.input == deferredBadges) copy(technicalBadges = ready.labels, deferredBadges = null)
    else this

@Composable
private fun TvLibraryHeroSlot(
    readyBadges: MutableState<ReadyBadges?>,
    hero: State<HomeVideoItem?>
) {
    val activeHero = hero.value
    val input = activeHero?.deferredBadges
    LaunchedEffect(input) {
        if (input != null && readyBadges.value?.input != input) {
            readyBadges.value = ReadyBadges(input, VideoBadgeFormatter.badgesFor(input))
        }
    }
    TvHeroHeader(item = activeHero?.withReadyBadges(readyBadges.value), compact = true)
}

// AndroidView did not expose individual cells in the TV accessibility tree during testing.
// Keep Compose semantics for screen readers. Decide once on entry to avoid switching under focus.
@Composable
private fun nativePosterGridAvailable(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        manager != null && !manager.isTouchExplorationEnabled &&
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty()
    }
}

/** Preserve a file across a re-sort. If it disappeared, use the closest remaining slot. */
internal fun libraryGridTarget(
    items: List<HomeVideoItem>, id: Long?, fallback: Int, key: (HomeVideoItem) -> Long = { it.id }
): Int {
    if (items.isEmpty()) return 0
    if (id != null && items.getOrNull(fallback)?.let(key) != id) {
        val index = items.indexOfFirst { key(it) == id }
        if (index >= 0) return index
    }
    return fallback.coerceIn(0, items.lastIndex)
}
