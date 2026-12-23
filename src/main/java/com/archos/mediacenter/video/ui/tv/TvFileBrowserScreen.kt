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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.*
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.ExplorerState
import com.archos.mediacenter.video.ui.viewmodel.FileBrowserViewModel

private enum class Panel { FOLDER, ITEM, BATCH }

@Composable
internal fun TvFileBrowserScreen(
    state: ExplorerState,
    model: FileBrowserViewModel,
    exit: () -> Unit,
    execute: (FileAction, List<BrowserFile>) -> Unit
) {
    if (state.path.isEmpty()) return
    val colors = NovaTheme.colors
    val files = state.files
    val grid = state.grid
    val directory = state.folder
    val context = LocalContext.current
    var panel by remember(directory) { mutableStateOf<Panel?>(null) }
    var confirm by remember(directory) { mutableStateOf<Pair<FileAction, List<BrowserFile>>?>(null) }
    var activeKey by remember(directory) { mutableStateOf(model.anchor) }
    var lastIndex by remember(directory) { mutableIntStateOf(0) }
    val positions = remember(files) { files.mapIndexed { i, file -> file.key to i }.toMap() }
    val index = positions[activeKey] ?: lastIndex.coerceAtMost(files.lastIndex)
    val active = files.getOrNull(index)
    val selectedFiles = remember(state.selection, files) { state.selectedFiles() }
    val selecting = state.selecting
    val items = if (selecting) selectedFiles else listOfNotNull(active)
    val commands = remember(items, selecting) { fileActions(items, selecting) }
    val toolbar = remember { FocusRequester() }
    val anchor = remember { FocusRequester() }
    val primary = remember { FocusRequester() }
    var paneFocused by remember { mutableStateOf(false) }
    val selectedTitle = stringResource(R.string.explorer_selected, selectedFiles.size)

    fun run(action: FileAction, targets: List<BrowserFile> = items) {
        panel = null
        when (action) {
            FileAction.SELECT -> targets.singleOrNull()?.let { model.toggle(it) }
            FileAction.OPEN -> targets.singleOrNull()?.let {
                if (it.directory) model.enter(BrowserFolder(it.uri, it.name)) else execute(action, targets)
            }
            FileAction.DELETE, FileAction.EXCLUDE, FileAction.INCLUDE, FileAction.UNINDEX ->
                confirm = action to targets
            else -> execute(action, targets)
        }
    }

    fun open(file: BrowserFile) {
        when {
            selecting -> model.toggle(file)
            file.video != null -> run(FileAction.DETAILS, listOf(file))
            else -> run(FileAction.OPEN, listOf(file))
        }
    }

    @Composable
    fun ActionMenuButton(mode: Panel) {
        Box(Modifier.toolbarMenuAnchor()) {
            val folder = mode == Panel.FOLDER
            ExplorerButton(stringResource(if (folder) R.string.explorer_options else R.string.explorer_actions),
                trailingIcon = R.drawable.orb_list) {
                if (folder) model.loadOptions()
                panel = mode
            }
            if (panel != mode) return@Box
            val options = state.options
            val actions = if (folder) options?.actions.orEmpty() else commands
            val entries = actions.map { command ->
                TvToolbarAction(stringResource(command.label)) {
                    run(command, if (folder) emptyList() else items)
                }
            } + if (folder) options?.volumes.orEmpty().mapIndexed { i, volume ->
                TvToolbarAction(volume.name, if (i == 0) stringResource(R.string.explorer_storage) else null) {
                    panel = null
                    model.enter(volume)
                }
            } else emptyList()
            TvToolbarActionMenu(
                title = when (mode) {
                    Panel.FOLDER -> directory.name
                    Panel.ITEM -> active?.name.orEmpty()
                    Panel.BATCH -> selectedTitle
                },
                actions = entries,
                emptyLabel = stringResource(if (folder) R.string.loading else R.string.explorer_ineligible),
                dismiss = { panel = null }
            )
        }
    }

    BackHandler {
        if (paneFocused && active != null) anchor.requestFocus()
        else if (!model.back()) exit()
    }
    Box(Modifier.fillMaxSize().background(colors.background).onPreviewKeyEvent { event ->
        when {
            state.working -> true
            event.key == Key.Menu && active != null -> {
                if (event.type == KeyEventType.KeyUp) panel = if (selecting) Panel.BATCH else Panel.ITEM
                true
            }
            event.key == Key.MediaPlay && active?.video != null && !selecting -> {
                if (event.type == KeyEventType.KeyUp) run(FileAction.DETAILS)
                true
            }
            event.key == Key.Back && event.nativeKeyEvent.isLongPress && !selecting -> {
                exit()
                true
            }
            else -> false
        }
    }) {
        val showFallback = explorerBackground(active.takeUnless { selecting || grid }, grid)
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(.77f).height(36.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Image(painterResource(R.drawable.leanback_title), null, Modifier.width(136.dp),
                    colorFilter = ColorFilter.tint(colors.onBackground))
                Text(state.path.takeLast(3).joinToString("   ›   ") { it.name },
                    color = colors.onBackground, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BrowserToolbar {
                if (selecting) {
                    Text(selectedTitle, color = colors.onBackground, fontSize = 16.sp)
                    ExplorerButton(stringResource(R.string.explorer_all), toolbar) {
                        model.select(files.filterNot { it.directory }.mapTo(linkedSetOf()) { it.key })
                    }
                    ExplorerButton(stringResource(R.string.explorer_clear)) { model.select(emptySet()) }
                    ActionMenuButton(Panel.BATCH)
                    ExplorerButton(stringResource(R.string.explorer_done)) { model.select(null) }
                } else {
                    Box(Modifier.toolbarMenuAnchor()) {
                        var sorting by remember(directory) { mutableStateOf(false) }
                        ExplorerButton(stringResource(state.sort.label), toolbar, trailingIcon = R.drawable.orb_sort) {
                            sorting = true
                        }
                        if (sorting) TvToolbarChoiceMenu(
                            title = stringResource(R.string.sort_mode),
                            choices = FileSort.entries,
                            current = state.sort,
                            label = { stringResource(it.label) },
                            dismiss = { sorting = false },
                            choose = { order ->
                                sorting = false
                                model.sort(order)
                            }
                        )
                    }
                    ExplorerButton(stringResource(if (grid) R.string.explorer_explorer else R.string.switch_to_grid)) {
                        model.toggleGrid()
                    }
                    if (files.isNotEmpty()) {
                        ExplorerButton(stringResource(R.string.explorer_select)) { model.select(emptySet()) }
                        if (grid) ActionMenuButton(Panel.ITEM)
                    }
                    ActionMenuButton(Panel.FOLDER)
                }
            }
            if (state.error != null || state.working) {
                Text(stringResource(if (state.working) R.string.loading else state.error!!),
                    color = colors.onBackground, fontSize = 15.sp)
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                if (files.isEmpty()) {
                    LaunchedEffect(directory, selecting) { toolbar.requestFocus() }
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.error == null) Text(stringResource(if (state.loading) R.string.loading else R.string.explorer_empty),
                            color = colors.onBackground, fontSize = 18.sp)
                        if (!state.loading) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ExplorerButton(stringResource(R.string.refresh)) { model.refresh() }
                                if (!directory.local && directory.uri.scheme != "upnp") {
                                    ExplorerButton(stringResource(R.string.explorer_connection)) { run(FileAction.CONNECTION) }
                                }
                            }
                        }
                    }
                } else key(directory, grid) {
                    val list = rememberLazyGridState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
                    // Only restore on entry, view change or disappearance. Metadata arriving for
                    // the same path must not pull focus back from the toolbar or the side pane.
                    var restore by remember { mutableStateOf(true) }
                    // The old rows remain visible until FileCore publishes the new order.
                    // Restore by URI once, even if the focused file moved off screen.
                    var displayedSort by remember { mutableStateOf(state.sort) }
                    LaunchedEffect(files, state.sort, state.loading) {
                        val sorted = !state.loading && displayedSort != state.sort
                        if (sorted) displayedSort = state.sort
                        if (sorted || activeKey !in positions || restore) {
                            restore = true
                            lastIndex = index
                            activeKey = active?.key
                            model.anchor = activeKey
                            if (list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
                        }
                    }
                    LazyVerticalGrid(columns = GridCells.Fixed(if (grid) 5 else 1), state = list,
                        modifier = Modifier.fillMaxHeight().fillMaxWidth(if (grid) 1f else .51f)
                            .onBrowserStart(enabled = !grid) {
                                restore = true
                                lastIndex = 0
                                activeKey = files.first().key
                                model.anchor = activeKey
                                list.requestScrollToItem(0)
                            },
                        contentPadding = PaddingValues(vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(if (grid) 12.dp else 3.dp)) {
                        itemsIndexed(files, key = { _, file -> file.key }) { i, file ->
                            var modifier = Modifier.focusProperties {
                                if (!grid && (!selecting || commands.isNotEmpty())) end = primary
                                if (i < (if (grid) 5 else 1)) up = toolbar
                            }
                            if (i == index) modifier = modifier.focusRequester(anchor)
                            ExplorerCell(file, grid, state.selection?.contains(file.key), modifier,
                                onFocus = {
                                    if (!restore || i == index) {
                                        activeKey = file.key
                                        model.anchor = file.key
                                        lastIndex = i
                                    }
                                },
                                open = { open(file) },
                                actions = {
                                    activeKey = file.key
                                    panel = if (selecting) Panel.BATCH else Panel.ITEM
                                })
                            if (i == index && restore) LaunchedEffect(file.key) {
                                if (anchor.requestFocus()) restore = false
                            }
                        }
                    }
                    if (!grid) Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = 8.dp)
                        .onFocusChanged { paneFocused = it.hasFocus }
                        .onBrowserStart { anchor.requestFocus() }.focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selecting) {
                            Text(selectedTitle, color = colors.onBackground, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            val size = selectedFiles.sumOf { it.size.coerceAtLeast(0) }
                            Text(if (selectedFiles.any { it.size < 0 }) stringResource(R.string.explorer_unknown)
                                else Formatter.formatShortFileSize(context, size), color = colors.textSecondary)
                            if (commands.isEmpty() && selectedFiles.isNotEmpty()) {
                                Text(stringResource(R.string.explorer_ineligible), color = colors.textSecondary)
                            }
                            commands.forEachIndexed { i, command ->
                                ExplorerButton(stringResource(command.label), primary.takeIf { i == 0 }) { run(command) }
                            }
                        } else if (active != null) {
                            ExplorerPreview(active, showFallback)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val first = commands.first()
                                ExplorerButton(stringResource(first.label), primary, accent = true) { run(first) }
                                ActionMenuButton(Panel.ITEM)
                            }
                        }
                    }
                }
            }
            val folders = remember(files) { files.count { it.directory } }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (state.loading) stringResource(R.string.loading) else
                    stringResource(R.string.explorer_counts, folders, files.size - folders),
                    color = colors.textSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.explorer_hint), color = colors.textSecondary, fontSize = 13.sp)
            }
        }
    }

    confirm?.let { (action, targets) ->
        val message = when (action) {
            FileAction.DELETE -> stringResource(R.string.explorer_confirm, targets.size, directory.name)
            FileAction.EXCLUDE -> stringResource(R.string.explorer_excluded)
            FileAction.INCLUDE -> stringResource(if (directory.uri.scheme == "upnp")
                R.string.upnp_indexing_warning_message else R.string.add_all_items_to_library)
            else -> stringResource(action.label) + " · " + targets.size
        }
        ExplorerDialog(message, dismiss = { confirm = null }) {
            targets.take(4).forEach { Text(it.name, color = colors.textSecondary, maxLines = 1) }
            ExplorerButton(stringResource(action.label)) {
                confirm = null
                execute(action, targets)
            }
        }
    }
}

