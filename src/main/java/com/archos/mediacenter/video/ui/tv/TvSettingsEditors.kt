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
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.NovaTheme

@Composable
internal fun TvSettingConfirmation(
    summary: String?,
    action: String,
    onCancel: () -> Unit,
    focusCancel: Boolean = false,
    onConfirm: () -> Unit
) {
    Column(Modifier.settingsPane(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!summary.isNullOrBlank()) SettingsMessage(summary)
        TvConfirmationButtons(action, onCancel, focusCancel, onConfirm)
    }
}

/** Focus the selected action unless a sensitive or bulk operation needs a deliberate move from Cancel. */
@Composable
internal fun TvConfirmationButtons(action: String, onCancel: () -> Unit, focusCancel: Boolean, onConfirm: () -> Unit) {
    val initial = remember { FocusRequester() }
    SettingsButton(stringResource(android.R.string.cancel), initial.takeIf { focusCancel }, onClick = onCancel)
    SettingsButton(action, initial.takeUnless { focusCancel }, onClick = onConfirm)
    LaunchedEffect(focusCancel) { initial.requestFocus() }
}

@Composable
internal fun SettingsMessage(text: String) {
    Text(text, color = NovaTheme.colors.onSurface, fontSize = 16.sp, lineHeight = 21.sp,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
}

/** Let the input handle cursor movement before consuming horizontal keys at its boundary. */
@Composable
internal fun TvSettingField(
    value: String,
    focus: FocusRequester,
    onChange: (String) -> Unit,
    label: String? = null,
    type: KeyboardType = KeyboardType.Text,
    masked: Boolean = false,
    onDone: () -> Unit
) {
    val colors = NovaTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(9.dp)
    var focused by remember { mutableStateOf(false) }
    // A remote should be able to traverse the whole form without summoning the IME.
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(editing) { if (editing) keyboard?.show() }
    fun finish() {
        keyboard?.hide()
        onDone()
    }
    Column(Modifier.fillMaxWidth().background(colors.surface, shape)
        .then(if (focused) Modifier.border(2.dp, colors.focusBorder, shape) else Modifier)
        .onKeyEvent {
            val code = it.nativeKeyEvent.keyCode
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        }.padding(horizontal = 13.dp, vertical = 9.dp)) {
        if (label != null) Text(label, color = colors.textSecondary, fontSize = 13.sp)
        BasicTextField(
            value = value, onValueChange = { onChange(it.replace("\n", "").replace("\r", "")) },
            readOnly = !editing,
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                .onFocusChanged {
                    focused = it.isFocused
                    if (!focused) editing = false
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        editing = true
                    }
                }
                .onPreviewKeyEvent {
                    val key = it.nativeKeyEvent
                    when (key.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) finish()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (key.action == KeyEvent.ACTION_UP) {
                                if (editing) keyboard?.show() else editing = true
                            }
                            true
                        }
                        else -> false
                    }
                },
            singleLine = type != KeyboardType.Uri,
            maxLines = if (type == KeyboardType.Uri) 4 else 1,
            textStyle = TextStyle(color = colors.onSurface, fontSize = 18.sp),
            cursorBrush = SolidColor(colors.onSurface),
            visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Done,
                autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onDone = { finish() })
        )
    }
}

@Composable
internal fun TvNumberEditor(initial: String, summary: String?, onCancel: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    val save = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    Column(Modifier.settingsPane(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (summary != null) SettingsMessage(summary)
        TvSettingField(text, field, {
            if (it.isEmpty() || (it.all(Char::isDigit) && it.toIntOrNull() != null)) text = it
        }, type = KeyboardType.Number) {
            if (text.isEmpty()) cancel.requestFocus() else save.requestFocus()
        }
        SettingsButton(stringResource(android.R.string.ok), save, enabled = text.isNotEmpty(), onClick = { onSave(text) })
        SettingsButton(stringResource(android.R.string.cancel), cancel, onClick = onCancel)
    }
    LaunchedEffect(Unit) { field.requestFocus() }
}

@Composable
internal fun TvBlocklistEditor(initial: String, onExit: () -> Unit, update: suspend (String) -> Int) {
    var url by remember { mutableStateOf(initial) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val field = remember { FocusRequester() }
    val refresh = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    Column(Modifier.settingsPane(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (running) {
            SettingsMessage(stringResource(R.string.loading))
        } else {
            TvSettingField(url, field, {
                url = it
                error = null
            }, type = KeyboardType.Uri) {
                if (url.isBlank()) cancel.requestFocus() else refresh.requestFocus()
            }
            error?.let { SettingsMessage(stringResource(it)) }
            SettingsButton(stringResource(R.string.refresh), refresh, enabled = url.isNotBlank()) { running = true }
        }
        SettingsButton(stringResource(android.R.string.cancel), cancel, onClick = onExit)
    }
    // Back or Cancel removes this pane, cancelling the staged download before replacement.
    LaunchedEffect(running) {
        if (running) {
            cancel.requestFocus()
            val result = update(url)
            if (result == R.string.blocklist_success) onExit() else {
                error = result
                running = false
            }
        } else if (url.isNotBlank()) refresh.requestFocus() else field.requestFocus()
    }
}
