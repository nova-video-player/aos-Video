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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.data.PagedMovie
import com.archos.mediacenter.video.ui.data.VideoBadgeFormatter
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieBadgeInput
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.LIBRARY_FOCUS_DEBOUNCE_MS
import com.archos.mediacenter.video.ui.viewmodel.LibraryPaneController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

private const val LIBRARY_GRID_COLUMNS = 6
private const val HERO_SETTLE_MS = 180L

/** Snapshot lookups never trigger paging. Only composed poster cells send viewport hints. */
private class LibraryPosters(
    val items: List<HomeVideoItem>,
    val page: List<PagedMovie>?
) {
    val offset = page?.firstOrNull()?.key?.position ?: 0
    val total = page?.firstOrNull()?.total ?: items.size
    private val byId = if (page == null) items.associateBy { it.id } else null

    fun find(id: Long): HomeVideoItem? =
        if (byId != null) byId[id] else items.firstOrNull { it.id == id }

    fun key(index: Int): String = page?.get(index)?.key?.group ?: items[index].posterKey
}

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
    val buckets = state.buckets
    val selectedBucketId = state.selectedBucketId
    val stream = controller.moviePager?.pages?.collectAsStateWithLifecycle()?.value
    val paging = stream?.collectAsLazyPagingItems()
    val snapshot = paging?.itemSnapshotList
    val posters = remember(state.items, snapshot) {
        val page = snapshot?.items
        LibraryPosters(page?.map { it.item } ?: state.items, page)
    }
    val items = posters.items
    val loads = paging?.loadState
    val isLoadingItems = if (loads == null) state.isLoadingItems else loads.refresh is LoadState.Loading
    val hasError = state.hasError || loads?.refresh is LoadState.Error || loads?.prepend is LoadState.Error
    val focusManager = LocalFocusManager.current
    val savedItemId = controller.savedFocusedItemId
    val savedItemIndex = controller.savedFocusedItemIndex
    val savedFocusInGrid = controller.savedFocusInGrid
    fun onSaveGridFocus(itemId: Long?, index: Int, inGrid: Boolean) {
        controller.savedFocusedItemId = itemId
        controller.savedFocusedItemIndex = if (inGrid) posters.offset + index else index
        if (inGrid) controller.moviePager?.bookmark = posters.page?.get(index)?.key
        controller.savedFocusInGrid = inGrid
    }

    val colors = NovaTheme.colors
    val gridState = rememberLazyListState()
    val gridTargetFocusRequester = remember { FocusRequester() }
    var focusedRowKey by remember(title, activeTab, selectedBucketId) { mutableStateOf<String?>(null) }
    val focusedItemIdState = remember(title, activeTab, selectedBucketId) { mutableStateOf(savedItemId) }
    // Keep the focus outline, click target and Back bookmark live. Only the hero waits.
    // A new focus cancels both the timer and any wait for the grid to finish scrolling.
    val heroItemId = remember(focusedItemIdState) { mutableStateOf(savedItemId) }
    LaunchedEffect(focusedItemIdState, gridState) {
        snapshotFlow { focusedItemIdState.value }.collectLatest { id ->
            if (id != heroItemId.value) {
                delay(HERO_SETTLE_MS)
                snapshotFlow { gridState.isScrollInProgress }.first { !it }
                heroItemId.value = id
            }
        }
    }
    // Read this only in the hero and the click handler. Badge completion must never
    // replace the grid or move focus while the user is holding a direction key.
    val readyBadges = remember(controller) { mutableStateOf<ReadyBadges?>(null) }
    val markPosterFocus = remember(controller, activeTab, selectedBucketId) {
        LauncherPerfTracer.firstPosterFocusTimer()
    }
    DisposableEffect(controller) {
        onDispose { controller.deactivate() }
    }
    LaunchedEffect(controller, isRailExpanded) {
        if (isRailExpanded) delay(LIBRARY_FOCUS_DEBOUNCE_MS)
        controller.ensureLoaded()
    }

    val targetItemIndex = remember(posters, savedItemId, savedItemIndex) {
        if (items.isEmpty()) {
            0
        } else {
            val group = controller.moviePager?.bookmark?.group
            val byGroup = posters.page?.indexOfFirst { it.key.group == group }?.takeIf { it >= 0 }
            val byId = savedItemId?.let { id ->
                items.indexOfFirst { it.id == id }
            }?.takeIf { it >= 0 }
            byGroup ?: byId ?: (savedItemIndex - posters.offset).coerceIn(0, items.lastIndex)
        }
    }

    val defaultHeroItem = remember(items, targetItemIndex) {
        items.getOrNull(targetItemIndex) ?: items.firstOrNull()
    }

    LaunchedEffect(isLoadingItems, posters, title) {
        if (isLoadingItems || items.isEmpty() || !savedFocusInGrid) return@LaunchedEffect
        val row = targetItemIndex / LIBRARY_GRID_COLUMNS
        // A rescan can move a poster to a different lazy item. Leave live focus
        // alone when the same row survives, including when a preview grows.
        if (focusedRowKey != null) {
            if (isRailExpanded) return@LaunchedEffect
            val sameRow = focusedRowKey == posters.key(row * LIBRARY_GRID_COLUMNS)
            if (sameRow && savedItemId == items[targetItemIndex].id && savedItemIndex == posters.offset + targetItemIndex) {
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
            heroItemId = heroItemId,
            posters = posters,
            defaultHeroItem = defaultHeroItem,
            isRailExpanded = isRailExpanded,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Unified cinematic hero metadata anchored at the top (isolated scope so grid never recomposes on focus move)
            TvLibraryHeroSlot(
                readyBadges = readyBadges,
                heroItemId = heroItemId,
                posters = posters,
                defaultHeroItem = defaultHeroItem
            )

        Spacer(modifier = Modifier.height(6.dp))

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
                val tabLabel = if (isSelected && buckets.isEmpty() && !isLoadingItems && !hasError) {
                    "$baseLabel (${posters.total})"
                } else {
                    baseLabel
                }
                var chipModifier: Modifier = Modifier
                if (isSelected) {
                    chipModifier = chipModifier.focusRequester(entryFocusRequester)
                }
                if (index == 0 && leftRailFocusRequester != null) {
                    chipModifier = chipModifier.focusProperties { left = leftRailFocusRequester }
                }
                TvLibraryChip(
                    label = tabLabel,
                    isSelected = isSelected,
                    modifier = chipModifier.onFocusChanged { state ->
                        if (state.isFocused) {
                            // During Back the active chip can be the only focus target
                            // until Paging presents the bookmarked movie's first page.
                            val restoring = isSelected && controller.moviePager?.bookmark != null &&
                                items.isEmpty() && isLoadingItems && controller.savedFocusInGrid
                            if (!restoring) onSaveGridFocus(savedItemId, savedItemIndex, false)
                            controller.selectTab(tab, false)
                        }
                    },
                    onClick = {
                        onSaveGridFocus(savedItemId, savedItemIndex, false)
                        controller.selectTab(tab, true)
                    }
                )
            }
        }

        // Dimension 2b: Secondary sub-filter chips when a grouped tab has buckets
        if (buckets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = buckets,
                    key = { _, bucket -> "${activeTab}_${bucket.id}" }
                ) { index, bucket ->
                    val isSelected = (selectedBucketId ?: buckets.firstOrNull()?.id) == bucket.id
                    var bucketModifier: Modifier = Modifier
                    if (index == 0 && leftRailFocusRequester != null) {
                        bucketModifier = bucketModifier.focusProperties { left = leftRailFocusRequester }
                    }
                    TvLibraryChip(
                        label = "${bucket.label} (${bucket.count})",
                        isSelected = isSelected,
                        compact = true,
                        modifier = bucketModifier.onFocusChanged { state ->
                            if (state.isFocused) {
                                onSaveGridFocus(savedItemId, savedItemIndex, false)
                                controller.selectBucket(bucket, false)
                            }
                        },
                        onClick = {
                            onSaveGridFocus(savedItemId, savedItemIndex, false)
                            controller.selectBucket(bucket, true)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (hasError) {
            TvLibraryChip(
                label = stringResource(R.string.error) + " · " + stringResource(R.string.refresh),
                isSelected = false,
                modifier = Modifier.padding(horizontal = 28.dp),
                onClick = {
                    if (paging != null) paging.retry() else controller.retry()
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
            hasError && items.isEmpty() -> Unit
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
            else -> {
                LazyColumn(
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = 28.dp,
                        end = 28.dp,
                        top = 6.dp,
                        bottom = 44.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(
                        count = (items.size + LIBRARY_GRID_COLUMNS - 1) / LIBRARY_GRID_COLUMNS,
                        key = { row -> posters.key(row * LIBRARY_GRID_COLUMNS) }
                    ) { row ->
                        TvLibraryPosterRow(items, row) { index, item ->
                            if (paging != null && paging.itemSnapshotList === snapshot) paging[index]
                            val isTarget = index == targetItemIndex
                            val isFirstColumn = index % LIBRARY_GRID_COLUMNS == 0
                            TvLibraryGridCard(
                                item = item,
                                focusRequester = if (isTarget) gridTargetFocusRequester else null,
                                leftFocusRequester = if (isFirstColumn) leftRailFocusRequester else null,
                                isLastPoster = index == items.lastIndex,
                                // Up must still reach a retry button or bucket row when one is present.
                                upFocusRequester = if (index + posters.offset < LIBRARY_GRID_COLUMNS && buckets.isEmpty() && !hasError) {
                                    entryFocusRequester
                                } else null,
                                onFocus = {
                                    focusedRowKey = posters.key(row * LIBRARY_GRID_COLUMNS)
                                    markPosterFocus()
                                    focusedItemIdState.value = item.id
                                    onSaveGridFocus(item.id, index, true)
                                },
                                onClick = {
                                    focusedItemIdState.value = item.id
                                    onSaveGridFocus(item.id, index, true)
                                    onItemClick(item.withReadyBadges(readyBadges.value))
                                }
                            )
                        }
                    }
                    if (loads?.append is LoadState.Error) {
                        item(key = "retry_append") {
                            TvLibraryChip(
                                label = stringResource(R.string.error) + " · " + stringResource(R.string.refresh),
                                isSelected = false,
                                onClick = {
                                    focusManager.moveFocus(FocusDirection.Up)
                                    paging.retry()
                                }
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvLibraryChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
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
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = if (compact) 12.dp else 14.dp,
                vertical = if (compact) 6.dp else 8.dp
            )
        )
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
    var cardModifier: Modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(2f / 3f)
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
    if (isFocused) {
        cardModifier = cardModifier
            .graphicsLayer {
                scaleX = 1.05f
                scaleY = 1.05f
            }
            .border(2.5.dp, colors.focusBorder, RoundedCornerShape(8.dp))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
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

@Composable
private fun TvLibraryBackdropSlot(
    heroItemId: State<Long?>,
    posters: LibraryPosters,
    defaultHeroItem: HomeVideoItem?,
    isRailExpanded: Boolean,
    modifier: Modifier = Modifier
) {
    val activeHero = heroItemId.value?.let(posters::find) ?: defaultHeroItem
    TvHeroBackdropLayer(
        backdropModel = activeHero?.backdropModel,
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
    heroItemId: State<Long?>,
    posters: LibraryPosters,
    defaultHeroItem: HomeVideoItem?
) {
    val activeHero = heroItemId.value?.let(posters::find) ?: defaultHeroItem
    val input = activeHero?.deferredBadges
    LaunchedEffect(input) {
        if (input != null && readyBadges.value?.input != input) {
            readyBadges.value = ReadyBadges(input, VideoBadgeFormatter.badgesFor(input))
        }
    }
    TvHeroHeader(item = activeHero?.withReadyBadges(readyBadges.value), compact = true)
}
