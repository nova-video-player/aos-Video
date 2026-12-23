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

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.tv.material3.Text
import com.archos.filecorelibrary.NetworkHost
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.data.NetworkEntry
import com.archos.mediacenter.video.ui.data.NetworkFolders
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.NetworkRootState

@Composable
private fun NetworkEntry.tile(): CategoryTile = when (this) {
    is NetworkEntry.Saved -> {
        val status = stringResource(if (indexed) R.string.tv_network_indexed else R.string.tv_network_shortcut)
        val uri = shortcut.uri
        CategoryTile(HomeDestination.NETWORK, shortcut.name.orEmpty(), shortcut.image,
            subtitle = listOfNotNull(status, NetworkHost.uriHost(uri)).joinToString(" · "),
            badge = uri.scheme?.uppercase())
    }
    is NetworkEntry.Server -> {
        val smb = uri.scheme.equals("smb", ignoreCase = true)
        val host = if (smb) NetworkHost.uriHost(address.toUri()) else null
        CategoryTile(HomeDestination.NETWORK, name, R.drawable.filetype_new_server,
            subtitle = host?.takeUnless { it == name } ?: detail,
            badge = if (smb) "SMB" else "UPnP")
    }
    else -> error("Actions use the dashboard controls")
}

/** The rescan entry opens a menu. Show its current settings before the user presses OK. */
@Composable
private fun NetworkAction(
    action: NetworkEntry,
    folders: NetworkFolders,
    modifier: Modifier,
    focus: FocusRequester?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    val scan = action == NetworkEntry.Rescan
    val summary = if (scan) {
        stringResource(R.string.tv_network_rescan_summary,
            if (folders.indexed.isEmpty()) "0" else "${folders.indexed.count { it.rescan }}/${folders.indexed.size}",
            folders.schedule ?: stringResource(R.string.scheduled_rescan_period_no),
            stringResource(if (folders.scanAtStartup) R.string.yes else R.string.no))
    } else stringResource(R.string.tv_network_manual)
    TvFocusableCard(modifier, focus, onFocus, onClick, scale = 1.015f) {
        Row(Modifier.fillMaxWidth().background(colors.surfaceVariant).heightIn(min = 76.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(if (scan) R.drawable.filetype_new_rescan else R.drawable.filetype_new_world),
                contentDescription = null, colorFilter = ColorFilter.tint(colors.primary), modifier = Modifier.size(32.dp)
                    .then(if (scan) Modifier.rescanIcon() else Modifier))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (scan) R.string.tv_network_rescan_settings else R.string.tv_network_connect),
                    color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(summary, color = colors.textSecondary, fontSize = 13.sp)
            }
            Image(painterResource(R.drawable.ic_subtitle_chevron), contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurface), modifier = Modifier.size(20.dp))
        }
    }
}

private data class NetworkRow(@StringRes val title: Int?, val entries: List<NetworkEntry>)

@Composable
internal fun TvNetworkRootScreen(state: NetworkRootState, open: (NetworkEntry) -> Unit) {
    val colors = NovaTheme.colors
    val folders = state.folders ?: return
    val rows = remember(state) {
        listOf(
            NetworkRow(R.string.tv_network_folders, folders.indexed + folders.shortcuts),
            NetworkRow(null, listOf(NetworkEntry.Rescan, NetworkEntry.Connect)),
            NetworkRow(R.string.tv_network_servers, state.smb + state.upnp)
        ).filter { it.entries.isNotEmpty() }
    }
    // A folder refresh can insert a row, and discovery can rename or remove servers.
    // Request focus only on entry or when the focused item is actually gone.
    var focused by rememberSaveable { mutableStateOf<String?>(null) }
    var lastRow by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastColumn by rememberSaveable { mutableIntStateOf(0) }
    var entered by remember { mutableStateOf(false) }
    val current = rows.firstOrNull { row -> row.entries.any { it.key == focused } }
    val target = when {
        focused == null -> rows.first().takeIf { it.title != null }?.entries?.first()?.key ?: NetworkEntry.Connect.key
        current != null -> if (entered) null else focused
        else -> {
            val previous = rows.find { it.title == lastRow }
            previous?.entries?.let { it[lastColumn.coerceAtMost(it.lastIndex)].key }
                ?: NetworkEntry.Connect.key
        }
    }

    // Unchanged lazy items may still have the previous frame's focus callback when
    // Android moves focus after removal. Always check the latest restoration target.
    val pending by rememberUpdatedState(target)
    Column(Modifier.fillMaxSize().background(colors.background)) {
        Row(Modifier.padding(start = 28.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Image(painterResource(R.drawable.leanback_title), contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurface), modifier = Modifier.width(178.dp).height(54.dp))
            Text(stringResource(R.string.network_storage), color = colors.onBackground,
                fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (row in rows) key(row.title) {
                val focus = remember { FocusRequester() }
                val index = row.entries.indexOfFirst { it.key == target }
                fun select(i: Int, entry: NetworkEntry) {
                    // Android TV may briefly move to the first card when a server vanishes.
                    if (pending == null || pending == entry.key) {
                        focused = entry.key
                        lastRow = row.title
                        lastColumn = i
                        entered = true
                    }
                }
                if (row.title == null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.entries.forEachIndexed { i, action ->
                            NetworkAction(action, folders, Modifier.weight(if (action == NetworkEntry.Rescan) 1.7f else 1f),
                                focus.takeIf { action.key == (target ?: focused) },
                                onFocus = { select(i, action) }, onClick = { open(action) })
                        }
                    }
                    if (index >= 0) LaunchedEffect(index) { focus.requestFocus() }
                } else {
                    NetworkShelf(row.title, row.entries, index, focus,
                        rows.indexOf(row).takeIf { current == row }, ::select, open)
                }
            }
            if (state.smb.isEmpty() && state.upnp.isEmpty()) {
                Text(stringResource(R.string.tv_network_no_servers), color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 28.dp), fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun NetworkShelf(
    @StringRes title: Int,
    entries: List<NetworkEntry>,
    index: Int,
    focus: FocusRequester,
    focusedRow: Int?,
    select: (Int, NetworkEntry) -> Unit,
    open: (NetworkEntry) -> Unit
) {
    val colors = NovaTheme.colors
    val list = rememberLazyListState()
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(index) {
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            list.scrollToItem(index)
        }
    }
    // Newly indexed folders can push the focused server below the viewport.
    // Reveal its row after layout without requesting focus a second time.
    if (focusedRow != null) {
        LaunchedEffect(focusedRow) {
            withFrameNanos { }
            reveal.bringIntoView()
        }
    }
    Column(Modifier.bringIntoViewRequester(reveal)) {
        Row(Modifier.padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(title), color = colors.onBackground,
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(entries.size.toString(), color = colors.textSecondary, fontSize = 15.sp)
        }
        val anchor by remember(index, list) {
            derivedStateOf { if (index >= 0) index else list.firstVisibleItemIndex }
        }
        // Spatial focus search from a wide control otherwise skips the first few cards.
        LazyRow(state = list, modifier = Modifier.focusRestorer(focus),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(entries, key = { _, entry -> entry.key }) { i, entry ->
                TvCategoryCard(entry.tile(), focus.takeIf { i == anchor },
                    onFocus = { select(i, entry) }, onClick = { open(entry) })
                if (i == index) LaunchedEffect(entry.key) { focus.requestFocus() }
            }
        }
    }
}
