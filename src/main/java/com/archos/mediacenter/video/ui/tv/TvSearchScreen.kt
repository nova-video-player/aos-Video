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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.PosterArtwork
import com.archos.mediacenter.video.ui.data.SearchKind
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.LibrarySearchState
import kotlinx.coroutines.delay

private val SearchKind.label get() = when (this) {
    SearchKind.ALL -> R.string.library_search_all
    SearchKind.MOVIES -> R.string.movies
    SearchKind.SHOWS -> R.string.all_tv_shows
    SearchKind.SAGAS -> R.string.movie_collections
    SearchKind.EPISODES -> R.string.duplicates_episodes
    SearchKind.FILES -> R.string.library_search_files
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvSearchScreen(
    state: LibrarySearchState, recentVideos: List<HomeVideoItem>, history: List<String>,
    edit: (String) -> Unit, submit: (String) -> Unit, forget: (String?) -> Unit,
    speak: () -> Unit, open: (HomeVideoItem) -> Unit
) {
    val colors = NovaTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val above = remember { FocusRequester() }
    val blank = state.query.isBlank()
    val sections = state.results.sections
    var category by rememberSaveable(state.query) { mutableStateOf(SearchKind.ALL) }
    val active = category.takeIf { it in sections } ?: SearchKind.ALL
    val items = if (blank) recentVideos else sections[active].orEmpty()
    val hasHistory = blank && history.isNotEmpty()
    val hasTabs = !blank && sections.isNotEmpty()
    var inField by remember { mutableStateOf(false) }
    val typing = WindowInsets.isImeVisible && inField
    var inGrid by rememberSaveable { mutableStateOf(false) }
    var enterFirst by remember { mutableStateOf(false) }
    var selected by rememberSaveable(state.query, active) { mutableIntStateOf(0) }
    var selectedId by rememberSaveable(state.query, active) { mutableStateOf<Long?>(null) }
    val target = libraryGridTarget(items, selectedId, selected) { it.gridId }
    val preview = items.getOrNull(target)
    var hero by remember { mutableStateOf(preview) }
    LaunchedEffect(preview) {
        if (hero != null && preview != null && inGrid) delay(110)
        hero = preview
    }
    fun returnToField() {
        inGrid = false
        enterFirst = false
        field.requestFocus()
    }
    fun descend() {
        keyboard?.hide()
        when {
            hasTabs || hasHistory -> above.requestFocus()
            items.isNotEmpty() -> enterFirst = true
        }
    }
    LaunchedEffect(Unit) {
        if (!inGrid || items.isEmpty()) returnToField()
    }
    BackHandler(enabled = !inField) { returnToField() }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        TvHeroBackdropLayer(hero?.backdropModel, Modifier.fillMaxSize(), isLibraryGrid = true, fullScreen = true)
        Column(Modifier.fillMaxSize()) {
            SearchBar(state.query, field, onFocus = {
                inField = it
                if (it) {
                    inGrid = false
                    enterFirst = false
                }
            }, edit = edit, down = ::descend, speak = speak, submit = {
                keyboard?.hide()
                submit(state.query)
                if (hasTabs) above.requestFocus()
            })
            if (hasTabs || hasHistory) {
                Row(Modifier.fillMaxWidth().height(50.dp).horizontalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp).onPreviewKeyEvent { event ->
                        when (event.key) {
                            Key.DirectionUp -> {
                                if (event.type == KeyEventType.KeyDown) returnToField()
                                true
                            }
                            Key.DirectionDown -> {
                                if (event.type == KeyEventType.KeyDown && items.isNotEmpty()) enterFirst = true
                                true
                            }
                            else -> false
                        }
                    }, horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (hasTabs) {
                        for (kind in SearchKind.entries) {
                            val count = sections[kind]?.size ?: continue
                            SearchChip("${stringResource(kind.label)} ($count)", above.takeIf { kind == active },
                                active = kind == active, onFocus = {
                                    inGrid = false
                                    category = kind
                                }, click = { enterFirst = true })
                        }
                    } else {
                        Text(stringResource(R.string.library_search_recent), color = colors.onBackground,
                            fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        history.forEachIndexed { index, text ->
                            SearchChip(text, above.takeIf { index == 0 }, onFocus = { inGrid = false },
                                click = { returnToField(); submit(text) },
                                remove = { returnToField(); forget(text) })
                        }
                        ExplorerButton(stringResource(R.string.library_search_clear_history)) {
                            returnToField()
                            forget(null)
                        }
                    }
                }
            }
            if (typing && items.isNotEmpty()) {
                if (blank && !hasHistory) {
                    Text(stringResource(R.string.recently_added), Modifier.padding(start = 28.dp, top = 14.dp, bottom = 10.dp),
                        fontSize = 17.sp, color = colors.onBackground, fontWeight = FontWeight.Bold)
                }
                LiveMatches(items, state.loading)
                if (hasHistory) Text(stringResource(R.string.library_search_remove),
                    Modifier.padding(start = 28.dp, top = 8.dp), color = colors.textSecondary, fontSize = 13.sp)
            } else if (items.isNotEmpty()) {
                TvHeroHeader(hero ?: preview, compact = true, height = if (hasHistory) 122.dp else 148.dp)
                if (blank) {
                    Text(stringResource(R.string.recently_added), color = colors.onBackground,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 28.dp, bottom = 5.dp))
                }
                key(active) {
                    TvNativePosterGrid(items, restoreIndex = when {
                        enterFirst -> 0
                        inGrid -> target
                        else -> null
                    }, above = if (hasTabs || hasHistory) above else field, rail = null,
                        onScroll = {}, onFocus = { index, item ->
                            selected = index
                            selectedId = item.gridId
                            enterFirst = false
                            inGrid = true
                        }, onClick = { _, item -> if (!state.loading) open(item) }, enterFirst = enterFirst,
                        modifier = Modifier.weight(1f).fillMaxWidth())
                }
            } else {
                Column(Modifier.fillMaxWidth().fillMaxHeight(if (typing) .39f else 1f).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                    when {
                        state.loading -> CircularProgressIndicator(color = colors.primary)
                        state.failed -> ExplorerButton(stringResource(R.string.refresh)) { submit(state.query) }
                        else -> {
                            if (!blank) Text(stringResource(R.string.no_results_found),
                                color = colors.onBackground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.library_search_empty), color = colors.textSecondary, fontSize = 17.sp)
                        }
                    }
                }
            }
        }
    }
}

