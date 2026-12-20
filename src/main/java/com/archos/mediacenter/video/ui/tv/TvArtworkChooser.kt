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

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.theme.NovaTheme

@OptIn(ExperimentalFoundationApi::class, ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDetailsArtworkRow(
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
    onSelectBackdrop: (Long) -> Unit,
    posterTitle: Int = R.string.leanback_posters_header
) {
    val keyPrefix = if (prefix.isEmpty()) "" else "${prefix}_"
    if (posters.isNotEmpty()) {
        item(key = "${keyPrefix}posters") {
            TvDetailsArtworkRow(
                title = stringResource(posterTitle),
                options = posters,
                isBackdrop = false,
                onSelect = onSelectPoster
            )
        }
    }
    if (backdrops.isNotEmpty()) {
        item(key = "${keyPrefix}backdrops") {
            TvDetailsArtworkRow(
                title = stringResource(backdropTitle),
                options = backdrops,
                isBackdrop = true,
                onSelect = onSelectBackdrop
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvArtworkOptionCard(
    option: ArtworkOption,
    isBackdrop: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val cardWidth = if (isBackdrop) 224.dp else 118.dp
    val cardRatio = if (isBackdrop) 16f / 9f else 2f / 3f
    val imageRequest = remember(context, option.previewModel, isBackdrop) {
        ImageRequest.Builder(context)
            .data(option.previewModel)
            .size(if (isBackdrop) 320 else 200, if (isBackdrop) 180 else 300)
            .scale(Scale.FILL)
            .allowRgb565(isBackdrop)
            .crossfade(false)
            .build()
    }
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceVariant,
            focusedContainerColor = colors.surfaceVariant
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (option.isSelected) {
                Border(BorderStroke(2.dp, colors.primary))
            } else {
                Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.22f)))
            },
            focusedBorder = Border(BorderStroke(2.5.dp, colors.focusBorder))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        modifier = Modifier
            .width(cardWidth)
            .aspectRatio(cardRatio)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (option.isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.primary)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "✓",
                        color = colors.onPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvArtworkLightbox(
    options: List<ArtworkOption>,
    currentIndex: Int,
    isBackdrop: Boolean,
    onIndexChange: (Int) -> Unit,
    onApply: (ArtworkOption) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val lightboxFocus = remember { FocusRequester() }
    val current = options[currentIndex]

    LaunchedEffect(Unit) {
        runCatching { lightboxFocus.requestFocus() }
    }

    val imageRequest = remember(context, current.fullModel, isBackdrop) {
        ImageRequest.Builder(context)
            .data(current.fullModel)
            .size(if (isBackdrop) 1280 else 600, if (isBackdrop) 720 else 900)
            .scale(Scale.FIT)
            .allowRgb565(isBackdrop)
            .crossfade(120)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .focusRequester(lightboxFocus)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (currentIndex > 0) onIndexChange(currentIndex - 1)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (currentIndex < options.lastIndex) onIndexChange(currentIndex + 1)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER -> {
                            if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                                onApply(current)
                            }
                            true
                        }
                        KeyEvent.KEYCODE_BACK -> {
                            onDismiss()
                            true
                        }
                        else -> true
                    }
                } else {
                    false
                }
            }
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        val artworkModifier = if (isBackdrop) {
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.82f)
                .aspectRatio(16f / 9f)
        } else {
            Modifier
                .align(Alignment.Center)
                .fillMaxHeight(0.78f)
                .aspectRatio(2f / 3f)
        }

        Box(
            modifier = artworkModifier
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (current.isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.primary)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "✓",
                        color = colors.onPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface.copy(alpha = 0.88f))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (currentIndex > 0) "◀" else " ",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onBackground
            )
            Text(
                text = "${currentIndex + 1} / ${options.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground
            )
            Text(
                text = if (currentIndex < options.lastIndex) "▶" else " ",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onBackground
            )
        }
    }
}
