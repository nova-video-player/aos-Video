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

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Scale
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.BrowserFile
import com.archos.mediacenter.video.ui.theme.NovaTheme
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

internal val BrowserFile.icon: Int
    get() = when {
        directory -> R.drawable.filetype_new_folder
        video != null -> R.drawable.filetype_new_video
        file.extension in listOf("srt", "ass", "ssa", "vtt", "sub") -> R.drawable.filetype_new_subtitles
        file.extension == "torrent" -> R.drawable.filetype_new_torrent
        else -> R.drawable.filetype_new_generic
    }

@Composable
internal fun ExplorerIcon(file: BrowserFile, modifier: Modifier) {
    val colors = NovaTheme.colors
    Image(painterResource(file.icon), null, modifier,
        colorFilter = ColorFilter.tint(if (file.directory) colors.primary else colors.onSurface))
}

/** Reuse cached artwork without starting network requests while the D-pad is held. */
@Composable
internal fun ExplorerThumbnail(file: BrowserFile) {
    val context = LocalContext.current
    val models = remember(file) { file.thumbnailModels() }
    var attempt by remember(models) { mutableIntStateOf(0) }
    val model = models.getOrNull(attempt)
    val fit = model == file.card?.posterModel
    val request = remember(model, fit, context) {
        model?.let {
            ImageRequest.Builder(context).data(it).size(160, 90)
                .scale(if (fit) Scale.FIT else Scale.FILL)
                .networkCachePolicy(CachePolicy.DISABLED).allowRgb565(true).build()
        }
    }
    Box(Modifier.width(76.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(5.dp))
        .background(NovaTheme.colors.surface), contentAlignment = Alignment.Center) {
        if (request != null) {
            AsyncImage(request, null, Modifier.fillMaxSize(),
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                onError = { attempt++ })
        } else {
            ExplorerIcon(file, Modifier.size(26.dp))
        }
    }
}

private val BrowserFile.previewPoster get() = card?.posterModel ?: video?.posterUri

/** Keep an in-flight or displayed backdrop when focus moves between episodes of the same show. */
@Composable
private fun rememberArtworkReady(model: Any?): Boolean {
    if (model == null) return true
    var ready by remember(model) { mutableStateOf(false) }
    LaunchedEffect(model) {
        delay(180)
        ready = true
    }
    return ready
}

/** Return true only when the preview should draw its poster or icon instead of a backdrop. */
@Composable
internal fun explorerBackground(file: BrowserFile?, grid: Boolean): Boolean {
    val colors = NovaTheme.colors
    val context = LocalContext.current
    val card = file?.card
    val artwork = card?.backdropModel?.takeUnless { it == card.posterModel }
    val ready = rememberArtworkReady(artwork ?: file?.previewPoster)
    val request = remember(artwork, ready, context) {
        artwork?.takeIf { ready }?.let {
            ImageRequest.Builder(context).data(it).size(1280, 720).scale(Scale.FILL)
                .allowRgb565(true).crossfade(180).build()
        }
    }
    var failed by remember(request) { mutableStateOf(false) }
    val base = colors.background
    val tint = remember(colors) {
        Brush.linearGradient(listOf(base, colors.surfaceVariant, colors.primary.copy(alpha = 0.18f)))
    }
    Box(Modifier.fillMaxSize().background(base).background(tint)) {
        if (request != null && !failed) {
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                onError = { failed = true })
        }
        if (!grid) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to base, 0.44f to base.copy(alpha = 0.92f), 0.76f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to base.copy(alpha = .94f), 0.35f to base.copy(alpha = .18f),
            .67f to base.copy(alpha = .82f), 1f to base)))
    }
    // Loading is not a failure. Starting both requests lets a cached poster flash for one frame.
    return ready && (artwork == null || failed)
}

@Composable
internal fun ColumnScope.ExplorerPreview(file: BrowserFile, showFallback: Boolean) {
    val colors = NovaTheme.colors
    val card = file.card
    val poster = file.previewPoster
    val context = LocalContext.current
    val metadata = remember(file, context) {
        listOfNotNull(
            if (file.directory) null else file.file.extension?.uppercase(),
            if (file.size >= 0) Formatter.formatShortFileSize(context, file.size) else null,
            if (file.modified > 0) DateFormat.getDateInstance().format(Date(file.modified)) else null,
            file.video?.durationMs?.takeIf { it >= 1000 }?.let { android.text.format.DateUtils.formatElapsedTime(it / 1000L) }
        ).joinToString("   ·   ")
    }
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        if (showFallback) {
            var failed by remember(poster) { mutableStateOf(false) }
            if (poster != null && !failed) {
                AsyncImage(poster, null, Modifier.fillMaxSize().padding(10.dp),
                    contentScale = ContentScale.Fit, onError = { failed = true })
            } else {
                ExplorerIcon(file, Modifier.size(72.dp))
            }
        }
    }
    Text(file.displayTitle, color = colors.onBackground,
        fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 28.sp,
        maxLines = 3, overflow = TextOverflow.Ellipsis)
    if (!card?.subtitle.isNullOrBlank()) {
        Text(card.subtitle, color = colors.onBackground, fontSize = 15.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
    if (file.displayTitle != file.name) {
        Text(file.name, color = colors.onBackground, fontSize = 14.sp, lineHeight = 17.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (metadata.isNotBlank()) Text(metadata, color = colors.textSecondary, fontSize = 13.sp, maxLines = 1)
    val badges = card?.technicalBadges.orEmpty().ifEmpty { listOfNotNull(card?.resolutionBadge) }
    BrowserBadges(badges)
    if (!card?.plot.isNullOrBlank()) {
        Text(card.plot, color = colors.onBackground, fontSize = 14.sp, lineHeight = 18.sp,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BrowserBadges(badges: List<String>, background: Color = NovaTheme.colors.surfaceVariant) {
    val colors = NovaTheme.colors
    if (badges.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            badges.take(4).forEach {
                Text(it, color = colors.onSurface, maxLines = 1, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(background)
                        .padding(horizontal = 7.dp, vertical = 3.dp))
            }
        }
    }
}