// A floating TV IME can report zero bottom inset while covering the lower half of
// the display. Keep the leading matches above it without moving focus out of the editor.
@Composable
private fun LiveMatches(items: List<HomeVideoItem>, loading: Boolean) {
    val colors = NovaTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp)
        .alpha(if (loading) .62f else 1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.take(4).forEach { item ->
            Row(Modifier.weight(1f).height(126.dp)
                .background(colors.surface.copy(alpha = .88f), RoundedCornerShape(10.dp)).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.posterModel != null) {
                    PosterArtwork(item, Modifier.width(73.dp).fillMaxHeight(), clipCorners = true)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = colors.onSurface, fontSize = 16.sp, lineHeight = 18.sp)
                    if (item.subtitle.isNotBlank()) Text(item.subtitle, color = colors.textSecondary,
                        fontSize = 13.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val badge = when {
                        item.isTvShow -> stringResource(R.string.all_tv_shows)
                        item.isCollection -> stringResource(R.string.movie_collections)
                        else -> item.resolutionBadge
                    }
                    if (badge != null) BrowserBadges(listOf(badge))
                }
            }
        }
        if (items.size < 4) Spacer(Modifier.weight((4 - items.size).toFloat()))
    }
}

@Composable
private fun SearchChip(
    label: String, focus: FocusRequester?, active: Boolean = false, onFocus: () -> Unit,
    click: () -> Unit, remove: (() -> Unit)? = null
) {
    val colors = NovaTheme.colors
    TvFocusableCard(Modifier.height(36.dp), focus, onFocus, click, scale = 1f, onLongClick = remove) {
        Box(Modifier.fillMaxHeight().widthIn(max = 240.dp)
            .background(if (active) colors.primary else colors.surfaceVariant)
            .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(label, color = if (active) colors.onPrimary else colors.onSurface,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SearchBar(
    text: String, field: FocusRequester, onFocus: (Boolean) -> Unit, edit: (String) -> Unit,
    down: () -> Unit, speak: () -> Unit, submit: () -> Unit
) {
    val colors = NovaTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val mic = remember { FocusRequester() }
    val end = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionLeft else Key.DirectionRight
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 108.dp, top = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        TvNovaWordmark()
        Spacer(Modifier.width(6.dp))
        BasicTextField(text, { edit(it) }, singleLine = true,
            modifier = Modifier.weight(1f).height(44.dp).background(colors.surfaceVariant, shape)
                .then(if (focused) Modifier.border(2.dp, colors.focusBorder, shape) else Modifier)
                .focusRequester(field).onFocusChanged {
                    focused = it.isFocused
                    onFocus(it.isFocused)
                }.onPreviewKeyEvent { event ->
                    when (event.key) {
                        Key.DirectionDown -> {
                            if (event.type == KeyEventType.KeyDown) down()
                            true
                        }
                        end -> {
                            if (event.type == KeyEventType.KeyDown) mic.requestFocus()
                            true
                        }
                        Key.DirectionCenter -> {
                            if (event.type == KeyEventType.KeyUp) keyboard?.show()
                            true
                        }
                        else -> false
                    }
                }, textStyle = TextStyle(color = colors.onSurface, fontSize = 18.sp),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = false),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            decorationBox = { input ->
                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(painterResource(R.drawable.android29_ic_menu_search_mtrl_alpha), null,
                        Modifier.size(22.dp), colorFilter = ColorFilter.tint(colors.onSurface))
                    Box(Modifier.weight(1f)) {
                        if (text.isEmpty()) Text(stringResource(R.string.library_search_hint), fontSize = 17.sp,
                            color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        input()
                    }
                }
            })
        @Composable
        fun Action(icon: Int, label: Int, focus: FocusRequester?, click: () -> Unit) {
            TvFocusableCard(Modifier.size(44.dp), focus, {}, click, scale = 1f) {
                Box(Modifier.fillMaxSize().background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                    Image(painterResource(icon), stringResource(label), Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(colors.onSurface))
                }
            }
        }
        Action(R.drawable.ic_search_mic, R.string.library_search_voice, mic) {
            keyboard?.hide()
            speak()
        }
        if (text.isNotEmpty()) Action(R.drawable.ic_search_clear, R.string.library_search_clear, null) {
            field.requestFocus()
            edit("")
        }
    }
}
