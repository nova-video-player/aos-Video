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

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Scale
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.buildStyledCastText
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.theme.NovaTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberDetailsBringIntoViewSpec(margin: Dp = 28.dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density, margin) {
        val marginPx = with(density) { margin.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val trailingEdge = offset + size
                if (offset >= 0f && trailingEdge <= containerSize - marginPx) {
                    return 0f
                }
                if (offset < marginPx) {
                    return offset - marginPx
                }
                if (trailingEdge > containerSize - marginPx) {
                    return (trailingEdge - (containerSize - marginPx))
                        .coerceAtMost(offset - marginPx)
                }
                return 0f
            }
        }
    }
}

@Composable
internal fun TvDetailsBackdropLayer(backdropModel: Any?) {
    val context = LocalContext.current
    val scrim = NovaTheme.colors.scrim
    val backdropRequest = remember(context, backdropModel) {
        backdropModel?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(960, 540)
                .scale(Scale.FILL)
                .allowRgb565(true)
                .crossfade(250)
                .build()
        }
    }
    if (backdropRequest != null) {
        AsyncImage(
            model = backdropRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to scrim.copy(alpha = 0.82f),
                            0.52f to scrim.copy(alpha = 0.50f),
                            0.82f to scrim.copy(alpha = 0.16f),
                            1.00f to scrim.copy(alpha = 0.08f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to scrim.copy(alpha = 0.14f),
                            0.50f to scrim.copy(alpha = 0.24f),
                            0.82f to scrim.copy(alpha = 0.72f),
                            1.00f to scrim.copy(alpha = 0.92f)
                        )
                    )
                )
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvDetailsActionButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(24.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) colors.primary else colors.surface.copy(alpha = 0.85f),
            contentColor = if (primary) colors.onPrimary else colors.onSurface,
            focusedContainerColor = if (primary) colors.onBackground else colors.secondary,
            focusedContentColor = if (primary) colors.background else colors.onSecondary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (primary) {
                Border.None
            } else {
                Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.4f)))
            },
            focusedBorder = Border(BorderStroke(2.dp, colors.focusBorder))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvDetailsTechnicalBadges(
    badges: List<String>,
    resolutionBadge: String?
) {
    if (badges.isEmpty()) return
    val colors = NovaTheme.colors
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        badges.forEachIndexed { idx, badge ->
            val isPrimary = idx == 0 && badge == resolutionBadge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (isPrimary) colors.primary else colors.surfaceVariant.copy(alpha = 0.88f)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    color = if (isPrimary) colors.onPrimary else colors.onSurface,
                    fontSize = 10.sp,
                    fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun TvDetailsPlotAndCast(plot: String, actors: String) {
    if (plot.isNotBlank()) {
        Text(
            text = plot,
            style = MaterialTheme.typography.bodyMedium,
            color = NovaTheme.colors.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (actors.isNotBlank()) TvDetailsCastText(actors, maxLines = 4)
}

@Composable
private fun TvDetailsCastText(actors: String, maxLines: Int = Int.MAX_VALUE) {
    val colors = NovaTheme.colors
    val label = stringResource(R.string.scrap_cast).trimEnd(':', ' ')
    val styledCast = remember(label, actors, colors) {
        buildStyledCastText(
            prefix = "$label: ",
            actors = actors,
            actorColor = colors.onBackground,
            roleColor = colors.textMuted
        )
    }
    Text(
        text = styledCast,
        style = MaterialTheme.typography.bodySmall,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
internal fun TvDetailsCastCard(actors: String, studios: String = "") {
    TvDetailsGlassCard(
        title = stringResource(R.string.scrap_cast),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 44.dp),
        maxContentHeight = 240.dp
    ) {
        if (actors.isNotBlank()) TvDetailsCastText(actors)
        if (studios.isNotBlank()) {
            Text(
                text = studios,
                style = MaterialTheme.typography.bodySmall,
                color = NovaTheme.colors.textMuted
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberDetailsRowBringIntoViewSpec(): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density) {
        val marginPx = with(density) { 44.dp.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val trailingEdge = offset + size
                if (offset < marginPx) {
                    return offset - marginPx
                }
                if (trailingEdge > containerSize - marginPx) {
                    return (trailingEdge - (containerSize - marginPx))
                        .coerceAtMost(offset - marginPx)
                }
                return 0f
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvDetailsArtworkRow(
    title: String,
    options: List<ArtworkOption>,
    isBackdrop: Boolean,
    onSelect: (Long) -> Unit
) {
    var previewIndex by remember { mutableIntStateOf(-1) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = NovaTheme.colors.onBackground,
            modifier = Modifier.padding(horizontal = 44.dp)
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberDetailsRowBringIntoViewSpec()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(options, key = { _, option -> option.id }) { index, option ->
                    TvArtworkOptionCard(
                        option = option,
                        isBackdrop = isBackdrop,
                        onClick = { onSelect(option.id) },
                        onLongClick = { previewIndex = index }
                    )
                }
            }
        }
    }

    // A separate focus window keeps the D-pad on the originating card when closed.
    if (previewIndex in options.indices) {
        Dialog(
            onDismissRequest = { previewIndex = -1 },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            TvArtworkLightbox(
                options = options,
                currentIndex = previewIndex,
                isBackdrop = isBackdrop,
                onIndexChange = { previewIndex = it },
                onApply = { option ->
                    onSelect(option.id)
                    previewIndex = -1
                },
                onDismiss = { previewIndex = -1 }
            )
        }
    }
}

/** Keep stable, feature-specific row keys so focus survives an artwork change. */
internal fun LazyListScope.groupArtwork(
    prefix: String,
    posters: List<ArtworkOption>,
    backdrops: List<ArtworkOption>,
    backdropTitle: Int,
    onSelectPoster: (Long) -> Unit,
    onSelectBackdrop: (Long) -> Unit
) {
    if (posters.isNotEmpty()) {
        item(key = "${prefix}_posters") {
            TvDetailsArtworkRow(
                title = stringResource(R.string.leanback_posters_header),
                options = posters,
                isBackdrop = false,
                onSelect = onSelectPoster
            )
        }
    }
    if (backdrops.isNotEmpty()) {
        item(key = "${prefix}_backdrops") {
            TvDetailsArtworkRow(
                title = stringResource(backdropTitle),
                options = backdrops,
                isBackdrop = true,
                onSelect = onSelectBackdrop
            )
        }
    }
}
