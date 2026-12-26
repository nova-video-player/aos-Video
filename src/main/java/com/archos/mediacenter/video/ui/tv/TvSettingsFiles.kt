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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.BackupCheck
import com.archos.mediacenter.video.ui.data.FolderListing
import com.archos.mediacenter.video.ui.data.SettingsFiles
import com.archos.mediacenter.video.ui.theme.NovaTheme
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
internal fun TvTorrentFolderPane(files: SettingsFiles, saved: String, onExit: () -> Unit) {
    var path by rememberSaveable { mutableStateOf<String?>(saved) }
    var refresh by remember { mutableIntStateOf(0) }
    key(path, refresh) {
        val folder = path?.let(::File)
        var listing by remember { mutableStateOf<FolderListing?>(null) }
        var loading by remember { mutableStateOf(true) }
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            listing = files.list(folder)
            loading = false
        }
        val current = listing
        val storage = stringResource(R.string.storage)
        Column(Modifier.fillMaxWidth().settingsFocusGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (loading) {
                FileProgress(R.string.loading, onExit)
                return@Column
            }
            if (current == null || (folder == null && current.folders.isEmpty())) {
                SettingsMessage(stringResource(R.string.file_access_error) + folder?.let { "\n" + it.path }.orEmpty())
                SettingsButton(if (folder == null) stringResource(android.R.string.cancel) else storage, focus.takeIf { folder != null },
                    onClick = { if (folder == null) onExit() else path = null })
                SettingsButton(stringResource(R.string.trakt_device_auth_retry), focus.takeIf { folder == null },
                    onClick = { refresh++ })
            } else {
                if (folder != null) {
                    val root = requireNotNull(current.root)
                    val parent = folder.parentFile.takeUnless { folder == root }
                    val crumbs = folder.path.removePrefix(root.path).replace("/", "  ›  ")
                    SettingsMessage(root.path + crumbs)
                    SettingsButton(stringResource(R.string.settings_select_folder), focus.takeIf { current.writable },
                        enabled = current.writable, summary = if (!current.writable) stringResource(R.string.settings_read_only) else null,
                        onClick = {
                            if (!saving) {
                                saving = true
                                scope.launch {
                                    if (files.select(folder)) onExit() else listing = null
                                    saving = false
                                }
                            }
                        })
                    SettingsButton("↑  " + (parent?.name ?: storage), focus.takeUnless { current.writable },
                        onClick = { path = parent?.path })
                }
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(current.folders, key = { _, file -> file.path }) { index, child ->
                        val firstRoot = folder == null && index == 0
                        SettingsButton(if (firstRoot) stringResource(R.string.root_storage) else child.name,
                            focus.takeIf { firstRoot }, summary = child.path.takeIf { folder == null }, showArrow = true,
                            onClick = { path = child.path })
                        if (firstRoot) LaunchedEffect(Unit) { focus.requestFocus() }
                    }
                }
                SettingsButton(stringResource(android.R.string.cancel), null, onClick = onExit)
            }
            LaunchedEffect(current) {
                if (folder != null || current?.folders.isNullOrEmpty()) focus.requestFocus()
            }
        }
    }
}

@Composable
private fun FileProgress(message: Int, onExit: () -> Unit) {
    val focus = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = NovaTheme.colors.primary)
        SettingsMessage(stringResource(message))
        SettingsButton(stringResource(android.R.string.cancel), focus, onClick = onExit)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
internal fun TvRestorePane(files: SettingsFiles, onExit: () -> Unit) {
    // A recreated pane must always start with a fresh review, never at the destructive button.
    var result by remember { mutableStateOf<BackupCheck?>(null) }
    var reviewed by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(attempt) { result = files.backup() }
    when (val check = result) {
        null -> FileProgress(R.string.loading, onExit)
        is BackupCheck.Unavailable -> TvSettingConfirmation(stringResource(check.message),
            stringResource(R.string.trakt_device_auth_retry), onExit) {
            result = null
            reviewed = false
            attempt++
        }
        is BackupCheck.Ready -> key(reviewed) {
            val backup = check.backup
            if (!reviewed) {
                val info = listOf(backup.file.name, Formatter.formatFileSize(LocalContext.current, backup.size),
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(backup.modified)))
                TvSettingConfirmation(info.joinToString("   ·   ") + "\n\n" + stringResource(R.string.media_library_import_summary),
                    stringResource(android.R.string.ok), onExit, focusCancel = true) { reviewed = true }
            } else if (submitting) {
                FileProgress(R.string.loading, onExit)
            } else {
                TvSettingConfirmation(stringResource(R.string.settings_restore_warning),
                    stringResource(R.string.media_library_import_button_confirm), onExit, focusCancel = true) {
                    if (!submitting) {
                        submitting = true
                        scope.launch {
                            if (files.restore(backup)) onExit()
                            else result = BackupCheck.Unavailable(R.string.media_library_import_error)
                            submitting = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvDiagnosticsPane(files: SettingsFiles, share: (File) -> Boolean, onExit: () -> Unit) {
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf<File?>(null) }
    var shared by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(Unit) {
        onDispose { if (!shared) archive?.delete() }
    }
    val ready = archive
    when {
        preparing -> FileProgress(R.string.zipping_library_before_mailing, onExit)
        ready != null -> TvSettingConfirmation(stringResource(error ?: R.string.settings_diagnostics_ready),
            stringResource(R.string.settings_share_database), onExit, focusCancel = true) {
            if (share(ready)) {
                shared = true
                onExit()
            } else error = R.string.no_email_installed
        }
        else -> TvSettingConfirmation(stringResource(error ?: R.string.settings_diagnostics_consent),
            stringResource(if (error == null) R.string.settings_prepare_database else R.string.trakt_device_auth_retry),
            onExit, focusCancel = true) {
            if (!preparing) {
                preparing = true
                error = null
                scope.launch {
                    archive = files.diagnosticZip()
                    if (archive == null) error = R.string.file_access_error
                    preparing = false
                }
            }
        }
    }
}