@Composable
private fun ExplorerCell(file: BrowserFile, grid: Boolean, checked: Boolean?, modifier: Modifier,
                         onFocus: () -> Unit, open: () -> Unit, actions: () -> Unit) {
    BrowserCell(
        title = if (grid) file.name else file.displayTitle,
        subtitle = remember(file) { file.rowSubtitle() }, size = file.size,
        watched = file.watched, progress = file.card?.progressFraction ?: 0f,
        grid = grid, checked = checked.takeUnless { file.directory }, modifier = modifier,
        onFocus = onFocus, open = open, actions = actions
    ) {
        if (!grid) ExplorerThumbnail(file)
        else {
            val poster = file.card?.posterModel
            if (poster != null) AsyncImage(poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else ExplorerIcon(file, Modifier.align(Alignment.TopCenter).padding(top = 20.dp).size(58.dp))
        }
    }
}

/** Common focus, long-press and selection behavior for FileCore and indexed library rows. */
@Composable
internal fun BrowserCell(
    title: String, subtitle: String, size: Long, watched: Boolean, progress: Float,
    grid: Boolean, checked: Boolean?, modifier: Modifier, onFocus: () -> Unit,
    open: () -> Unit, actions: () -> Unit, artwork: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val background = when {
        focused -> colors.surfaceVariant
        checked == true -> colors.primary.copy(alpha = .24f)
        grid -> colors.surface
        else -> Color.Transparent
    }
    // A folder, a raw file and its enriched replacement all occupy the same list slot.
    Box(modifier.fillMaxWidth().height(if (grid) 140.dp else 52.dp).clip(shape).background(background)
        .then(if (focused) Modifier.border(2.dp, colors.focusBorder, shape) else Modifier)
        .focusProperties { canFocus = true }.onFocusChanged {
            focused = it.isFocused
            if (focused) onFocus()
        }.semantics { if (checked != null) selected = checked }
        .combinedClickable(onClick = open, onLongClick = actions)) {
        if (grid) artwork()
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .then(if (grid) Modifier.background(colors.background.copy(alpha = .85f)) else Modifier)
            .padding(horizontal = if (grid) 12.dp else 8.dp, vertical = if (grid) 7.dp else 0.dp)
            .then(if (grid) Modifier.height(35.dp) else Modifier.fillMaxHeight()), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (checked != null) {
                Text(if (checked) "☑" else "☐", fontSize = 18.sp, color = colors.onSurface)
            }
            if (!grid) Box(content = artwork)
            Column(Modifier.weight(1f)) {
                Text(title,
                    color = colors.onSurface, fontSize = if (grid) 13.sp else 15.sp,
                    fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                    maxLines = if (grid) 2 else 1, lineHeight = 17.sp, overflow = TextOverflow.Ellipsis)
                if (!grid) {
                    if (subtitle.isNotBlank()) Text(subtitle, color = colors.textSecondary,
                        fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (watched) Text("✓", color = colors.primary, fontSize = 16.sp)
            if (!grid && size >= 0) Text(remember(size, context) {
                Formatter.formatShortFileSize(context, size)
            }, color = colors.textSecondary, fontSize = 12.sp)
        }
        // Leave the same clearance for the focus outline before and after focus moves.
        if (progress > 0) Box(Modifier.align(Alignment.BottomStart)
            .padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
            .fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
            .background(colors.progressTrack)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(colors.primary))
        }
    }
}

@Composable
internal fun BrowserToolbar(content: @Composable RowScope.() -> Unit) {
    // The focus scale extends past the button bounds. Leave room inside the scroll clip.
    Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        content = content)
}

/** A held key returning from the preview must not also jump to the first file. */
@Composable
internal fun Modifier.onBrowserStart(enabled: Boolean = true, action: () -> Unit): Modifier {
    if (!enabled) return this
    val start = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionRight else Key.DirectionLeft
    return onPreviewKeyEvent { event ->
        if (event.key != start) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) action()
        true
    }
}

