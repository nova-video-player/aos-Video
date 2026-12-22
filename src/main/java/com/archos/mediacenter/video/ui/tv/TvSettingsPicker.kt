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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.archos.mediacenter.video.ui.data.SettingOption
import com.archos.mediacenter.video.ui.theme.NovaTheme

/** Enter on the saved option, or the first available alternative if the output changed. */
@Composable
internal fun TvSettingsPicker(options: List<SettingOption>, selected: String, onSelect: (String) -> Unit) {
    val index = options.indexOfFirst { it.value == selected && it.disabledReason == null }
        .takeIf { it >= 0 } ?: options.indexOfFirst { it.disabledReason == null }
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
    var entered by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxWidth().settingsFocusGroup(), state = list,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        itemsIndexed(options, key = { _, option -> option.value }) { i, option ->
            SettingsButton(
                title = option.label, radio = option.value == selected, summary = option.disabledReason,
                enabled = option.disabledReason == null, requester = focus.takeIf { i == index },
                onClick = { onSelect(option.value) }
            )
            // A long list may compose its saved row only after the first layout pass.
            if (i == index && !entered) {
                LaunchedEffect(Unit) { entered = focus.requestFocus() }
            }
        }
    }
}

/** Changes stay local until OK on the confirmation button. Back discards the draft. */
@Composable
internal fun TvDownloadLanguages(
    options: List<SettingOption>,
    saved: Set<String>,
    rtl: Boolean,
    onSave: (Set<String>) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf(options.map { it.value }.filter { it in saved }) }
    val confirm = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    val forward = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
    var entered by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().settingsFocusGroup().onPreviewKeyEvent {
            val key = it.nativeKeyEvent
            if (key.keyCode != forward) return@onPreviewKeyEvent false
            if (key.action == KeyEvent.ACTION_DOWN && draft.isNotEmpty()) confirm.requestFocus()
            true
        },
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        SettingsButton(
            title = stringResource(android.R.string.ok) + " (${draft.size})",
            summary = options.filter { it.value in draft }.joinToString(limit = 4, truncated = "…") { it.label },
            enabled = draft.isNotEmpty(), requester = confirm,
            onClick = { onSave(draft.toSet()) }
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            itemsIndexed(options, key = { _, option -> option.value }) { index, option ->
                val checked = option.value in draft
                SettingsButton(
                    title = option.label, checked = checked,
                    requester = first.takeIf { index == 0 },
                    onClick = { draft = if (checked) draft - option.value else draft + option.value }
                )
                if (index == 0 && !entered) {
                    LaunchedEffect(Unit) { entered = first.requestFocus() }
                }
            }
        }
    }
}

/** Bulk operations must require a deliberate move away from Cancel. */
@Composable
internal fun TvConfirmSetting(
    title: String,
    summary: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = NovaTheme.colors
    val cancel = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(420.dp).background(colors.surface, RoundedCornerShape(12.dp))
                .padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, color = colors.onSurface, fontSize = 19.sp)
            if (summary != null) Text(summary, color = colors.textSecondary, fontSize = 15.sp)
            SettingsButton(stringResource(android.R.string.cancel), cancel, onClick = onDismiss)
            SettingsButton(stringResource(android.R.string.ok), null, onClick = onConfirm)
        }
        LaunchedEffect(Unit) { cancel.requestFocus() }
    }
}

@Composable
internal fun TvNumberSetting(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val colors = NovaTheme.colors
    var text by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        val keyboard = LocalSoftwareKeyboardController.current
        val confirm = remember { FocusRequester() }
        fun finishInput() {
            if (text.isNotEmpty()) {
                keyboard?.hide()
                confirm.requestFocus()
            }
        }
        Column(
            Modifier.width(360.dp).background(colors.surface, RoundedCornerShape(12.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, color = colors.onSurface, fontSize = 19.sp)
            BasicTextField(
                value = text,
                onValueChange = { if (it.isEmpty() || (it.all(Char::isDigit) && it.toIntOrNull() != null)) text = it },
                modifier = Modifier.fillMaxWidth().background(colors.background).padding(10.dp).focusRequester(focus)
                    .onPreviewKeyEvent {
                        val key = it.nativeKeyEvent
                        if (key.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return@onPreviewKeyEvent false
                        if (key.action == KeyEvent.ACTION_DOWN) finishInput()
                        true
                    },
                singleLine = true,
                textStyle = TextStyle(color = colors.onSurface, fontSize = 18.sp),
                cursorBrush = SolidColor(colors.onSurface),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { finishInput() })
            )
            SettingsButton(stringResource(android.R.string.ok), confirm, enabled = text.isNotEmpty(), onClick = { onSave(text) })
            SettingsButton(stringResource(android.R.string.cancel), null, onClick = onDismiss)
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
