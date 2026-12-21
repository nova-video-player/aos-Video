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

import android.graphics.Rect
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.archos.mediacenter.video.ui.common.LocalActiveSharedPosterKey
import com.archos.mediacenter.video.ui.common.LocalAnimatedVisibilityScope
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.theme.NovaThemeColors

/** Only the scrolling surface is native. The pane still owns focus bookmarks, hero and navigation. */
@Composable
internal fun TvNativeMovieGrid(
    items: List<HomeVideoItem>,
    restoreIndex: Int?,
    tabs: FocusRequester?,
    rail: FocusRequester?,
    onScroll: (Boolean) -> Unit,
    onFocus: (Int, HomeVideoItem) -> Unit,
    onClick: (Int, HomeVideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NovaTheme.colors
    val currentFocus by rememberUpdatedState(onFocus)
    val currentClick by rememberUpdatedState(onClick)
    val currentTabs by rememberUpdatedState(tabs)
    val currentRail by rememberUpdatedState(rail)
    val currentScroll by rememberUpdatedState(onScroll)

    // One Compose poster participates in the shared transition, only during navigation.
    // Save local coordinates for the return flight, since the grid is recreated on Back.
    var clickedBounds by rememberSaveable { mutableStateOf<Rect?>(null) }
    val transition = LocalAnimatedVisibilityScope.current?.transition
    val activeKey = LocalActiveSharedPosterKey.current
    val bounds = clickedBounds
    val flying = if (bounds != null && activeKey != null && transition != null &&
        (transition.currentState != EnterExitState.Visible || transition.targetState != EnterExitState.Visible)
    ) items.firstOrNull { it.posterKey == activeKey } else null

    Box(modifier.semantics { isTraversalGroup = true }) {
        key(colors) {
            val adapter = remember {
                MovieGridAdapter(colors, { index, item -> currentFocus(index, item) }) { index, item, rect ->
                    clickedBounds = rect
                    currentClick(index, item)
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    VerticalGridView(context).apply {
                        val dp = resources.displayMetrics.density
                        setNumColumns(LIBRARY_GRID_COLUMNS)
                        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        // Finish a one-row scroll before the next held-key repeat.
                        setSmoothScrollSpeedFactor(0.25f)
                        setSmoothScrollByBehavior(MovieScrollBehavior)
                        val edge = (21 * dp).toInt() // 28 dp inset minus half the 14 dp gutter
                        setPadding(edge, 0, edge, 0)
                        itemAnimator = null
                        setItemViewCacheSize(LIBRARY_GRID_COLUMNS)
                        this.adapter = adapter
                        addOnScrollListener(object : RecyclerView.OnScrollListener() {
                            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                                currentScroll(newState != RecyclerView.SCROLL_STATE_IDLE)
                            }
                        })
                        setOnKeyInterceptListener { event ->
                            val index = focusedChild?.let(::getChildAdapterPosition) ?: RecyclerView.NO_POSITION
                            if (index < 0 || event.action != KeyEvent.ACTION_DOWN) false
                            else when (event.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP ->
                                    index < LIBRARY_GRID_COLUMNS && currentTabs?.requestFocus() == true
                                KeyEvent.KEYCODE_DPAD_LEFT ->
                                    index % LIBRARY_GRID_COLUMNS == 0 && currentRail?.requestFocus() == true
                                KeyEvent.KEYCODE_DPAD_RIGHT -> index == adapter.itemCount - 1
                                else -> false
                            }
                        }
                    }
                },
                onRelease = { it.adapter = null },
                update = { grid ->
                    adapter.show(grid, items, restoreIndex)
                    adapter.hideFlyingPoster(grid, flying?.id)
                }
            )
        }
        if (flying != null && bounds != null) {
            with(LocalDensity.current) {
                PosterArtwork(
                    item = flying,
                    clipCorners = true,
                    modifier = Modifier
                        .absoluteOffset { IntOffset(bounds.left, bounds.top) }
                        .requiredSize(bounds.width().toDp(), bounds.height().toDp())
                        .sharedPosterElement(flying.posterKey)
                )
            }
        }
    }
}

private object MovieScrollBehavior : BaseGridView.SmoothScrollByBehavior {
    private val easing = DecelerateInterpolator()
    override fun configSmoothScrollByDuration(dx: Int, dy: Int) = 90
    override fun configSmoothScrollByInterpolator(dx: Int, dy: Int) = easing
}

private class MovieGridAdapter(
    private val colors: NovaThemeColors,
    private val onFocus: (Int, HomeVideoItem) -> Unit,
    private val onClick: (Int, HomeVideoItem, Rect) -> Unit
) : ListAdapter<HomeVideoItem, MovieGridAdapter.Holder>(MovieDiff) {
    private var submitted: List<HomeVideoItem>? = null
    private var flyingId: Long? = null
    private var receivedFocus = false

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int) = getItem(position).id

    fun show(grid: VerticalGridView, items: List<HomeVideoItem>, restoreIndex: Int?) {
        // A bookmark outside the preview must wait for the full list, even if its contents
        // are identical to the preview. Never pull focus back after the user left the grid.
        if (submitted === items && (restoreIndex == null || receivedFocus)) return
        submitted = items
        // ListAdapter discards stale diffs when a preview is overtaken by the full result.
        submitList(items) {
            if (grid.adapter !== this) return@submitList
            if (!receivedFocus && restoreIndex != null) {
                grid.selectedPosition = restoreIndex
                grid.doOnLayout { it.requestFocus() }
            } else if (grid.hasFocus()) {
                // A refresh can insert or remove titles before the focused card while a diff runs.
                val id = grid.focusedChild?.let { grid.getChildViewHolder(it).itemId }
                val target = libraryGridTarget(items, id, grid.selectedPosition)
                if (target != grid.selectedPosition) grid.selectedPosition = target
                onFocus(target, items[target])
            }
        }
    }

    fun hideFlyingPoster(grid: VerticalGridView, id: Long?) {
        if (flyingId == id) return
        flyingId?.let { (grid.findViewHolderForItemId(it) as? Holder)?.card?.hidePoster = false }
        flyingId = id
        id?.let { (grid.findViewHolderForItemId(it) as? Holder)?.card?.hidePoster = true }
    }

    class Holder(val card: NativeMovieCard) : RecyclerView.ViewHolder(card)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val width = (parent.width - parent.paddingLeft - parent.paddingRight) / LIBRARY_GRID_COLUMNS
        val card = NativeMovieCard(parent.context, colors, width)
        val holder = Holder(card)
        card.setOnFocusChangeListener { _, focused ->
            val index = holder.bindingAdapterPosition
            if (focused && index != RecyclerView.NO_POSITION) {
                receivedFocus = true
                onFocus(index, getItem(index))
            }
        }
        card.setOnClickListener {
            val index = holder.bindingAdapterPosition
            if (index != RecyclerView.NO_POSITION) onClick(index, getItem(index), card.posterBounds())
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        holder.card.hidePoster = item.id == flyingId
        holder.card.bind(item)
    }

    override fun onViewAttachedToWindow(holder: Holder) {
        // A cached view can return without a rebind after the shared transition.
        holder.card.hidePoster = holder.itemId == flyingId
    }

    override fun onViewRecycled(holder: Holder) = holder.card.recycle()

    private object MovieDiff : DiffUtil.ItemCallback<HomeVideoItem>() {
        override fun areItemsTheSame(oldItem: HomeVideoItem, newItem: HomeVideoItem) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: HomeVideoItem, newItem: HomeVideoItem) = oldItem == newItem
    }
}
