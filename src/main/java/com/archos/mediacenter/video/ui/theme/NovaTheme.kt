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

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import com.archos.mediacenter.video.utils.ThemeManager

const val PREF_MODERN_UI_THEME = "modern_ui_theme"

enum class NovaThemePreset(val key: String) {
    FOLLOW_APP("follow"),
    BLUE("blue"),
    BLACK("black"),
    YELLOW("yellow"),
    EMERALD("emerald"),
    CRIMSON("crimson"),
    PURPLE("purple");

    companion object {
        fun fromKey(key: String?): NovaThemePreset =
            entries.firstOrNull { it.key == key } ?: FOLLOW_APP
    }
}

@Immutable
data class NovaThemeColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val onBackground: Color,
    val onSurface: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val focusBorder: Color,
    val scrim: Color,
    val badgeBackground: Color,
    val badgeText: Color,
    val watchedBadgeBackground: Color,
    val watchedBadgeText: Color,
    val progressTrack: Color
)

object NovaColorPalettes {

    fun resolve(context: Context, prefs: SharedPreferences): NovaThemeColors {
        val selected = NovaThemePreset.fromKey(prefs.getString(PREF_MODERN_UI_THEME, NovaThemePreset.FOLLOW_APP.key))
        return when (selected) {
            NovaThemePreset.FOLLOW_APP -> fromThemeManager(context)
            NovaThemePreset.BLUE -> novaBlue(context)
            NovaThemePreset.BLACK -> novaBlack()
            NovaThemePreset.YELLOW -> novaYellow()
            NovaThemePreset.EMERALD -> novaEmerald()
            NovaThemePreset.CRIMSON -> novaCrimson()
            NovaThemePreset.PURPLE -> novaPurple()
        }
    }

    private fun fromThemeManager(context: Context): NovaThemeColors {
        val tm = ThemeManager.getInstance(context)
        return if (tm.isBlackTheme) novaBlack() else novaBlue(context)
    }

    fun novaBlue(context: Context): NovaThemeColors {
        val tm = ThemeManager.getInstance(context)
        val bg = Color(tm.leanbackBackgroundColor)
        return NovaThemeColors(
            background = bg,
            surface = Color(tm.leanbackHeaderColor),
            surfaceVariant = Color(tm.gridItemBackgroundColor),
            primary = Color(tm.detailsPrimaryColor),
            onPrimary = Color.White,
            secondary = Color(tm.categorySelectorColor),
            onSecondary = Color.White,
            onBackground = Color(0xFFF2F5FA),
            onSurface = Color(0xFFE6ECF5),
            textSecondary = Color(0xFFC8D6E8),
            textMuted = Color(0xFF93AAC6),
            focusBorder = Color.White,
            scrim = bg,
            badgeBackground = Color(0xB3000000),
            badgeText = Color.White,
            watchedBadgeBackground = Color(0xCC1E7E34),
            watchedBadgeText = Color.White,
            progressTrack = Color(0x99000000)
        )
    }

    fun novaBlack(): NovaThemeColors = NovaThemeColors(
        background = Color(0xFF000000),
        surface = Color(0xFF101216),
        surfaceVariant = Color(0xFF1B1F26),
        primary = Color(0xFF2979FF),
        onPrimary = Color.White,
        secondary = Color(0xFF1E56B3),
        onSecondary = Color.White,
        onBackground = Color(0xFFF4F6FA),
        onSurface = Color(0xFFE6EBF2),
        textSecondary = Color(0xFFB8C2D0),
        textMuted = Color(0xFF838F9F),
        focusBorder = Color.White,
        scrim = Color(0xFF000000),
        badgeBackground = Color(0xB3000000),
        badgeText = Color.White,
        watchedBadgeBackground = Color(0xCC1E7E34),
        watchedBadgeText = Color.White,
        progressTrack = Color(0x99000000)
    )

    fun novaYellow(): NovaThemeColors = NovaThemeColors(
        background = Color(0xFF14120B),
        surface = Color(0xFF1F1B0E),
        surfaceVariant = Color(0xFF2C2614),
        primary = Color(0xFFF5B800),
        onPrimary = Color(0xFF1A1500),
        secondary = Color(0xFFC99200),
        onSecondary = Color(0xFF1A1500),
        onBackground = Color(0xFFFAF6E8),
        onSurface = Color(0xFFF2EBD4),
        textSecondary = Color(0xFFD6C9A5),
        textMuted = Color(0xFFA39570),
        focusBorder = Color(0xFFFFD54F),
        scrim = Color(0xFF14120B),
        badgeBackground = Color(0xB3000000),
        badgeText = Color(0xFFFFE082),
        watchedBadgeBackground = Color(0xCC2E7D32),
        watchedBadgeText = Color.White,
        progressTrack = Color(0x99000000)
    )

