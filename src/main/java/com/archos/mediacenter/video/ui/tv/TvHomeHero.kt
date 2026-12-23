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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Scale
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.delay

private const val HERO_BACKDROP_WIDTH_PX = 960
private const val HERO_BACKDROP_HEIGHT_PX = 540

@Composable
internal fun TvHeroBackdropLayer(
    backdropModel: Any?,
    modifier: Modifier = Modifier,
    isRailExpanded: Boolean = false,
    isLibraryGrid: Boolean = false,
    fullScreen: Boolean = false
) {
    val background = NovaTheme.colors.background
    val context = LocalContext.current

    val backdropScaleState = animateFloatAsState(
        targetValue = if (isRailExpanded) 1.0f else 1.04f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "heroBackdropScale"
    )

    // Library grids already settle their title, badges and backdrop together.
    val debouncedBackdrop = if (isLibraryGrid) backdropModel else {
        var current by remember { mutableStateOf(backdropModel) }
        LaunchedEffect(backdropModel) {
            if (current != null && backdropModel != null && current != backdropModel) delay(150L)
            current = backdropModel
        }
        current
    }

    val backdropRequest = remember(context, debouncedBackdrop) {
        debouncedBackdrop?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(HERO_BACKDROP_WIDTH_PX, HERO_BACKDROP_HEIGHT_PX)
                .scale(Scale.FILL)
                .allowRgb565(true)
                .crossfade(160)
                .build()
        }
    }
    val horizontalFadeBrush = remember(background, fullScreen) {
        if (fullScreen) Brush.horizontalGradient(
            0f to background.copy(alpha = .92f),
            .32f to background.copy(alpha = .78f),
            .56f to background.copy(alpha = .56f),
            .9f to background.copy(alpha = .10f)
        ) else Brush.horizontalGradient(
            colorStops = arrayOf(
                0.00f to background,
                0.16f to background.copy(alpha = 0.78f),
                0.40f to background.copy(alpha = 0.28f),
                0.66f to Color.Transparent,
                1.00f to Color.Transparent
            )
        )
    }
    val verticalFadeBrush = remember(background, fullScreen) {
        if (fullScreen) Brush.verticalGradient(
            0f to background.copy(alpha = .52f),
            .25f to background.copy(alpha = .08f),
            .58f to background.copy(alpha = .35f),
            1f to background.copy(alpha = .92f)
        ) else Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.Transparent,
                0.46f to Color.Transparent,
                0.74f to background.copy(alpha = 0.62f),
                0.90f to background.copy(alpha = 0.90f),
                1.00f to background
            )
        )
    }

    Box(modifier = modifier) {
        if (backdropRequest != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .then(if (fullScreen) Modifier.fillMaxSize()
                        else Modifier.fillMaxWidth(0.74f).fillMaxHeight(0.68f))
                    .graphicsLayer {
                        clip = true
                        // The grid holds this artwork still during a scroll. Reuse the
                        // cropped image and both gradients as a single layer underneath it.
                        compositingStrategy = if (isLibraryGrid) CompositingStrategy.Offscreen
                            else CompositingStrategy.Auto
                    }
            ) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = backdropScaleState.value
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawRect(horizontalFadeBrush)
                            drawRect(verticalFadeBrush)
                        }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvHeroHeader(
    item: HomeVideoItem?,
    compact: Boolean = false,
    height: Dp = if (compact) 174.dp else 210.dp
) {
    val colors = NovaTheme.colors
    // Keep the rows below the logo at the same height as focus moves between videos.

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.58f)
                .padding(horizontal = 28.dp, vertical = if (compact) 12.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
        ) {
            if (item != null) {
                Text(
                    text = item.title,
                    style = if (compact) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val heroBadges = item.technicalBadges.ifEmpty {
                    listOfNotNull(item.resolutionBadge)
                }
                // Keep one metadata line even for files with only badges or a title.
                Row(
                    modifier = Modifier.heightIn(min = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    heroBadges.forEachIndexed { badgeIndex, badge ->
                        val isPrimaryBadge = badgeIndex == 0 && badge == item.resolutionBadge
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (isPrimaryBadge) {
                                        colors.primary
                                    } else {
                                        colors.surfaceVariant.copy(alpha = 0.88f)
                                    }
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badge,
                                color = if (isPrimaryBadge) colors.onPrimary else colors.onSurface,
                                fontSize = 11.sp,
                                fontWeight = if (isPrimaryBadge) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
                // Reserve the synopsis space even for an unscraped file.
                Text(
                    text = item.plot,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = stringResource(R.string.nova),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground
                )
            }
        }
    }
}
