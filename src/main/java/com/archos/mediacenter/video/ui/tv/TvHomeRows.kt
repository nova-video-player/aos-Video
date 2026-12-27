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

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.imageLoader
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.CategoryTileArtwork
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.navigation.LocalExtendedDetails
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Observe both axes outside composition. A new scroll cancels even an in-flight batch. */
@Composable
internal fun PreloadHomeRow(column: LazyListState, row: LazyListState, items: List<HomeVideoItem>) {
    val context = LocalContext.current
    LaunchedEffect(context, column, row, items) {
        snapshotFlow {
            if (column.isScrollInProgress || row.isScrollInProgress) return@snapshotFlow null
            val layout = row.layoutInfo
            val visible = layout.visibleItemsInfo
            if (layout.totalItemsCount != items.size || visible.isEmpty()) return@snapshotFlow null
            visible.first().index..visible.last().index
        }.collectLatest { visible ->
            if (visible == null) return@collectLatest
            delay(PRELOAD_IDLE_MS)
            val budget = context.imageLoader.memoryCache?.maxSize ?: 0L
            val positions = homePosterPositions(visible, items.size, budget, forward = !row.lastScrolledBackward)
            preloadPosters(context, items, positions)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvVideoRow(
    title: String,
    items: List<HomeVideoItem>,
    rowListState: LazyListState,
    targetFocusIndex: Int,
    rowFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onFocus: (Int, HomeVideoItem) -> Unit,
    onClick: (HomeVideoItem) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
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
                    modifier = Modifier.onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.repeatCount == 0) {
                            return@onPreviewKeyEvent false
                        }
                        val forward = when (event.key) {
                            Key.DirectionRight -> isLtr
                            Key.DirectionLeft -> !isLtr
                            else -> return@onPreviewKeyEvent false
                        }
                        // Spatial focus search can stall when repeats outrun scrolling.
                        // Follow list order and consume repeats at both ends of this row.
                        val target = if (forward) index + 1 else index - 1
                        val direction = if (forward) FocusDirection.Next else FocusDirection.Previous
                        if (target in items.indices && focusManager.moveFocus(direction)) {
                            rowListState.keepPosterVisible(target, forward)
                        }
                        true
                    },
                    rowFocusRequester = if (index == targetFocusIndex) rowFocusRequester else null,
                    leftFocusRequester = if (index == 0) leftFocusRequester else null,
                    onFocus = { onFocus(index, item) },
                    onClick = { onClick(item) }
                )
            }
        }
    }
}

/** Let normal scrolling continue until a repeat would take focus past the visible cards. */
private fun LazyListState.keepPosterVisible(target: Int, forward: Boolean) {
    val layout = layoutInfo
    val card = layout.visibleItemsInfo.firstOrNull { it.index == target }
    val width = card?.size ?: layout.visibleItemsInfo.firstOrNull()?.size ?: return
    // LazyRow offsets start after the leading padding, in list order even in RTL.
    val end = (layout.viewportEndOffset - layout.afterContentPadding - width).coerceAtLeast(0)
    if (card == null || card.offset !in 0..end) {
        requestScrollToItem(target, scrollOffset = if (forward) -end else 0)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvCategoryRow(
    title: String,
    tiles: List<CategoryTile>,
    entryTile: HomeDestination? = null,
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
            val entry = tiles.indexOfFirst { it.destination == entryTile }.coerceAtLeast(0)
            itemsIndexed(items = tiles, key = { _, tile -> tile.destination.name }) { index, tile ->
                TvCategoryCard(tile, rowFocusRequester.takeIf { index == entry },
                    leftFocusRequester.takeIf { index == 0 }, onFocus, compact = tiles.size > 4) { onClick(tile.destination) }
            }
        }
    }
}

/** Common card for the launcher and the network browser. */
@Composable
internal fun TvCategoryCard(
    tile: CategoryTile,
    rowFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    TvFocusableCard(Modifier.width(if (compact) 156.dp else 172.dp).height(102.dp), rowFocusRequester, onFocus, onClick,
        leftFocusRequester = leftFocusRequester) {
        val icon = if (tile.destination == HomeDestination.RESCAN) Modifier.rescanIcon() else Modifier
        CategoryTileArtwork(tile, Modifier.fillMaxSize(), iconModifier = icon)
    }
}

@Composable
internal fun TvFocusableCard(
    modifier: Modifier,
    rowFocusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    leftFocusRequester: FocusRequester? = null,
    scale: Float = 1.05f,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = NovaTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    var cardModifier = modifier
    if (rowFocusRequester != null) {
        cardModifier = cardModifier.focusRequester(rowFocusRequester)
    }
    if (leftFocusRequester != null) {
        cardModifier = cardModifier.focusProperties { left = leftFocusRequester }
    }
    if (isFocused) {
        cardModifier = cardModifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(2.dp, colors.focusBorder, RoundedCornerShape(10.dp))
    }
    Box(
        modifier = cardModifier
            .clip(RoundedCornerShape(10.dp))
            // TV navigation must also work immediately after touch or mouse input.
            .focusProperties { canFocus = true }
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .then(if (onLongClick == null) Modifier.clickable(onClick = onClick)
                else Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))
    ) {
        content()
    }
}

@Composable
private fun TvPosterCard(
    item: HomeVideoItem,
    modifier: Modifier,
    rowFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val extended = LocalExtendedDetails.current
    var cardModifier = modifier
        .fillMaxWidth()
        .aspectRatio(2f / 3f)
    if (rowFocusRequester != null) {
        cardModifier = cardModifier.focusRequester(rowFocusRequester)
    }
    if (leftFocusRequester != null) {
        cardModifier = cardModifier.focusProperties { start = leftFocusRequester }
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
                .combinedClickable(onClick = onClick, onLongClick = if (item.isCollection) null else {
                    { extended(item.id, item.isTvShow) }
                })
        ) {
            PosterArtwork(
                item = item,
                clipCorners = true,
                modifier = Modifier
                    .sharedPosterElement(item.posterKey, onlyWhenActive = true)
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