    fun novaEmerald(): NovaThemeColors = NovaThemeColors(
        background = Color(0xFF0B1512),
        surface = Color(0xFF11211C),
        surfaceVariant = Color(0xFF193029),
        primary = Color(0xFF10B981),
        onPrimary = Color(0xFF031A12),
        secondary = Color(0xFF0B8A61),
        onSecondary = Color.White,
        onBackground = Color(0xFFEFF8F5),
        onSurface = Color(0xFFDCF0E9),
        textSecondary = Color(0xFFA9CFC2),
        textMuted = Color(0xFF739E90),
        focusBorder = Color(0xFF6EE7B7),
        scrim = Color(0xFF0B1512),
        badgeBackground = Color(0xB3000000),
        badgeText = Color.White,
        watchedBadgeBackground = Color(0xCC10B981),
        watchedBadgeText = Color(0xFF031A12),
        progressTrack = Color(0x99000000)
    )

    fun novaCrimson(): NovaThemeColors = NovaThemeColors(
        background = Color(0xFF140C0E),
        surface = Color(0xFF211216),
        surfaceVariant = Color(0xFF2E191F),
        primary = Color(0xFFE53935),
        onPrimary = Color.White,
        secondary = Color(0xFFB71C1C),
        onSecondary = Color.White,
        onBackground = Color(0xFFFAF0F2),
        onSurface = Color(0xFFF2DDE1),
        textSecondary = Color(0xFFD4B2B9),
        textMuted = Color(0xFF9E7B83),
        focusBorder = Color(0xFFFF8A80),
        scrim = Color(0xFF140C0E),
        badgeBackground = Color(0xB3000000),
        badgeText = Color.White,
        watchedBadgeBackground = Color(0xCC2E7D32),
        watchedBadgeText = Color.White,
        progressTrack = Color(0x99000000)
    )

    fun novaPurple(): NovaThemeColors = NovaThemeColors(
        background = Color(0xFF110E1A),
        surface = Color(0xFF1B1629),
        surfaceVariant = Color(0xFF27203B),
        primary = Color(0xFF8B5CF6),
        onPrimary = Color.White,
        secondary = Color(0xFF6D28D9),
        onSecondary = Color.White,
        onBackground = Color(0xFFF5F2FC),
        onSurface = Color(0xFFE6DFF7),
        textSecondary = Color(0xFFC2B5DF),
        textMuted = Color(0xFF8E7FB0),
        focusBorder = Color(0xFFC4B5FD),
        scrim = Color(0xFF110E1A),
        badgeBackground = Color(0xB3000000),
        badgeText = Color.White,
        watchedBadgeBackground = Color(0xCC2E7D32),
        watchedBadgeText = Color.White,
        progressTrack = Color(0x99000000)
    )
}

val LocalNovaColors = staticCompositionLocalOf { NovaColorPalettes.novaBlack() }

object NovaTheme {
    val colors: NovaThemeColors
        @Composable get() = LocalNovaColors.current
}

@Composable
fun rememberNovaColors(): NovaThemeColors {
    val context = LocalContext.current
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var colors by remember(context, prefs) {
        mutableStateOf(NovaColorPalettes.resolve(context, prefs))
    }

    DisposableEffect(context, prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PREF_MODERN_UI_THEME || key == ThemeManager.KEY_APP_THEME) {
                colors = NovaColorPalettes.resolve(context, prefs)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        colors = NovaColorPalettes.resolve(context, prefs)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return colors
}

@Composable
fun NovaMobileTheme(
    colors: NovaThemeColors = rememberNovaColors(),
    content: @Composable () -> Unit
) {
    val scheme = darkColorScheme(
        primary = colors.primary,
        onPrimary = colors.onPrimary,
        secondary = colors.secondary,
        onSecondary = colors.onSecondary,
        background = colors.background,
        surface = colors.surface,
        surfaceVariant = colors.surfaceVariant,
        onBackground = colors.onBackground,
        onSurface = colors.onSurface
    )
    CompositionLocalProvider(LocalNovaColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NovaTvTheme(
    colors: NovaThemeColors = rememberNovaColors(),
    content: @Composable () -> Unit
) {
    val scheme = tvDarkColorScheme(
        primary = colors.primary,
        onPrimary = colors.onPrimary,
        secondary = colors.secondary,
        onSecondary = colors.onSecondary,
        background = colors.background,
        surface = colors.surface,
        surfaceVariant = colors.surfaceVariant,
        onBackground = colors.onBackground,
        onSurface = colors.onSurface
    )
    CompositionLocalProvider(LocalNovaColors provides colors) {
        TvMaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
