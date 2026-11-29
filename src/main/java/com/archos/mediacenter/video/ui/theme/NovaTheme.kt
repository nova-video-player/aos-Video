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
package com.archos.mediacenter.video.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import com.archos.mediacenter.video.utils.ThemeManager

data class NovaColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val primary: Color,
    val secondary: Color,
    val onBackground: Color,
    val onSurface: Color
)

@Composable
fun rememberNovaColors(): NovaColors {
    val context = LocalContext.current
    return remember(context) {
        val tm = ThemeManager.getInstance(context)
        NovaColors(
            background = Color(tm.leanbackBackgroundColor),
            surface = Color(tm.leanbackHeaderColor),
            surfaceVariant = Color(tm.gridItemBackgroundColor),
            primary = Color(tm.detailsPrimaryColor),
            secondary = Color(tm.categorySelectorColor),
            onBackground = Color(0xFFF2F4F8),
            onSurface = Color(0xFFE6EAF0)
        )
    }
}

@Composable
fun NovaMobileTheme(
    content: @Composable () -> Unit
) {
    val nova = rememberNovaColors()
    val scheme = darkColorScheme(
        primary = nova.primary,
        secondary = nova.secondary,
        background = nova.background,
        surface = nova.surface,
        surfaceVariant = nova.surfaceVariant,
        onBackground = nova.onBackground,
        onSurface = nova.onSurface,
        onPrimary = Color.White
    )
    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NovaTvTheme(
    content: @Composable () -> Unit
) {
    val nova = rememberNovaColors()
    val scheme = tvDarkColorScheme(
        primary = nova.primary,
        secondary = nova.secondary,
        background = nova.background,
        surface = nova.surface,
        surfaceVariant = nova.surfaceVariant,
        onBackground = nova.onBackground,
        onSurface = nova.onSurface,
        onPrimary = Color.White
    )
    TvMaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
