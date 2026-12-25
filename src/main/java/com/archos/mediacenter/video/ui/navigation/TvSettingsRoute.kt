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
package com.archos.mediacenter.video.ui.navigation

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.SettingsChoice
import com.archos.mediacenter.video.ui.data.SettingsFiles
import com.archos.mediacenter.video.ui.tv.TvWebViewer
import com.archos.mediacenter.video.ui.tv.TvSettingsScreen
import com.archos.mediacenter.video.ui.viewmodel.SettingsViewModel
import com.archos.mediacenter.video.utils.AboutPreferences
import com.archos.mediacenter.video.utils.FontsFolderSafPreference
import com.archos.mediacenter.video.utils.NetworkPreferences
import com.archos.mediacenter.video.utils.SubtitlePreferences
import com.archos.mediacenter.video.utils.TraktPreferences
import java.io.File

/** Keep activity results and credential entry outside the reusable preference model. */
@Composable
internal fun TvSettingsRoute(model: SettingsViewModel) {
    val activity = LocalActivity.current as FragmentActivity
    val state by model.state.collectAsStateWithLifecycle()
    DisposableEffect(activity, model) {
        onDispose { if (!activity.isChangingConfigurations) model.traktLogin.cancel() }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && SubtitlePreferences.persistFolder(activity, result.data) != null) {
            model.refreshFonts(force = true)
        }
    }
    val screens = rememberSaveableStateHolder()
    var link by rememberSaveable { mutableStateOf<String?>(null) }
    val page = link
    if (page != null) {
        TvWebViewer(page) { link = null }
        return
    }
    screens.SaveableStateProvider("preferences") {
        TvSettingsScreen(
            state = state,
            setEnabled = model::setEnabled,
            select = { choice, value ->
                val saved = model.select(choice, value)
                if (saved && choice == SettingsChoice.UI_LANGUAGE) activity.recreate()
            },
            leaveAdvanced = model::leaveAdvanced,
            setDownloads = model::setDownloads,
            runMetadata = { it.perform(activity) },
            openStore = { AboutPreferences.openStore(activity) },
            openLink = { link = it },
            onOpenTrakt = model::openTrakt,
            traktLogin = model.traktLogin,
            runTrakt = { action -> TraktPreferences.perform(activity, action, state.trakt) },
            onOpenNetwork = model::refreshBlocklist,
            rescanStorage = { NetworkPreferences.rescan(activity) },
            files = remember(activity) { SettingsFiles(activity) },
            shareDiagnostics = { activity.shareDiagnostics(it) },
            updateBlocklist = model::updateBlocklist,
            saveAccount = model::saveAccount,
            chooseFontsFolder = {
                val intent = FontsFolderSafPreference.createPickerIntent(activity)
                val launched = try {
                    intent?.let { folderPicker.launch(it) } != null
                } catch (_: ActivityNotFoundException) {
                    false
                }
                if (!launched) {
                    Toast.makeText(activity, R.string.no_folder_picker_available, Toast.LENGTH_LONG).show()
                    model.refreshFonts()
                }
            },
            onOpenSubtitles = { model.refreshFonts() }
        )
    }
}

internal fun Activity.diagnosticIntent(archive: File): Intent {
    val uri = FileProvider.getUriForFile(this, "$packageName.provider", archive)
    return Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_EMAIL, arrayOf("software+video_db@courville.org"))
        putExtra(Intent.EXTRA_SUBJECT, getString(R.string.zipped_library_mail_subject))
        putExtra(Intent.EXTRA_TEXT, getString(R.string.zipped_library_mail_text))
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private fun Activity.shareDiagnostics(archive: File): Boolean = try {
    startActivity(diagnosticIntent(archive))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
} catch (_: IllegalArgumentException) {
    false
}
