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
package com.archos.mediacenter.video.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.common.buildStyledCastText
import com.archos.mediacenter.video.ui.model.ArtworkOption
import com.archos.mediacenter.video.ui.theme.NovaTheme

@Composable
internal fun MobileDetailsCast(actors: String) {
    val colors = NovaTheme.colors
    val castLabel = stringResource(R.string.scrap_cast).trimEnd(':', ' ')
    val styledCast = remember(castLabel, actors, colors) {
        buildStyledCastText(
            prefix = "$castLabel: ",
            actors = actors,
            actorColor = colors.onBackground,
            roleColor = colors.textMuted
        )
    }
    Text(text = styledCast, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun MobileDetailsArtworkRow(
    title: String,
    options: List<ArtworkOption>,
    isBackdrop: Boolean,
    onSelect: (Long) -> Unit
) {
    val colors = NovaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(options, key = { it.id }) { option ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        width = if (option.isSelected) 2.dp else 1.dp,
                        color = if (option.isSelected) colors.primary else colors.textMuted.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .width(if (isBackdrop) 180.dp else 96.dp)
                        .aspectRatio(if (isBackdrop) 16f / 9f else 2f / 3f)
                        .clickable { onSelect(option.id) }
                ) {
                    AsyncImage(
                        model = option.previewModel,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
