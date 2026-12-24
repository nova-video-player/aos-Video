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

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.NovaTheme

/** Keep the wordmark fixed at Home's position as the rest of the header changes. */
@Composable
internal fun TvNovaHeader(
    modifier: Modifier = Modifier,
    spacing: Dp = 16.dp,
    content: @Composable RowScope.() -> Unit = {}
) {
    Row(modifier.padding(start = 18.dp, top = 12.dp).height(46.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.leanback_title),
            contentDescription = stringResource(R.string.nova),
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            colorFilter = ColorFilter.tint(NovaTheme.colors.onSurface),
            modifier = Modifier.width(208.dp).fillMaxHeight()
        )
        content()
    }
}

/** Leave room for the status overlay beside the title and for focus outlines around the content. */
@Composable
internal fun TvBrowserLayout(
    modifier: Modifier = Modifier,
    header: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxSize()) {
        TvNovaHeader(Modifier.fillMaxWidth(.8f), content = header)
        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 28.dp).padding(bottom = 14.dp),
            content = content)
    }
}
