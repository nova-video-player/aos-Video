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
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.CategoryTile
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.data.NetworkEntry
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.NetworkRootState

@Composable
private fun NetworkEntry.tile(): CategoryTile = when (this) {
    NetworkEntry.Connect -> CategoryTile(HomeDestination.NETWORK, stringResource(R.string.browse_net_server),
        R.drawable.filetype_new_world, tintWithTheme = true)
    NetworkEntry.Rescan -> CategoryTile(HomeDestination.RESCAN, stringResource(R.string.rescan),
        R.drawable.filetype_new_rescan, tintWithTheme = true)
    is NetworkEntry.Saved -> CategoryTile(HomeDestination.NETWORK, shortcut.name.orEmpty(), shortcut.image,
        badge = shortcut.uri.scheme?.uppercase())
    is NetworkEntry.Server -> CategoryTile(HomeDestination.NETWORK, name, R.drawable.filetype_new_server,
        subtitle = detail)
}

private data class NetworkRow(@StringRes val title: Int, val entries: List<NetworkEntry>)

@Composable
internal fun TvNetworkRootScreen(state: NetworkRootState, open: (NetworkEntry) -> Unit) {
    val colors = NovaTheme.colors
    val rows = remember(state) {
        listOf(
            NetworkRow(R.string.indexed_folders, state.folders?.indexed.orEmpty()),
            NetworkRow(R.string.network_shared_folders, state.smb),
            NetworkRow(R.string.network_media_servers, state.upnp),
            NetworkRow(R.string.network_shortcuts, state.folders?.shortcuts.orEmpty())
        ).filter { it.entries.isNotEmpty() }
    }
    // Discovery may add an entire row above the current selection or rename a server.
    // Request focus only on entry or when the focused item is actually gone.
    var focused by rememberSaveable { mutableStateOf<String?>(null) }
    var lastRow by rememberSaveable { mutableIntStateOf(0) }
    var lastColumn by rememberSaveable { mutableIntStateOf(0) }
    var entered by remember { mutableStateOf(false) }
    val current = rows.firstOrNull { row -> row.entries.any { it.key == focused } }
    val target = when {
        state.folders == null -> null
        current != null -> if (entered) null else focused
        else -> {
            val previous = rows.find { it.title == lastRow }
            previous?.entries?.let { it[lastColumn.coerceAtMost(it.lastIndex)].key }
                ?: rows.firstOrNull()?.entries?.firstOrNull()?.key
        }
    }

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
                val list = rememberLazyListState()
                val focus = remember { FocusRequester() }
                val reveal = remember { BringIntoViewRequester() }
                val index = row.entries.indexOfFirst { it.key == target }
                LaunchedEffect(index) {
                    if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        list.scrollToItem(index)
                    }
                }
                // A newly discovered row can push a still-focused card below the viewport.
                // Reveal its row after layout without requesting focus a second time.
                if (current == row) {
                    LaunchedEffect(rows.indexOf(row)) {
                        withFrameNanos { }
                        reveal.bringIntoView()
                    }
                }
                Column(Modifier.bringIntoViewRequester(reveal)) {
                    Row(Modifier.padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(row.title), color = colors.onBackground,
                            fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        val count = row.entries.count { it is NetworkEntry.Server || it is NetworkEntry.Saved }
                        if (count > 0) Text(count.toString(), color = colors.textSecondary, fontSize = 15.sp)
                    }
                    LazyRow(state = list, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(row.entries, key = { _, entry -> entry.key }) { i, entry ->
                            TvCategoryCard(entry.tile(), focus.takeIf { entry.key == (target ?: focused) },
                                onFocus = {
                                    // Android TV may briefly focus the first card when a
                                    // server disappears. Let the pending restoration win.
                                    if (target == null || target == entry.key) {
                                        focused = entry.key
                                        lastRow = row.title
                                        lastColumn = i
                                        entered = true
                                    }
                                }, onClick = { open(entry) })
                            if (i == index) LaunchedEffect(entry.key) { focus.requestFocus() }
                        }
                    }
                }
            }
            if (state.folders != null && state.smb.isEmpty() && state.upnp.isEmpty()) {
                Text(stringResource(R.string.tv_network_no_servers), color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 28.dp), fontSize = 15.sp)
            }
        }
    }
}
