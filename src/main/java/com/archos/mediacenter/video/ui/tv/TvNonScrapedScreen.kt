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

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.*
import com.archos.mediacenter.video.ui.data.mapper.VideoDetailsFormatter
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.MissingEntry
import com.archos.mediacenter.video.ui.viewmodel.NonScrapedState
import com.archos.mediacenter.video.ui.viewmodel.NonScrapedViewModel
import com.archos.mediaprovider.video.LoaderUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun TvNonScrapedScreen(
    state: NonScrapedState,
    model: NonScrapedViewModel,
    exit: () -> Unit,
    details: (UnmatchedVideo) -> Unit,
    identify: (UnmatchedVideo) -> Unit,
    retry: () -> Unit,
    refreshHome: () -> Unit,
    retryIdentification: () -> Unit
) {
    val colors = NovaTheme.colors
    val rows = state.rows
    val filter = state.filter
    val grid = state.grid && !filter.grouped
    val selection = state.selection
    val toolbar = remember { FocusRequester() }
    val anchor = remember { FocusRequester() }
    val primary = remember { FocusRequester() }
    var previewFocused by remember(grid, filter, selection != null) { mutableStateOf(false) }
    var showActions by remember(filter, grid, selection != null) { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var confirmRetry by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<List<UnmatchedVideo>?>(null) }
    var index by remember(rows) {
        val saved = model.anchor
        val found = rows.indexOfFirst { it.key == saved }
        mutableIntStateOf(if (found >= 0) found else model.index.coerceAtMost(rows.lastIndex))
    }
    val active = rows.getOrNull(index)?.item
    val selected = remember(selection, rows) {
        if (selection == null) emptyList() else rows.mapNotNull { it.item?.takeIf { row -> row.id in selection } }
    }
    val selectedTitle = stringResource(R.string.explorer_selected, selected.size)

    @Composable
    fun Actions() {
        Box(Modifier.toolbarMenuAnchor()) {
            ExplorerButton(stringResource(R.string.explorer_actions), trailingIcon = R.drawable.orb_list) {
                showActions = true
            }
            if (!showActions) return@Box
            val targets = if (selection == null) listOfNotNull(active) else selected
            val commands = mutableListOf<TvToolbarAction>()
            if (selection == null && active != null) {
                commands.add(TvToolbarAction(stringResource(R.string.leanback_scrap)) { identify(active) })
                commands.add(TvToolbarAction(stringResource(R.string.explorer_details)) { details(active) })
                commands.add(TvToolbarAction(stringResource(R.string.multiple_selection)) { model.toggle(active.id) })
            }
            if (targets.any { !it.watched }) commands.add(TvToolbarAction(stringResource(R.string.mark_as_watched)) {
                model.change(targets, FileAction.WATCH, refreshHome)
            })
            if (targets.any { it.watched }) commands.add(TvToolbarAction(stringResource(R.string.mark_as_not_watched)) {
                model.change(targets, FileAction.UNWATCH, refreshHome)
            })
            if (targets.isNotEmpty()) commands.add(TvToolbarAction(stringResource(R.string.video_browser_unindex_file)) {
                remove = targets
            })
            TvToolbarActionMenu(if (selection == null) active?.name.orEmpty() else selectedTitle,
                commands.map { action -> TvToolbarAction(action.label) { showActions = false; action.onClick() } },
                stringResource(R.string.explorer_ineligible), dismiss = { showActions = false })
        }
    }

    BackHandler {
        if (previewFocused && active != null) anchor.requestFocus()
        else if (!model.back()) exit()
    }
    Column(Modifier.fillMaxSize().background(colors.background).onPreviewKeyEvent {
        when {
            state.working -> true
            it.key == Key.Menu && active != null -> {
                if (it.type == KeyEventType.KeyUp) showActions = true
                true
            }
            it.key == Key.Search && selection == null -> {
                if (it.type == KeyEventType.KeyUp) search = true
                true
            }
            else -> false
        }
    }.padding(horizontal = 28.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(.8f).height(36.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Image(painterResource(R.drawable.leanback_title), null, Modifier.width(136.dp),
                colorFilter = ColorFilter.tint(colors.onBackground))
            val title = stringResource(R.string.non_scraped_videos)
            Text(if (state.loading && rows.isEmpty()) title else "$title (${state.count})",
                color = colors.onBackground, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val subtitle = listOfNotNull(filter.bucket, filter.search.takeIf { it.isNotBlank() }).joinToString("  ›  ")
            if (subtitle.isNotEmpty()) Text(subtitle, color = colors.textSecondary, maxLines = 1,
                fontSize = 14.sp, overflow = TextOverflow.Ellipsis)
        }
        BrowserToolbar {
            if (selection != null) {
                Text(selectedTitle, color = colors.onBackground, fontSize = 16.sp)
                ExplorerButton(stringResource(R.string.explorer_all), toolbar) {
                    model.select(rows.mapNotNullTo(hashSetOf()) { it.item?.id })
                }
                ExplorerButton(stringResource(R.string.explorer_clear)) { model.select(emptySet()) }
                Actions()
                ExplorerButton(stringResource(R.string.explorer_done)) { model.select(null) }
            } else {
                RetryIdentificationButton(toolbar) { confirmRetry = true }
                if (!filter.grouped) {
                    MissingChoice(stringResource(R.string.sort_mode), stringResource(filter.sort.label),
                        R.drawable.orb_sort, MissingSort.entries, filter.sort, { it.label }, model::sort)
                }
                val group = stringResource(R.string.episode_group_by)
                MissingChoice(group, if (filter.group == MissingGroup.ALL) group else stringResource(filter.group.label),
                    R.drawable.orb_list, MissingGroup.entries, filter.group, { it.label }, model::group)
                if (!filter.grouped) {
                    ExplorerButton(stringResource(if (grid) R.string.explorer_explorer else R.string.switch_to_grid)) {
                        model.toggleGrid()
                    }
                }
                ExplorerButton(stringResource(R.string.search_title)) { search = true }
                if (filter.search.isNotEmpty()) ExplorerButton(stringResource(R.string.explorer_clear)) { model.search("") }
                if (active != null) {
                    ExplorerButton(stringResource(R.string.explorer_select)) { model.select(emptySet()) }
                    if (grid) Actions()
                }
            }
        }
        if (state.failed) ExplorerButton(stringResource(R.string.refresh), click = retry)
        if (state.working) Text(stringResource(R.string.loading), color = colors.onBackground)
        if (rows.isEmpty()) {
            LaunchedEffect(state.loading) { if (!state.loading) toolbar.requestFocus() }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(when {
                    state.failed -> R.string.error
                    state.loading -> R.string.loading
                    filter.search.isNotEmpty() -> R.string.no_results_found
                    else -> R.string.you_have_no_non_scraped_videos
                }), color = colors.onBackground, fontSize = 19.sp)
            }
        } else key(grid, filter, selection != null) {
            val columns = if (grid) 4 else 1
            val split = !grid && !filter.grouped && selection == null
            val list = rememberLazyGridState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
            var restoring by remember { mutableStateOf(true) }
            var inList by remember { mutableStateOf(true) }
            LaunchedEffect(rows) {
                if (restoring || inList) {
                    restoring = true
                    if (list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                LazyVerticalGrid(GridCells.Fixed(columns), state = list,
                    modifier = Modifier.fillMaxHeight().fillMaxWidth(if (split) .54f else 1f)
                        .onBrowserStart(enabled = !grid) {
                            restoring = true
                            index = 0
                            model.index = 0
                            model.anchor = rows.first().key
                            list.requestScrollToItem(0)
                        }
                        .onFocusChanged { inList = it.hasFocus }.focusGroup(),
                    contentPadding = PaddingValues(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (grid) 12.dp else 3.dp)) {
                    itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
                        val item = row.item
                        var modifier = Modifier.focusProperties {
                            if (split) end = primary
                            if (i < columns) up = toolbar
                        }
                        if (i == index) modifier = modifier.focusRequester(anchor)
                        MissingCell(row, grid, selection?.contains(item?.id), modifier,
                            onFocus = {
                                if (!restoring || index == i) {
                                    index = i
                                    model.index = i
                                    model.anchor = row.key
                                }
                            },
                            open = {
                                if (item == null) model.enter(row.key)
                                else if (selection != null) model.toggle(item.id)
                                else details(item)
                            },
                            actions = { if (item != null) showActions = true else model.enter(row.key) })
                        if (restoring && i == index) LaunchedEffect(row.key) {
                            if (anchor.requestFocus()) restoring = false
                        }
                    }
                }
                if (split && active != null) Column(Modifier.weight(1f).fillMaxHeight()
                    .padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(colors.surface)
                    .padding(16.dp).onFocusChanged { previewFocused = it.hasFocus }
                    .onBrowserStart { anchor.requestFocus() }.focusGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MissingPreview(active)
                    ExplorerButton(stringResource(R.string.leanback_scrap), primary, accent = true) { identify(active) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExplorerButton(stringResource(R.string.explorer_details)) { details(active) }
                        Actions()
                    }
                }
            }
        }
        Text(if (filter.grouped) stringResource(filter.group.label) else stringResource(R.string.explorer_hint),
            color = colors.textSecondary, fontSize = 13.sp)
    }
    if (search) VideoSearchDialog(stringResource(R.string.unmatched_search), filter.search, { search = false }) {
        search = false
        model.search(it)
    }
    if (confirmRetry) TvConfirmSetting(stringResource(R.string.unmatched_retry),
        stringResource(R.string.unmatched_retry_message), { confirmRetry = false }) {
        confirmRetry = false
        retryIdentification()
    }
    remove?.let { targets ->
        TvConfirmSetting(stringResource(R.string.video_browser_unindex_file),
            stringResource(R.string.unmatched_remove, targets.size), { remove = null }) {
            remove = null
            model.change(targets, FileAction.UNINDEX, refreshHome)
        }
    }
}

@Composable
private fun <T> MissingChoice(
    title: String, text: String, icon: Int,
    choices: List<T>, current: T, label: (T) -> Int, choose: (T) -> Unit
) {
    Box(Modifier.toolbarMenuAnchor()) {
        var open by remember { mutableStateOf(false) }
        ExplorerButton(text, trailingIcon = icon) { open = true }
        if (open) TvToolbarChoiceMenu(title, choices, current, label = { stringResource(label(it)) },
            dismiss = { open = false }, choose = { open = false; choose(it) })
    }
}

@Composable
private fun RetryIdentificationButton(focus: FocusRequester, click: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var running by remember { mutableStateOf(LoaderUtils.getScrapeInProgress()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                running = LoaderUtils.getScrapeInProgress()
                delay(1000)
            }
        }
    }
    ExplorerButton(stringResource(R.string.unmatched_retry), focus, trailingIcon = R.drawable.orb_rescan,
        iconModifier = if (running) Modifier.spinningIcon(stringResource(R.string.scan_running)) else Modifier) {
        if (!running) click()
    }
}

