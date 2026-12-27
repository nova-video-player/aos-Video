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

import android.content.Context
import android.graphics.Rect
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil3.imageLoader
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.common.LocalActiveSharedPosterKey
import com.archos.mediacenter.video.ui.common.LocalAnimatedVisibilityScope
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.common.sharedPosterElement
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.navigation.LocalExtendedDetails
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.theme.NovaThemeColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// A mixed search can contain a file, series and collection with the same database ID.
// Reserve separate high bits for aggregate posters. Keep navigation IDs untouched.
internal val HomeVideoItem.gridId: Long
    get() = when {
        isCollection -> id or (1L shl 62)
        isTvShow -> id or (1L shl 61)
        else -> id
    }

/** Only the scrolling surface is native. The pane still owns focus bookmarks, hero and navigation. */
@Composable
internal fun TvNativePosterGrid(
    items: List<HomeVideoItem>,
    restoreIndex: Int?,
    above: FocusRequester?,
    rail: FocusRequester?,
    onScroll: (Boolean) -> Unit,
    onFocus: (Int, HomeVideoItem) -> Unit,
    onClick: (Int, HomeVideoItem) -> Unit,
    modifier: Modifier = Modifier,
    enterFirst: Boolean = false
) {
    val colors = NovaTheme.colors
    val currentFocus by rememberUpdatedState(onFocus)
    val currentClick by rememberUpdatedState(onClick)
    val extended = LocalExtendedDetails.current
    val currentAbove by rememberUpdatedState(above)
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
            val scope = rememberCoroutineScope()
            val adapter = remember {
                PosterGridAdapter(colors, scope, { index, item -> currentFocus(index, item) }, extended) { index, item, rect ->
                    clickedBounds = rect
                    currentClick(index, item)
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    PosterRecyclerView(context) { index, keyCode ->
                        when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP ->
                                index < LIBRARY_GRID_COLUMNS && currentAbove?.requestFocus() == true
                            KeyEvent.KEYCODE_DPAD_LEFT ->
                                index % LIBRARY_GRID_COLUMNS == 0 && currentRail?.requestFocus() == true
                            KeyEvent.KEYCODE_DPAD_RIGHT -> index == adapter.itemCount - 1
                            else -> false
                        }
                    }.apply {
                        val dp = resources.displayMetrics.density
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        val edge = (21 * dp).toInt() // 28 dp inset minus half the 14 dp gutter
                        setPadding(edge, 0, edge, 0)
                        itemAnimator = null
                        setItemViewCacheSize(LIBRARY_GRID_COLUMNS)
                        this.adapter = adapter
                        addOnScrollListener(object : RecyclerView.OnScrollListener() {
                            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                                if (dy != 0) adapter.onVerticalScroll(recyclerView, dy)
                            }

                            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                                adapter.updatePreload(recyclerView)
                                currentScroll(newState != RecyclerView.SCROLL_STATE_IDLE)
                            }
                        })
                    }
                },
                onRelease = { it.adapter = null },
                update = { grid ->
                    adapter.show(grid, items, restoreIndex)
                    if (enterFirst && !grid.hasFocus() && adapter.itemCount > 0) grid.focusPoster(0)
                    adapter.hideFlyingPoster(grid, flying?.gridId)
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

// Repeats can arrive before this animation finishes.
private const val ROW_SCROLL_MS = 90
private val rowEasing = DecelerateInterpolator()

internal class PosterRecyclerView(
    context: Context,
    private val boundary: (Int, Int) -> Boolean
) : RecyclerView(context) {
    init {
        layoutManager = PosterLayoutManager(context)
        overScrollMode = OVER_SCROLL_NEVER
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        val child = focusedChild
        if (event.action == KeyEvent.ACTION_DOWN && child != null) {
            val index = getChildAdapterPosition(child)
            val up = event.keyCode == KeyEvent.KEYCODE_DPAD_UP
            if (up || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (index == NO_POSITION) return true
                if (up && index < LIBRARY_GRID_COLUMNS) {
                    // Enter the tab or filter only on a fresh press from the first row.
                    if (event.repeatCount == 0) boundary(index, event.keyCode)
                } else {
                    moveOneRow(child, index, up)
                }
                return true
            }
            if (index != NO_POSITION && boundary(index, event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun moveOneRow(child: View, index: Int, up: Boolean) {
        val last = (adapter?.itemCount ?: return) - 1
        if (!up && index / LIBRARY_GRID_COLUMNS == last / LIBRARY_GRID_COLUMNS) return
        val target = if (up) index - LIBRARY_GRID_COLUMNS else minOf(index + LIBRARY_GRID_COLUMNS, last)
        val direction = if (up) View.FOCUS_UP else View.FOCUS_DOWN
        // Compose only sees attached children. Let GridLayoutManager lay out the next
        // row before Compose can redirect Up to a tab while scrolling is in flight.
        val next = findViewHolderForAdapterPosition(target)?.itemView ?: run {
            focusSearch(child, direction)
            findViewHolderForAdapterPosition(target)?.itemView
        }
        if (next?.requestFocus(direction) == true) {
            playSoundEffect(if (up) SoundEffectConstants.NAVIGATION_UP else SoundEffectConstants.NAVIGATION_DOWN)
        }
    }
}

/** Leave focus search and recycling to GridLayoutManager. Align the whole card including captions. */
internal class PosterLayoutManager(context: Context) : GridLayoutManager(context, LIBRARY_GRID_COLUMNS) {
    override fun onRequestChildFocus(
        parent: RecyclerView, state: RecyclerView.State, child: View, focused: View?
    ): Boolean {
        if (focused == null || parent.isComputingLayout) return true
        val dy = child.top - (parent.height - child.height) / 2
        if (dy != 0 && parent.canScrollVertically(dy)) {
            parent.smoothScrollBy(0, dy, rowEasing, ROW_SCROLL_MS)
        }
        return true
    }
}

private fun RecyclerView.focusPoster(index: Int) {
    // A bookmark can be many screens outside the attached children after Back.
    // Preserve the center alignment when a sort moves an already focused card.
    val inset = focusedChild?.let { (height - it.height) / 2 } ?: 0
    (layoutManager as GridLayoutManager).scrollToPositionWithOffset(index, inset)
    doOnLayout { findViewHolderForAdapterPosition(index)?.itemView?.requestFocus() }
}

internal class PosterGridAdapter(
    private val colors: NovaThemeColors,
    private val scope: CoroutineScope,
    private val onFocus: (Int, HomeVideoItem) -> Unit,
    private val extended: (Long, Boolean) -> Unit = { _, _ -> },
    private val onClick: (Int, HomeVideoItem, Rect) -> Unit
) : ListAdapter<HomeVideoItem, PosterGridAdapter.Holder>(PosterDiff) {
    private var firstArtwork: LauncherPerfTracer.FirstArtwork? = null
    private var submitted: List<HomeVideoItem>? = null
    private var flyingId: Long? = null
    private var focusedRow: Int? = null
    private val receivedFocus get() = focusedRow != null
    private var scrollingDown = true
    private var preload: Job? = null

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int) = getItem(position).gridId

    fun onVerticalScroll(grid: RecyclerView, dy: Int) {
        // A D-pad scroll can finish with a small alignment correction in
        // the opposite direction. Trust focused rows while the grid owns focus.
        if (!grid.hasFocus()) scrollingDown = dy > 0
        // Immediate jumps can move the viewport without changing the scroll state.
        if (grid.scrollState == RecyclerView.SCROLL_STATE_IDLE) updatePreload(grid)
    }

    fun updatePreload(grid: RecyclerView) {
        preload?.cancel()
        if (grid.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
        preload = scope.launch {
            // Ignore the short idle gaps between D-pad repeats. Warm only Coil's shared
            // cache, without laying out extra cards or competing with visible requests.
            delay(PRELOAD_IDLE_MS)
            if (!grid.isShown || grid.adapter !== this@PosterGridAdapter) return@launch
            val context = grid.context
            val loader = context.imageLoader
            val rows = posterPreloadRows(loader.memoryCache?.maxSize ?: 0L)
            if (rows == 0) return@launch
            var first = itemCount
            var last = RecyclerView.NO_POSITION
            for (i in 0 until grid.childCount) {
                val child = grid.getChildAt(i)
                if (child.bottom <= 0 || child.top >= grid.height) continue
                val index = grid.getChildAdapterPosition(child)
                if (index == RecyclerView.NO_POSITION) continue
                first = minOf(first, index)
                last = maxOf(last, index)
            }
            val items = currentList
            val positions = posterPreloadPositions(first..last, items.size, rows, scrollingDown)
            preloadPosters(context, items, positions)
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        preload?.cancel()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    fun show(grid: RecyclerView, items: List<HomeVideoItem>, restoreIndex: Int?) {
        // A bookmark outside the preview must wait for the full list, even if its contents
        // are identical to the preview. Never pull focus back after the user left the grid.
        if (submitted === items && (restoreIndex == null || receivedFocus)) return
        if (LauncherPerfTracer.detailed && submitted !== items) {
            firstArtwork = if (items.isEmpty()) null else LauncherPerfTracer.FirstArtwork()
        }
        submitted = items
        preload?.cancel()
        // ListAdapter discards stale diffs when a preview is overtaken by the full result.
        submitList(items) {
            if (grid.adapter !== this) return@submitList
            updatePreload(grid)
            if (!receivedFocus && restoreIndex != null) {
                grid.focusPoster(restoreIndex)
            } else if (grid.hasFocus() && items.isNotEmpty()) {
                // A refresh can insert or remove titles before the focused card while a diff runs.
                val holder = grid.focusedChild?.let(grid::getChildViewHolder)
                val position = holder?.layoutPosition ?: 0
                val target = libraryGridTarget(items, holder?.itemId, position) { it.gridId }
                if (target != position) grid.focusPoster(target)
                onFocus(target, items[target])
            }
        }
    }

    fun hideFlyingPoster(grid: RecyclerView, id: Long?) {
        if (flyingId == id) return
        flyingId?.let { (grid.findViewHolderForItemId(it) as? Holder)?.card?.hidePoster = false }
        flyingId = id
        id?.let { (grid.findViewHolderForItemId(it) as? Holder)?.card?.hidePoster = true }
    }

    class Holder(val card: NativePosterCard) : RecyclerView.ViewHolder(card)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val width = (parent.width - parent.paddingLeft - parent.paddingRight) / LIBRARY_GRID_COLUMNS
        val card = NativePosterCard(parent.context, colors, width)
        val holder = Holder(card)
        card.setOnFocusChangeListener { _, focused ->
            val index = holder.bindingAdapterPosition
            if (focused && index != RecyclerView.NO_POSITION) {
                val row = index / LIBRARY_GRID_COLUMNS
                focusedRow?.let { previous ->
                    if (row != previous) scrollingDown = row > previous
                }
                focusedRow = row
                onFocus(index, getItem(index))
            }
        }
        card.setOnLongClickListener {
            val index = holder.bindingAdapterPosition
            if (index == RecyclerView.NO_POSITION) return@setOnLongClickListener false
            val item = getItem(index)
            if (item.isCollection) return@setOnLongClickListener false
            preload?.cancel()
            extended(item.id, item.isTvShow)
            true
        }
        card.setOnClickListener {
            preload?.cancel()
            val index = holder.bindingAdapterPosition
            if (index != RecyclerView.NO_POSITION) onClick(index, getItem(index), card.posterBounds())
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        holder.card.hidePoster = item.gridId == flyingId
        holder.card.firstArtwork = firstArtwork?.bind()
        holder.card.bind(item)
    }

    override fun onViewAttachedToWindow(holder: Holder) {
        // A cached view can return without a rebind after the shared transition.
        holder.card.hidePoster = holder.itemId == flyingId
    }

    override fun onViewRecycled(holder: Holder) = holder.card.recycle()

    private object PosterDiff : DiffUtil.ItemCallback<HomeVideoItem>() {
        override fun areItemsTheSame(oldItem: HomeVideoItem, newItem: HomeVideoItem) = oldItem.gridId == newItem.gridId
        override fun areContentsTheSame(oldItem: HomeVideoItem, newItem: HomeVideoItem) = oldItem == newItem
    }
}
