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
package com.archos.mediacenter.video.ui.common

import android.content.Context
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Scale
import coil3.transform.RoundedCornersTransformation
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaTheme

private const val POSTER_LOG_TAG = "PosterArtwork"
private const val POSTER_DECODE_WIDTH_PX = 240
private const val POSTER_DECODE_HEIGHT_PX = 360
// Estimate at four bytes per pixel. Coil accounts for the actual decoded size.
internal const val ESTIMATED_POSTER_BYTES = POSTER_DECODE_WIDTH_PX * POSTER_DECODE_HEIGHT_PX * 4L
private const val POSTER_CORNER_RADIUS_PX = 12f
private val POSTER_ROUNDED_TRANSFORMATION = RoundedCornersTransformation(POSTER_CORNER_RADIUS_PX)

/** Share cache keys and decode size across Compose and recycled TV posters. */
internal fun posterRequest(context: Context, model: Any, clipCorners: Boolean): ImageRequest.Builder =
    ImageRequest.Builder(context)
        .data(model)
        .size(POSTER_DECODE_WIDTH_PX, POSTER_DECODE_HEIGHT_PX)
        .scale(Scale.FILL)
        // A clipped grid card already rounds the image. Skip the extra bitmap copy.
        .apply { if (!clipCorners) transformations(POSTER_ROUNDED_TRANSFORMATION) }
        .crossfade(false)

enum class HomeDestination {
    ALL_MOVIES,
    MOVIES_BY_GENRE,
    MOVIES_BY_YEAR,
    MOVIES_BY_RATING,
    MOVIES_BY_ALPHA,
    COLLECTIONS,
    ALL_TV_SHOWS,
    TVSHOWS_BY_GENRE,
    TVSHOWS_BY_RATING,
    EPISODES_BY_DATE,
    TVSHOWS_BY_ALPHA,
    ALL_ANIMES,
    ALL_ANIME_SHOWS,
    ANIMES_BY_GENRE,
    ANIMES_BY_YEAR,
    ANIME_COLLECTIONS,
    NETWORK,
    FILES,
    VIDEO_LISTS,
    NON_SCRAPED,
    DUPLICATES,
    SEARCH,
    SETTINGS,
    RESCAN,
    PRIVATE_MODE,
    CLASSIC_UI
}

@Immutable
data class CategoryTile(
    val destination: HomeDestination,
    val title: String,
    @DrawableRes val iconRes: Int? = null,
    val isBanner: Boolean = false,
    val tintWithTheme: Boolean = false,
    val subtitle: String? = null,
    val badge: String? = null
)

@Composable
fun CategoryTileArtwork(
    tile: CategoryTile,
    modifier: Modifier = Modifier,
    clipCorners: Boolean = false,
    iconModifier: Modifier = Modifier
) {
    val colors = NovaTheme.colors
    val baseModifier = if (clipCorners) {
        modifier.clip(RoundedCornerShape(10.dp))
    } else {
        modifier
    }
    Box(
        modifier = baseModifier
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        colors.surfaceVariant,
                        colors.surface
                    )
                )
            )
    ) {
        if (tile.iconRes != null && tile.isBanner) {
            Image(
                painter = painterResource(id = tile.iconRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.scrim.copy(alpha = 0.15f),
                                colors.scrim.copy(alpha = 0.55f),
                                colors.scrim.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
        } else if (tile.iconRes != null) {
            Image(
                painter = painterResource(id = tile.iconRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = if (tile.tintWithTheme) {
                    ColorFilter.tint(colors.primary)
                } else {
                    ColorFilter.tint(colors.onSurface.copy(alpha = 0.9f))
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .size(30.dp)
                    .then(iconModifier)
            )
        }

        tile.badge?.let { badge ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.primary)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    color = colors.onPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = tile.title,
                color = colors.onBackground,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!tile.subtitle.isNullOrBlank()) {
                Text(
                    text = tile.subtitle,
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PosterArtwork(
    item: HomeVideoItem,
    modifier: Modifier = Modifier,
    clipCorners: Boolean = false
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val imageRequest = remember(context, item.posterModel, clipCorners) {
        item.posterModel?.let { posterRequest(context, it, clipCorners).build() }
    }

    var loadState by remember(imageRequest) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val showFallbackTitle = imageRequest == null || loadState is AsyncImagePainter.State.Error
    val showPlaceholderBackground = imageRequest == null || loadState !is AsyncImagePainter.State.Success

    val containerModifier = if (clipCorners) {
        modifier.clip(RoundedCornerShape(8.dp))
    } else {
        modifier
    }

    Box(
        modifier = containerModifier
            .then(
                if (showPlaceholderBackground) {
                    Modifier.background(colors.surfaceVariant, RoundedCornerShape(8.dp))
                } else {
                    Modifier
                }
            )
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                onState = { state ->
                    loadState = state
                    if (state is AsyncImagePainter.State.Error) {
                        Log.w(
                            POSTER_LOG_TAG,
                            "Failed to load poster for '${item.title}' (${item.posterModel})",
                            state.result.throwable
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (showFallbackTitle) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.title.ifBlank { "?" },
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        item.resolutionBadge?.let { badge ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.badgeBackground)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    color = colors.badgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (item.isWatched) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.watchedBadgeBackground)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "✓",
                    color = colors.watchedBadgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (item.progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(colors.progressTrack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(item.progressFraction)
                        .height(4.dp)
                        .background(colors.primary)
                )
            }
        }
    }
}