@Composable
internal fun VideoSearchDialog(title: String, initial: String, close: () -> Unit, submit: (String) -> Unit) {
    val colors = NovaTheme.colors
    var text by rememberSaveable { mutableStateOf(initial) }
    Dialog(onDismissRequest = close) {
        val focus = remember { FocusRequester() }
        Column(Modifier.width(460.dp).background(colors.surface, RoundedCornerShape(14.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = colors.onSurface, fontSize = 18.sp)
            BasicTextField(text, { text = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().background(colors.background).padding(10.dp).focusRequester(focus),
                textStyle = TextStyle(color = colors.onSurface, fontSize = 17.sp),
                cursorBrush = SolidColor(colors.onSurface),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExplorerButton(stringResource(R.string.search_title), accent = true) { submit(text) }
                ExplorerButton(stringResource(android.R.string.cancel), click = close)
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Composable
private fun MissingCell(
    entry: MissingEntry, grid: Boolean, checked: Boolean?, modifier: Modifier,
    onFocus: () -> Unit, open: () -> Unit, actions: () -> Unit
) {
    val item = entry.item
    val colors = NovaTheme.colors
    val subtitle = remember(entry) {
        if (item == null) entry.key.substringBeforeLast('/', "") else listOfNotNull(
            item.video.durationMs.takeIf { it > 0 }?.let(VideoDetailsFormatter::formatDuration),
            item.resolution, item.folder.substringAfterLast('/').takeIf { it.isNotBlank() }
        ).joinToString(" · ")
    }
    val title = item?.name ?: (entry.key.substringAfterLast('/').ifBlank { entry.key } + " (${entry.count})")
    BrowserCell(title, subtitle, item?.video?.size ?: -1, item?.watched == true, item?.progress ?: 0f,
        grid, checked, modifier, onFocus, open, actions) {
        val shape = RoundedCornerShape(6.dp)
        Box((if (grid) Modifier.fillMaxSize().padding(bottom = 48.dp)
            else Modifier.width(70.dp).aspectRatio(16f / 9f))
            .clip(shape).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
            if (item == null) Image(painterResource(R.drawable.filetype_new_folder), null,
                Modifier.size(26.dp), colorFilter = ColorFilter.tint(colors.primary))
            else {
                val extension = item.name.substringAfterLast('.', "").takeIf { it.length in 1..5 }
                Text(extension?.uppercase() ?: "▶", color = colors.onSurface,
                    fontWeight = FontWeight.Bold, fontSize = if (grid) 20.sp else 13.sp)
                item.video.posterUri?.let {
                    AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.MissingPreview(item: UnmatchedVideo) {
    val colors = NovaTheme.colors
    val context = LocalContext.current
    var badges by remember(item) { mutableStateOf(listOfNotNull(item.resolution)) }
    var ready by remember(item) { mutableStateOf(false) }
    LaunchedEffect(item) {
        delay(180)
        badges = withContext(Dispatchers.Default) { VideoBadgeFormatter.profileOf(item.video).toTechnicalBadges() }
        ready = true
    }
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.CenterStart) {
        if (ready && item.video.posterUri != null) {
            AsyncImage(item.video.posterUri, null, Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)),
                contentScale = ContentScale.Fit)
        }
    }
    Text(stringResource(item.statusLabel), color = colors.primary,
        fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(item.name, color = colors.onBackground, fontWeight = FontWeight.Bold,
        fontSize = 21.sp, lineHeight = 24.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    Text(item.folder, color = colors.textSecondary, fontSize = 14.sp,
        lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    val metadata = remember(item, context) {
        listOfNotNull(
            item.video.durationMs.takeIf { it > 0 }?.let(VideoDetailsFormatter::formatDuration),
            item.video.size.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
            item.name.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.uppercase()
        ).joinToString("  ·  ")
    }
    if (metadata.isNotBlank()) Text(metadata, color = colors.onBackground, fontSize = 15.sp)
    BrowserBadges(badges)
    if (item.video.posterUri == null) Spacer(Modifier.weight(1f))
}
