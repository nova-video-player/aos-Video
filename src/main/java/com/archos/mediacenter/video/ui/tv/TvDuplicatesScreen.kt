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
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.viewmodel.CleanupReview
import com.archos.mediacenter.video.ui.data.DuplicateGroup
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.DuplicatesState
import com.archos.mediacenter.video.ui.viewmodel.DuplicatesViewModel
import kotlinx.coroutines.delay

@Composable
internal fun TvDuplicatesScreen(
    state: DuplicatesState, model: DuplicatesViewModel, retry: () -> Unit, details: (Long) -> Unit,
    delete: (CleanupReview) -> Unit
) {
    val colors = NovaTheme.colors
    val groups = state.groups
    val toolbar = remember { FocusRequester() }
    var episodes by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val rows = remember(groups, episodes) { groups.filter { episodes == null || it.episode == episodes } }
    val extra = remember(rows) { rows.sumOf { it.files.size - 1 } }
    Column(Modifier.fillMaxSize().background(colors.background).padding(horizontal = 28.dp, vertical = 14.dp)) {
        Row(Modifier.height(36.dp).fillMaxWidth(.8f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Image(painterResource(R.drawable.leanback_title), null, Modifier.width(136.dp),
                colorFilter = ColorFilter.tint(colors.onBackground))
            val title = stringResource(R.string.duplicates_title)
            Text(if (groups.isEmpty()) title else "$title (${rows.size})",
                color = colors.onBackground, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (extra > 0) Text(pluralStringResource(R.plurals.duplicates_extra, extra, extra),
                color = colors.textSecondary, fontSize = 15.sp)
        }
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.failed) {
                    ExplorerButton(stringResource(R.string.refresh), toolbar, click = retry)
                    LaunchedEffect(Unit) { toolbar.requestFocus() }
                } else Text(stringResource(if (state.loading) R.string.loading else R.string.duplicates_empty),
                    color = colors.onBackground, fontSize = 19.sp)
            }
            return@Column
        }
        if (rows.isEmpty()) {
            LaunchedEffect(Unit) { episodes = null }
            return@Column
        }
        val shows = remember(groups) { groups.count { it.episode } }
        BrowserToolbar {
            @Composable
            fun Filter(label: Int, type: Boolean?, count: Int) {
                if (count > 0) ExplorerButton("${stringResource(label)} ($count)",
                    toolbar.takeIf { type == episodes }, accent = type == episodes) {
                    if (episodes != type) {
                        episodes = type
                        model.groupKey = null
                        model.index = 0
                        model.fileId = null
                    }
                }
            }
            Filter(R.string.all_videos, null, groups.size)
            Filter(R.string.movies, false, groups.size - shows)
            Filter(R.string.duplicates_episodes, true, shows)
            RetentionButton(model)
        }
        key(rows, episodes) {
            Row(Modifier.fillMaxWidth().weight(1f).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                DuplicateComparison(rows, state.revision, model, toolbar, details, delete)
            }
        }
        Text(stringResource(R.string.duplicates_hint), color = colors.textSecondary, fontSize = 14.sp)
    }
}

@Composable
private fun RowScope.DuplicateComparison(
    rows: List<DuplicateGroup>, revision: Long, model: DuplicatesViewModel, toolbar: FocusRequester,
    details: (Long) -> Unit, delete: (CleanupReview) -> Unit
) {
    val colors = NovaTheme.colors
    val titleFocus = remember { FocusRequester() }
    val fileFocus = remember { FocusRequester() }
    var index by remember {
        val saved = rows.indexOfFirst { it.key == model.groupKey }
        mutableIntStateOf(if (saved >= 0) saved else model.index.coerceIn(rows.indices))
    }
    val group = rows[index]
    val reviews by model.reviews.collectAsStateWithLifecycle()
    val review = reviews[group.key]?.takeIf { it.group == group }
    val ready = review?.ready == true
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(group, revision, ready, lifecycle) {
        if (!ready) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(400)
            model.analyze(group, revision)
        }
    }
    val list = rememberLazyListState(index)
    var comparing by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(true) }
    fun returnToTitle() {
        model.fileId = null
        titleFocus.requestFocus()
    }
    BackHandler(enabled = comparing) { returnToTitle() }
    LazyColumn(Modifier.fillMaxHeight().weight(.38f).onBrowserStart {
        model.fileId = null
        index = 0
        restoring = true
        list.requestScrollToItem(0)
    }, state = list, contentPadding = PaddingValues(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
            val item = row.item
            TvFocusableCard(Modifier.fillMaxWidth().height(64.dp).focusProperties {
                end = fileFocus
                if (i == 0) up = toolbar
            }, titleFocus.takeIf { index == i }, onFocus = {
                if (!restoring || i == index) {
                    index = i
                    model.index = i
                    model.groupKey = row.key
                    model.fileId = null
                }
            }, onClick = { fileFocus.requestFocus() }, scale = 1f) {
                Row(Modifier.fillMaxSize().background(if (i == index) colors.surfaceVariant else colors.surface)
                    .padding(6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AsyncImage(item.posterModel, null, Modifier.width(36.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp)).background(colors.surfaceVariant),
                        placeholder = painterResource(R.drawable.ic_duplicate_videos),
                        error = painterResource(R.drawable.ic_duplicate_videos), contentScale = ContentScale.Fit)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (item.subtitle.isNotEmpty()) Text(item.subtitle, color = colors.textSecondary,
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(Modifier.padding(end = 4.dp), horizontalAlignment = Alignment.End) {
                        Text("×${row.files.size}", color = colors.onSurface, fontWeight = FontWeight.Bold,
                            fontSize = 15.sp)
                        reviews[row.key]?.takeIf { it.ready }?.let { CleanupSummary(it) }
                    }
                }
            }
            if (restoring && index == i) LaunchedEffect(row.key) {
                if (row.files.none { it.id == model.fileId }) {
                    if (titleFocus.requestFocus()) restoring = false
                }
            }
        }
    }
    key(group.key) {
        val initialFile = remember { group.files.indexOfFirst { it.id == model.fileId } }
        var copy by remember { mutableIntStateOf(initialFile.coerceAtLeast(0)) }
        val versions = rememberLazyListState(copy)
        var confirmation by remember { mutableStateOf<CleanupReview?>(null) }
        Column(Modifier.fillMaxHeight().weight(.62f).padding(vertical = 5.dp)
            .background(colors.surface, RoundedCornerShape(14.dp)).padding(12.dp)
            .onFocusChanged { comparing = it.hasFocus }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            CleanupHeader(group, review)
            LazyColumn(Modifier.fillMaxWidth().weight(1f).onBrowserStart { returnToTitle() },
                state = versions, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(group.files, key = { _, file -> file.id }) { i, file ->
                    CleanupCopyCard(file, review, fileFocus.takeIf { i == copy }, onFocus = {
                        copy = i
                        model.fileId = file.id
                    }, toggle = { model.toggle(it, file.id) }, details = { details(file.id) })
                    if (restoring && i == initialFile) LaunchedEffect(file.id) {
                        if (fileFocus.requestFocus()) restoring = false
                    }
                }
            }
            if (review != null && review.ready) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.onBrowserStart { returnToTitle() }) {
                        ExplorerButton(stringResource(R.string.cleanup_retry)) {
                            fileFocus.requestFocus()
                            model.retry(review)
                        }
                    }
                    if (review.canDelete) CleanupDeleteButton(review) { confirmation = review }
                }
                if (review.deleting || confirmation === review) {
                    TvDuplicateCleanup(review, dismiss = { confirmation = null }, delete = delete)
                }
            }
        }
    }
}
