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

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.NovaTheme

internal val COLLAPSED_RAIL_WIDTH = 64.dp
internal val EXPANDED_RAIL_WIDTH = 244.dp

internal enum class TvHomeSection {
    WATCHING,
    LAST_ADDED,
    LAST_PLAYED,
    MOVIES,
    TV_SHOWS,
    ANIMES,
    FILES,
    TOOLS
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvSidebarRail(
    isExpanded: Boolean,
    watchingLabel: String?,
    lastAddedLabel: String?,
    lastPlayedLabel: String?,
    showAnimes: Boolean,
    activeSection: TvHomeSection,
    railFocusRequesters: Map<TvHomeSection, FocusRequester>,
    rowFocusRequesters: Map<TvHomeSection, FocusRequester>,
    onRailFocusChanged: (Boolean) -> Unit,
    onSectionFocused: (TvHomeSection) -> Unit,
    onSectionClicked: (TvHomeSection) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val labelAlphaState = animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "railLabelAlpha"
    )

    Column(
        modifier = modifier
            .width(if (isExpanded) EXPANDED_RAIL_WIDTH else COLLAPSED_RAIL_WIDTH)
            .fillMaxHeight()
            .background(NovaTheme.colors.surface.copy(alpha = if (isExpanded) 0.96f else 0.88f))
            .onFocusChanged { onRailFocusChanged(it.hasFocus) }
            .verticalScroll(rememberScrollState())
            .padding(
                start = 8.dp,
                end = 8.dp,
                top = 66.dp,
                bottom = 14.dp
            ),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        TvRailItem(
            iconRes = R.drawable.android29_ic_menu_search_mtrl_alpha,
            label = stringResource(R.string.search_title),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = false,
            focusRequester = null,
            rightFocusRequester = rowFocusRequesters[activeSection],
            onEnterRow = { onSectionClicked(activeSection) },
            onFocused = null,
            onClick = onSearch
        )

        Spacer(modifier = Modifier.height(6.dp))

        watchingLabel?.let { label ->
            TvRailItem(
                iconRes = R.drawable.button_icon_play,
                label = label,
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.WATCHING,
                focusRequester = railFocusRequesters[TvHomeSection.WATCHING],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.WATCHING],
                onFocused = { onSectionFocused(TvHomeSection.WATCHING) },
                onClick = { onSectionClicked(TvHomeSection.WATCHING) }
            )
        }
        lastAddedLabel?.let { label ->
            TvRailItem(
                iconRes = R.drawable.filetype_new_video,
                label = label,
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.LAST_ADDED,
                focusRequester = railFocusRequesters[TvHomeSection.LAST_ADDED],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.LAST_ADDED],
                onFocused = { onSectionFocused(TvHomeSection.LAST_ADDED) },
                onClick = { onSectionClicked(TvHomeSection.LAST_ADDED) }
            )
        }
        lastPlayedLabel?.let { label ->
            TvRailItem(
                iconRes = R.drawable.category_video_played,
                label = label,
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.LAST_PLAYED,
                focusRequester = railFocusRequesters[TvHomeSection.LAST_PLAYED],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.LAST_PLAYED],
                onFocused = { onSectionFocused(TvHomeSection.LAST_PLAYED) },
                onClick = { onSectionClicked(TvHomeSection.LAST_PLAYED) }
            )
        }
        TvRailItem(
            iconRes = R.drawable.category_video_movie,
            label = stringResource(R.string.movies),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.MOVIES,
            focusRequester = railFocusRequesters[TvHomeSection.MOVIES],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.MOVIES],
            onFocused = { onSectionFocused(TvHomeSection.MOVIES) },
            onClick = { onSectionClicked(TvHomeSection.MOVIES) }
        )
        TvRailItem(
            iconRes = R.drawable.category_video_tvshow,
            label = stringResource(R.string.all_tv_shows),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.TV_SHOWS,
            focusRequester = railFocusRequesters[TvHomeSection.TV_SHOWS],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.TV_SHOWS],
            onFocused = { onSectionFocused(TvHomeSection.TV_SHOWS) },
            onClick = { onSectionClicked(TvHomeSection.TV_SHOWS) }
        )
        if (showAnimes) {
            TvRailItem(
                iconRes = R.drawable.ic_nav_animation,
                label = stringResource(R.string.animes),
                isExpanded = isExpanded,
                labelAlphaState = labelAlphaState,
                isSelected = activeSection == TvHomeSection.ANIMES,
                focusRequester = railFocusRequesters[TvHomeSection.ANIMES],
                rightFocusRequester = rowFocusRequesters[TvHomeSection.ANIMES],
                onFocused = { onSectionFocused(TvHomeSection.ANIMES) },
                onClick = { onSectionClicked(TvHomeSection.ANIMES) }
            )
        }
        TvRailItem(
            iconRes = R.drawable.filetype_new_server,
            label = stringResource(R.string.leanback_browsing),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.FILES,
            focusRequester = railFocusRequesters[TvHomeSection.FILES],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.FILES],
            onFocused = { onSectionFocused(TvHomeSection.FILES) },
            onClick = { onSectionClicked(TvHomeSection.FILES) }
        )
        TvRailItem(
            iconRes = R.drawable.ic_cog_outline,
            label = stringResource(R.string.preferences),
            isExpanded = isExpanded,
            labelAlphaState = labelAlphaState,
            isSelected = activeSection == TvHomeSection.TOOLS,
            focusRequester = railFocusRequesters[TvHomeSection.TOOLS],
            rightFocusRequester = rowFocusRequesters[TvHomeSection.TOOLS],
            onFocused = { onSectionFocused(TvHomeSection.TOOLS) },
            onClick = { onSectionClicked(TvHomeSection.TOOLS) }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvRailItem(
    iconRes: Int,
    label: String,
    isExpanded: Boolean,
    labelAlphaState: State<Float>,
    isSelected: Boolean,
    focusRequester: FocusRequester?,
    rightFocusRequester: FocusRequester?,
    onEnterRow: (() -> Unit)? = null,
    onFocused: (() -> Unit)?,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    var itemModifier: Modifier = Modifier.fillMaxWidth()
    if (focusRequester != null) {
        itemModifier = itemModifier.focusRequester(focusRequester)
    }
    if (rightFocusRequester != null) {
        val enterAction = onEnterRow ?: onClick
        itemModifier = itemModifier
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                    enterAction()
                    true
                } else {
                    false
                }
            }
            .focusProperties { right = rightFocusRequester }
    }
    if (onFocused != null) {
        itemModifier = itemModifier.onFocusChanged { state ->
            if (state.isFocused) onFocused()
        }
    }
    val iconTint = if (isSelected) colors.onBackground else colors.onSurface.copy(alpha = 0.78f)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) {
                colors.secondary.copy(alpha = 0.28f)
            } else {
                Color.Transparent
            },
            contentColor = iconTint,
            focusedContainerColor = colors.secondary,
            focusedContentColor = colors.onSecondary
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        modifier = itemModifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isSelected) colors.primary else Color.Transparent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = Modifier.size(20.dp)
            )
            if (isExpanded) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer { alpha = labelAlphaState.value }
                )
            }
        }
    }
}
