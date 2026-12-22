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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.SettingsState
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.theme.NovaThemePreset
import com.archos.mediacenter.video.ui.theme.PREF_MODERN_UI_THEME

private enum class Pane { SECTIONS, ITEMS, PALETTE }

@Composable
internal fun TvSettingsScreen(
    state: SettingsState,
    setEnabled: (SettingsToggle, Boolean) -> Unit,
    selectPalette: (NovaThemePreset) -> Unit,
    openClassic: (String?) -> Unit
) {
    val colors = NovaTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var section by rememberSaveable { mutableStateOf(SettingsSection.HOME) }
    var pane by rememberSaveable { mutableStateOf(Pane.SECTIONS) }
    var bookmarks by rememberSaveable { mutableStateOf(mapOf<String, String>()) }
    val scrollStates = rememberSaveableStateHolder()
    val definitions = state.definitions
    val rows = remember(section, definitions, state.supportsWatchNext) { section.rows(state) }
    val target = rows.find { it.id == bookmarks[section.name] && it.id !in state.disabledKeys }
        ?: rows.firstOrNull { it.id !in state.disabledKeys }
    val sectionFocus = remember { FocusRequester() }
    val rowFocus = remember { FocusRequester() }
    val choiceFocus = remember { FocusRequester() }
    val labels = stringArrayResource(definitions.palette.labels)
    val palettes = definitions.palette.choices
    val current = palettes.indexOf(state.palette)

    fun back() {
        pane = if (pane == Pane.PALETTE) Pane.ITEMS else Pane.SECTIONS
    }
    BackHandler(enabled = pane != Pane.SECTIONS) { back() }

    // Each pane is short enough to compose in full. Explicit entry avoids geometric
    // focus search landing on the row closest to the section instead of its bookmark.
    LaunchedEffect(pane, state.disabledKeys) {
        if (pane != Pane.SECTIONS && target == null) {
            pane = Pane.SECTIONS
            return@LaunchedEffect
        }
        if (pane == Pane.PALETTE && PREF_MODERN_UI_THEME in state.disabledKeys) {
            pane = Pane.ITEMS
            return@LaunchedEffect
        }
        when (pane) {
            Pane.SECTIONS -> sectionFocus
            Pane.ITEMS -> rowFocus
            Pane.PALETTE -> choiceFocus
        }.requestFocus()
    }

    Column(
        Modifier.fillMaxSize().background(colors.background)
            .padding(horizontal = 32.dp)
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (key.repeatCount == 0) {
                            val forward = (key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) != rtl
                            if (!forward) back() else if (pane == Pane.SECTIONS && target != null) pane = Pane.ITEMS
                        }
                        true
                    }
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> key.repeatCount > 0
                    else -> false
                }
            }
    ) {
        Image(
            painterResource(R.drawable.leanback_title), contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurface),
            modifier = Modifier.width(178.dp).height(54.dp)
        )
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.surfaceVariant))
        Row(Modifier.weight(1f).padding(vertical = 12.dp)) {
            Column(Modifier.fillMaxWidth(.30f).padding(end = 16.dp)) {
                SettingsTitle(stringResource(R.string.menu_player_settings))
                Column(Modifier.settingsPane()) {
                    SettingsSection.entries.forEach { item ->
                        val active = item == section
                        SettingsButton(
                            title = stringResource(item.title(definitions)),
                            icon = item.icon,
                            selected = active,
                            requester = sectionFocus.takeIf { active },
                            // Android TV may briefly restore focus to the rail when a picker
                            // replaces the focused row. Only explicit navigation changes panes.
                            onFocus = { if (pane == Pane.SECTIONS) section = item },
                            onClick = {
                                section = item
                                pane = Pane.ITEMS
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.fillMaxHeight().width(1.dp).background(colors.surfaceVariant))
            Column(Modifier.weight(1f).padding(start = 24.dp)) {
                val picking = pane == Pane.PALETTE
                val title = if (picking) definitions[PREF_MODERN_UI_THEME].title else section.title(definitions)
                SettingsTitle(stringResource(title))
                scrollStates.SaveableStateProvider(if (picking) "palette" else section.name) {
                    Column(
                        Modifier.fillMaxWidth().settingsPane(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (picking) {
                            palettes.forEachIndexed { index, palette ->
                                SettingsButton(
                                    title = labels[index],
                                    radio = index == current,
                                    requester = choiceFocus.takeIf { index == current },
                                    onClick = {
                                        selectPalette(palette)
                                        back()
                                    }
                                )
                            }
                        } else {
                            rows.forEach { row ->
                                key(row.id) {
                                    if (row.group != 0) {
                                        Text(
                                            stringResource(row.group), color = colors.textSecondary,
                                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(start = 6.dp, top = 5.dp)
                                        )
                                    }
                                    val toggle = (row as? SettingsRow.Toggle)?.setting
                                    SettingsButton(
                                        title = stringResource(row.title),
                                        summary = if (row.summary != 0) stringResource(row.summary) else null,
                                        checked = toggle?.let { it in state.enabled },
                                        value = if (row is SettingsRow.Palette) labels[current] else null,
                                        enabled = row.id !in state.disabledKeys,
                                        requester = rowFocus.takeIf { row.id == target?.id },
                                        onFocus = {
                                            if (pane == Pane.ITEMS) {
                                                bookmarks = bookmarks + (section.name to row.id)
                                            }
                                        },
                                        onClick = {
                                            when (row) {
                                                is SettingsRow.Toggle -> setEnabled(row.setting, row.setting !in state.enabled)
                                                is SettingsRow.Palette -> pane = Pane.PALETTE
                                                is SettingsRow.Link -> openClassic(row.root)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.surfaceVariant))
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Hint("↕", stringResource(R.string.tv_settings_move))
            Hint("OK", stringResource(if (pane == Pane.ITEMS && target is SettingsRow.Toggle)
                R.string.tv_settings_toggle else R.string.tv_settings_select))
            if (pane == Pane.ITEMS) Hint(if (rtl) "→" else "←", stringResource(R.string.tv_settings_sections))
            Hint("↩", stringResource(if (pane == Pane.PALETTE) android.R.string.cancel else R.string.tv_settings_back))
        }
    }
}

// Vertical focus search must stay in the current pane, even when the other one is taller.
@Composable
private fun Modifier.settingsPane() = verticalScroll(rememberScrollState())
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                cancelFocusChange()
            }
        }
    }
    .focusGroup()

@Composable
private fun SettingsTitle(title: String) {
    Text(
        title, color = NovaTheme.colors.onBackground, fontSize = 25.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 5.dp, bottom = 10.dp)
    )
}

@Composable
private fun Hint(key: String, description: String) {
    val colors = NovaTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(key, color = colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.background(colors.surfaceVariant, RoundedCornerShape(5.dp))
                .padding(horizontal = 7.dp, vertical = 2.dp))
        Text(description, color = colors.textSecondary, fontSize = 13.sp)
    }
}

/** One focusable, accessible target per row. The switch and radio are indicators only. */
@Composable
private fun SettingsButton(
    title: String,
    requester: FocusRequester?,
    summary: String? = null,
    icon: Int? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    checked: Boolean? = null,
    radio: Boolean? = null,
    value: String? = null,
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    val isSection = icon != null
    val shape = RoundedCornerShape(9.dp)
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> colors.primary.copy(alpha = .24f).compositeOver(colors.surface)
        selected -> colors.secondary.copy(alpha = .42f).compositeOver(colors.background)
        isSection -> colors.background
        else -> colors.surface
    }
    val interaction = when {
        checked != null -> Modifier.toggleable(checked, enabled = enabled, role = Role.Switch) { onClick() }
        radio != null -> Modifier.selectable(radio, role = Role.RadioButton, onClick = onClick)
        isSection -> Modifier.selectable(selected, role = Role.Tab, onClick = onClick)
        else -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = if (isSection) 39.dp else 49.dp)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            // TV still needs a D-pad target after mouse or touch input.
            .focusProperties { canFocus = enabled }
            .alpha(if (enabled) 1f else .55f)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clip(shape).background(background)
            .then(if (focused) Modifier.border(2.dp, colors.focusBorder, shape) else Modifier)
            .then(interaction)
            .padding(horizontal = 13.dp, vertical = if (isSection) 5.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Image(painterResource(icon), contentDescription = null, modifier = Modifier.size(19.dp),
                colorFilter = ColorFilter.tint(if (focused || selected) colors.onBackground else colors.textSecondary))
        }
        if (radio != null) {
            Box(Modifier.size(18.dp).border(2.dp, if (radio) colors.primary else colors.textSecondary, CircleShape),
                contentAlignment = Alignment.Center) {
                if (radio) Box(Modifier.size(10.dp).background(colors.primary, CircleShape))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, lineHeight = 20.sp,
                fontWeight = if (isSection && !selected) FontWeight.Normal else FontWeight.Medium,
                color = if (isSection && !selected && !focused) colors.textSecondary else colors.onBackground)
            if (summary != null) {
                Text(summary, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
        if (checked != null) {
            Box(
                Modifier.size(36.dp, 20.dp)
                    .background(if (checked) colors.primary else colors.textMuted.copy(alpha = .5f), CircleShape)
                    .padding(3.dp),
                contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(Modifier.size(14.dp).background(if (checked) colors.onPrimary else colors.onSurface, CircleShape))
            }
        } else if (radio == true || value != null) {
            Text(value ?: stringResource(R.string.tv_settings_current), color = colors.textSecondary, fontSize = 14.sp)
        }
        if (checked == null && radio == null && !isSection) {
            Text(if (LocalLayoutDirection.current == LayoutDirection.Rtl) "‹" else "›",
                color = colors.textSecondary, fontSize = 20.sp)
        }
    }
}
