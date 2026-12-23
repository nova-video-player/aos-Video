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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Text
import com.archos.mediacenter.video.ui.theme.NovaTheme

/** Keep a held Up from moving past the trigger when the popup window closes. */
internal fun Modifier.toolbarMenuAnchor() = onPreviewKeyEvent { event ->
    event.key == Key.DirectionUp && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 0
}

/** A choice retains a value. Moving focus never applies it. */
@Composable
internal fun <T> TvToolbarChoiceMenu(
    title: String,
    choices: List<T>,
    current: T,
    compact: Boolean = false,
    label: @Composable (T) -> String,
    dismiss: () -> Unit,
    choose: (T) -> Unit
) {
    TvToolbarMenu(title, choices.map { choice -> TvToolbarAction(label(choice)) { choose(choice) } },
        dismiss, selectedIndex = choices.indexOf(current), compact = compact)
}

/** A section heading belongs to its first command and never receives D-pad focus. */
internal class TvToolbarAction(val label: String, val section: String? = null, val onClick: () -> Unit)

@Composable
internal fun TvToolbarActionMenu(
    title: String,
    actions: List<TvToolbarAction>,
    emptyLabel: String,
    dismiss: () -> Unit
) {
    TvToolbarMenu(title, actions, dismiss, emptyLabel = emptyLabel)
}

/** Both variants share placement, focus boundaries and dismissal. The screen owns the actions. */
@Composable
private fun TvToolbarMenu(
    title: String,
    actions: List<TvToolbarAction>,
    dismiss: () -> Unit,
    selectedIndex: Int? = null,
    compact: Boolean = false,
    emptyLabel: String? = null
) {
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val position = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val start = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left
                    else anchorBounds.right - popupContentSize.width
                val available = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val margin = minOf(gap * 2, available / 2)
                val below = anchorBounds.bottom + gap
                val above = anchorBounds.top - gap - popupContentSize.height
                val bottomLimit = (windowSize.height - popupContentSize.height - gap).coerceAtLeast(0)
                return IntOffset(
                    start.coerceIn(margin, available - margin),
                    if (below <= bottomLimit) below else above.coerceIn(0, bottomLimit)
                )
            }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = dismiss,
        properties = PopupProperties(focusable = true)) {
        val colors = NovaTheme.colors
        val initial = remember { FocusRequester() }
        val shape = RoundedCornerShape(14.dp)
        Column(Modifier.width(300.dp).heightIn(max = if (compact) 294.dp else 350.dp).clip(shape).background(colors.surface)
            .border(1.dp, colors.onSurface.copy(alpha = .18f), shape)
            .verticalScroll(rememberScrollState()).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            MenuHeading(title)
            if (actions.isEmpty() && emptyLabel != null) {
                Text(emptyLabel, color = colors.onSurface, fontSize = 15.sp,
                    modifier = Modifier.toolbarMenuKeys(first = true, last = true, dismiss = dismiss)
                        .focusRequester(initial).focusable().padding(12.dp))
            }
            actions.forEachIndexed { index, action ->
                val checked = index == selectedIndex
                action.section?.let { MenuHeading(it) }
                val row = Modifier.fillMaxWidth().semantics {
                    if (selectedIndex != null) selected = checked
                }.toolbarMenuKeys(index == 0, index == actions.lastIndex, dismiss)
                val focus = initial.takeIf { index == (selectedIndex ?: 0).coerceAtLeast(0) }
                TvFocusableCard(row, focus, {}, action.onClick, scale = 1f) {
                    Row(Modifier.fillMaxWidth()
                        .then(if (checked) Modifier.background(colors.surfaceVariant) else Modifier)
                        .padding(horizontal = 12.dp, vertical = if (compact) 5.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (selectedIndex != null) Text(if (checked) "✓" else "", Modifier.width(26.dp),
                            color = colors.primary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(action.label, color = colors.onSurface, fontSize = 15.sp,
                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        // An asynchronous action list replaces its loading message with a new focus target.
        LaunchedEffect(actions.isEmpty()) {
            if (actions.isNotEmpty() || emptyLabel != null) initial.requestFocus()
        }
    }
}

@Composable
private fun MenuHeading(title: String) {
    Text(title, color = NovaTheme.colors.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 6.dp))
}

internal fun Modifier.toolbarMenuKeys(first: Boolean, last: Boolean, dismiss: () -> Unit) =
    onPreviewKeyEvent { event ->
        // Keep the entire press in the popup so repeats cannot switch tabs behind it.
        if (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) {
            if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) dismiss()
            return@onPreviewKeyEvent true
        }
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            // A long press can open this popup while the key is still held. Only a fresh
            // down may arm the focused row's clickable for the matching release.
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar ->
                event.nativeKeyEvent.repeatCount > 0
            Key.DirectionUp -> {
                if (!first) return@onPreviewKeyEvent false
                // Holding Up through the list stops at the first row, like the poster grid.
                if (event.nativeKeyEvent.repeatCount == 0) dismiss()
                true
            }
            Key.DirectionDown -> last
            else -> false
        }
    }
