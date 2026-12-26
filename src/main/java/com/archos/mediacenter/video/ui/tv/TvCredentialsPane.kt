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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.viewmodel.CredentialsViewModel

@Composable
internal fun TvCredentialsPane(onExit: () -> Unit, model: CredentialsViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val login = state.selected
    val backKey = if (LocalLayoutDirection.current == LayoutDirection.Rtl) KeyEvent.KEYCODE_DPAD_RIGHT
        else KeyEvent.KEYCODE_DPAD_LEFT
    var deleting by remember(login) { mutableStateOf(false) }
    fun back() {
        when {
            state.busy -> Unit
            deleting -> deleting = false
            state.editing -> model.cancelEdit()
            else -> onExit()
        }
    }
    BackHandler { back() }
    LaunchedEffect(model) { model.refresh() }
    Column(Modifier.fillMaxWidth().onKeyEvent {
        val key = it.nativeKeyEvent
        if (key.keyCode != backKey) return@onKeyEvent false
        if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) back()
        true
    }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (state.failed) SettingsMessage(stringResource(R.string.error))
        if (state.busy) SettingsMessage(stringResource(R.string.loading))
        if (login == null) {
            val anchor = remember { FocusRequester() }
            if (state.entries.isEmpty()) {
                if (!state.busy) {
                    if (!state.failed) SettingsMessage(stringResource(R.string.no_saved_passwords))
                    SettingsButton(stringResource(if (state.failed) R.string.refresh else R.string.tv_settings_back),
                        anchor, onClick = if (state.failed) model::refresh else onExit)
                    LaunchedEffect(Unit) { anchor.requestFocus() }
                }
            } else {
                val list = rememberLazyListState(initialFirstVisibleItemIndex = state.index)
                var entered by remember { mutableStateOf(false) }
                LazyColumn(Modifier.settingsFocusGroup(), state = list,
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(state.entries) { i, entry ->
                        SettingsButton(entry.server, anchor.takeIf { i == state.index },
                            summary = entry.account, showArrow = true, onClick = { model.edit(i) })
                        if (i == state.index && !entered) {
                            LaunchedEffect(Unit) { entered = anchor.requestFocus() }
                        }
                    }
                }
            }
        } else {
            // Keep the draft across a cancelled deletion, but never in saved instance state.
            var username by remember(login) { mutableStateOf(login.username) }
            var password by remember(login) { mutableStateOf(model.password()) }
            val name = remember { FocusRequester() }
            val remove = remember { FocusRequester() }
            var returnToDelete by remember(login) { mutableStateOf(false) }
            if (deleting) {
                TvSettingConfirmation(login.server + "\n" + stringResource(R.string.confirm_delete),
                    stringResource(R.string.delete), ::back, focusCancel = true) {
                    deleting = false
                    model.delete()
                }
            } else {
                Column(Modifier.settingsPane(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsMessage(login.server)
                    LoginFields(name, username, password, { username = it }, { password = it })
                    SettingsButton(stringResource(R.string.save_password), null, enabled = username.isNotBlank()) {
                        model.save(username, password)
                    }
                    SettingsButton(stringResource(android.R.string.cancel), null, onClick = ::back)
                    SettingsButton(stringResource(R.string.delete), remove) {
                        returnToDelete = true
                        deleting = true
                    }
                }
                LaunchedEffect(Unit) {
                    if (returnToDelete) remove.requestFocus() else name.requestFocus()
                }
            }
        }
    }
}

@Composable
private fun LoginFields(
    name: FocusRequester,
    username: String,
    password: String,
    onUsername: (String) -> Unit,
    onPassword: (String) -> Unit
) {
    val secret = remember { FocusRequester() }
    val show = remember { FocusRequester() }
    var reveal by remember { mutableStateOf(false) }
    TvSettingField(username, name, onUsername, stringResource(R.string.ssh_username)) {
        secret.requestFocus()
    }
    TvSettingField(password, secret, onPassword, stringResource(R.string.ssh_password),
        KeyboardType.Password, masked = !reveal) {
        show.requestFocus()
    }
    SettingsButton(stringResource(R.string.samba_show_password), show, checked = reveal) { reveal = !reveal }
}

@Composable
internal fun TvOpenSubtitlesPane(initial: String, onExit: () -> Unit, save: suspend (String, String) -> Int) {
    // Pre-fill only the name. The password draft lives only while the pane is open.
    var username by remember { mutableStateOf(initial) }
    var password by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val name = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    Column(Modifier.settingsPane(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (running) {
            SettingsMessage(stringResource(R.string.loading))
        } else {
            error?.let { SettingsMessage(stringResource(it)) }
            LoginFields(name, username, password, { username = it; error = null }, { password = it; error = null })
            SettingsButton(stringResource(R.string.save_password), null,
                enabled = username.isNotBlank() && password.isNotBlank()) { running = true }
        }
        SettingsButton(stringResource(android.R.string.cancel), cancel, onClick = onExit)
    }
    LaunchedEffect(running) {
        if (running) {
            cancel.requestFocus()
            val result = save(username, password)
            if (result == R.string.opensubtitles_summary_credentials_verified) onExit() else {
                error = result
                running = false
            }
        } else name.requestFocus()
    }
}