@Composable
internal fun ExplorerButton(
    label: String,
    focus: FocusRequester? = null,
    accent: Boolean = false,
    trailingIcon: Int? = null,
    iconModifier: Modifier = Modifier,
    click: () -> Unit
) {
    val colors = NovaTheme.colors
    TvFocusableCard(Modifier.height(38.dp), focus, {}, click, scale = 1.02f) {
        val foreground = if (accent) colors.onPrimary else colors.onSurface
        Row(Modifier.fillMaxHeight().widthIn(max = 320.dp).background(if (accent) colors.primary else colors.surfaceVariant)
            .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, modifier = Modifier.weight(1f, fill = false), color = foreground,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailingIcon != null) Image(painterResource(trailingIcon), null, iconModifier.size(16.dp),
                colorFilter = ColorFilter.tint(foreground))
        }
    }
}

@Composable
private fun ExplorerDialog(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = NovaTheme.colors
    Dialog(onDismissRequest = dismiss) {
        val cancel = remember { FocusRequester() }
        Column(Modifier.width(360.dp).clip(RoundedCornerShape(16.dp)).background(colors.surface)
            .verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            ExplorerButton(stringResource(android.R.string.cancel), cancel, click = dismiss)
            content()
        }
        LaunchedEffect(Unit) { cancel.requestFocus() }
    }
}
