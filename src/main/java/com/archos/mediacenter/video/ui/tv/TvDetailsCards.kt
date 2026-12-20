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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.archos.mediacenter.video.ui.model.TrailerItem
import com.archos.mediacenter.video.ui.theme.NovaTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvTrailerCard(
    trailer: TrailerItem,
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = 0.82f),
            contentColor = colors.onSurface,
            focusedContainerColor = colors.secondary,
            focusedContentColor = colors.onSecondary
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.25f))),
            focusedBorder = Border(BorderStroke(2.dp, colors.focusBorder))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        modifier = Modifier.width(230.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "▶  ${trailer.name}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (trailer.site.isNotBlank()) {
                Text(
                    text = trailer.site,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvDetailsGlassCard(
    title: String,
    modifier: Modifier = Modifier,
    maxContentHeight: Dp? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NovaTheme.colors
    val scrollState = if (maxContentHeight != null) rememberScrollState() else null
    val coroutineScope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { 72.dp.toPx().toInt() }
    val scrollKeyModifier = if (scrollState != null) {
        Modifier.onPreviewKeyEvent { keyEvent ->
            if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                scrollState.maxValue > 0
            ) {
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (scrollState.value < scrollState.maxValue) {
                            coroutineScope.launch {
                                scrollState.animateScrollTo(
                                    (scrollState.value + scrollStepPx).coerceAtMost(scrollState.maxValue)
                                )
                            }
                            return@onPreviewKeyEvent true
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (scrollState.value > 0) {
                            coroutineScope.launch {
                                scrollState.animateScrollTo(
                                    (scrollState.value - scrollStepPx).coerceAtLeast(0)
                                )
                            }
                            return@onPreviewKeyEvent true
                        }
                    }
                }
            }
            false
        }
    } else {
        Modifier
    }

    Surface(
        onClick = {},
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = 0.78f),
            contentColor = colors.onSurface,
            focusedContainerColor = colors.surface.copy(alpha = 0.90f),
            focusedContentColor = colors.onBackground
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.textMuted.copy(alpha = 0.16f))),
            focusedBorder = Border(BorderStroke(1.5.dp, colors.focusBorder.copy(alpha = 0.75f)))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        modifier = modifier.then(scrollKeyModifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground
            )
            if (maxContentHeight != null && scrollState != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxContentHeight)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = content
                )
                if (scrollState.maxValue > 0) {
                    val canUp = scrollState.value > 0
                    val canDown = scrollState.value < scrollState.maxValue
                    val hint = buildString {
                        if (canUp) append("▲ ")
                        if (canDown) append("▼")
                    }.trim()
                    if (hint.isNotEmpty()) {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                }
            } else {
                content()
            }
        }
    }
}
