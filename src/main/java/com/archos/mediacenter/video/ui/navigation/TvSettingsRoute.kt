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
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.ui.tv.TvSettingsScreen
import com.archos.mediacenter.video.ui.tv.TvTextSetting
import com.archos.mediacenter.video.ui.viewmodel.SettingsViewModel
import com.archos.mediacenter.video.utils.AboutPreferences
import com.archos.mediacenter.video.utils.FontsFolderSafPreference
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences.Action as NetworkAction
import com.archos.mediacenter.video.utils.OpenSubtitlesCredentialsDialog
import com.archos.mediacenter.video.utils.SubtitlePreferences
import com.archos.mediacenter.video.utils.TorrentBlocklist
import com.archos.mediacenter.video.utils.TraktPreferences
import com.archos.mediacenter.video.utils.WebUtils

/** Keep activity results and credential entry outside the reusable preference model. */
@Composable
internal fun TvSettingsRoute(model: SettingsViewModel, openClassic: (String?) -> Unit) {
    val activity = LocalActivity.current as FragmentActivity
    val state by model.state.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && SubtitlePreferences.persistFolder(activity, result.data) != null) {
            model.refreshFonts(force = true)
        }
    }
    val torrentFolder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && !NetworkPreferences.saveDirectory(activity, result.data)) {
            Toast.makeText(activity, R.string.file_access_error, Toast.LENGTH_SHORT).show()
        }
    }
    var editingBlocklist by rememberSaveable { mutableStateOf(false) }
    if (editingBlocklist) {
        TvTextSetting(
            title = stringResource(R.string.torrent_blocklist_url),
            initial = state.torrent.blocklistUrl,
            url = true,
            onDismiss = { editingBlocklist = false },
            onSave = { url ->
                editingBlocklist = false
                TorrentBlocklist.refresh(activity, url) { model.refreshBlocklist() }
            }
        )
    }
    val debugClicks = remember { MetadataPreferences.DebugClicks() }
    TvSettingsScreen(
        state = state,
        setEnabled = { setting, enabled ->
            model.setEnabled(setting, enabled)
            if (setting == SettingsToggle.EXPORT_NFO) debugClicks.onClick(activity)
        },
        select = model::select,
        leaveAdvanced = model::leaveAdvanced,
        setDownloads = model::setDownloads,
        runMetadata = { it.perform(activity) },
        openStore = { AboutPreferences.openStore(activity) },
        openLink = { WebUtils.openWebLink(activity, it) },
        onOpenTrakt = model::openTrakt,
        runTrakt = { action -> TraktPreferences.perform(activity, action, state.trakt) },
        onOpenNetwork = model::refreshBlocklist,
        runNetwork = { action ->
            when (action) {
                NetworkAction.CREDENTIALS -> activity.startActivity(NetworkPreferences.credentialsIntent(activity))
                NetworkAction.RESCAN -> NetworkPreferences.rescan(activity)
                NetworkAction.FOLDER -> torrentFolder.launch(NetworkPreferences.folderIntent(activity))
                NetworkAction.BLOCKLIST -> editingBlocklist = true
            }
        },
        openAccount = {
            val fragments = activity.supportFragmentManager
            val tag = OpenSubtitlesCredentialsDialog::class.java.name
            if (!fragments.isStateSaved && fragments.findFragmentByTag(tag) == null) {
                OpenSubtitlesCredentialsDialog().show(fragments, tag)
            }
        },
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
        onOpenSubtitles = { model.refreshFonts() },
        openClassic = openClassic
    )
}
