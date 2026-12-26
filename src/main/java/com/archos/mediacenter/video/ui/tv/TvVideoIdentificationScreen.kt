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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.VideoMatch
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.IdentificationState

@Composable
internal fun TvVideoIdentificationScreen(
    state: IdentificationState, find: (String) -> Unit, save: (VideoMatch) -> Unit
) {
    val colors = NovaTheme.colors
    val edit = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    // Append a late NFO so results do not shift under a user's focus.
    val matches = remember(state.matches, state.sidecar) { state.matches + listOfNotNull(state.sidecar) }
    BackHandler(enabled = state.saving) {}
    Column(Modifier.fillMaxSize().background(colors.background).padding(horizontal = 32.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.leanback_scrap), color = colors.onBackground, fontSize = 25.sp,
            fontWeight = FontWeight.Bold)
        Text(state.file, color = colors.textSecondary, maxLines = 2,
            overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
        ExplorerButton(state.query.ifBlank { stringResource(R.string.search_title) }, edit,
            trailingIcon = R.drawable.android29_ic_menu_search_mtrl_alpha) {
            if (!state.saving && state.file.isNotEmpty()) editing = true
        }
        Text(stringResource(R.string.no_results_found_show_helper), color = colors.textSecondary, fontSize = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.saving) {
                CircularProgressIndicator(Modifier.size(18.dp), color = colors.primary, strokeWidth = 2.dp)
            }
            Text(stringResource(when {
                state.saving -> R.string.scrap_get_title
                state.error != null -> state.error
                state.searching -> R.string.loading
                matches.isEmpty() -> R.string.no_results_found
                else -> R.string.leanback_scrap_choose_the_description
            }), fontWeight = FontWeight.SemiBold, color = colors.onBackground, fontSize = 17.sp)
        }
        if (matches.isNotEmpty()) key(state.query) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(5.dp)) {
                // An NFO can be selected before the online results arrive.
                itemsIndexed(matches, key = { index, match -> if (match === state.sidecar) -1 else index }) { _, match ->
                    val focus = remember { FocusRequester() }
                    val selected = !state.saved && state.savingMatch === match
                    // A fast D-pad move may have arrived before the save state was rendered.
                    LaunchedEffect(selected) {
                        if (selected) {
                            focus.requestFocus()
                            focus.captureFocus()
                        } else {
                            focus.freeFocus()
                        }
                    }
                    TvFocusableCard(Modifier.width(151.dp), focus, {}, {
                        if (!state.saving) save(match)
                    }, scale = 1.02f) {
                        Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(10.dp))
                            .padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AsyncImage(match.poster, null, Modifier.fillMaxWidth().height(169.dp)
                                .background(colors.surfaceVariant), contentScale = ContentScale.Fit)
                            Text(match.title, fontWeight = FontWeight.Bold, color = colors.onSurface,
                                fontSize = 14.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(match.subtitle, color = colors.textSecondary, fontSize = 13.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { edit.requestFocus() }
    if (editing) VideoSearchDialog(stringResource(R.string.leanback_video_info_custom_search_file_hint),
        state.query, { editing = false }) { editing = false; find(it) }
}
