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

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.archos.filecorelibrary.FileUtils
import com.archos.filecorelibrary.NetworkHost
import com.archos.mediacenter.filecoreextension.UriUtils
import com.archos.mediacenter.video.leanback.network.NetworkServerCredentialsDialog
import com.archos.mediacenter.video.leanback.network.rescan.RescanActivity
import com.archos.mediacenter.video.ui.data.BrowserFolder
import com.archos.mediacenter.video.ui.data.NetworkEntry
import com.archos.mediacenter.video.ui.tv.TvNetworkRootScreen
import com.archos.mediacenter.video.ui.viewmodel.NetworkRootViewModel

internal fun manualFolder(type: Int, address: String, port: Int, path: String): BrowserFolder {
    val uri = Uri.parse(NetworkServerCredentialsDialog.buildCredentialUri(
        UriUtils.getTypeUri(type), address, port, path
    ))
    val name = FileUtils.getName(uri).takeUnless { it.isNullOrBlank() } ?: NetworkHost.uriHost(uri)
    return BrowserFolder(uri, name.orEmpty())
}

@Composable
internal fun TvNetworkRootRoute(model: NetworkRootViewModel, browse: (BrowserFolder) -> Unit) {
    val activity = LocalActivity.current as FragmentActivity
    val owner = LocalLifecycleOwner.current
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(owner, model) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.discover() }
    }
    LaunchedEffect(owner, model) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.refreshFolders() }
    }

    // The existing dialog validates and stores the credentials. No password goes into
    // the navigation arguments, listing intent or saved Compose state.
    val manager = activity.supportFragmentManager
    val tag = NetworkServerCredentialsDialog::class.java.name
    val open by androidx.compose.runtime.rememberUpdatedState(browse)
    val listener = remember(activity) {
        NetworkServerCredentialsDialog.onConnectClickListener { _, path, _, port, type, address, _ ->
            open(manualFolder(type, address, port, path))
        }
    }
    fun dialog() = manager.findFragmentByTag(tag) as? NetworkServerCredentialsDialog
    DisposableEffect(manager) {
        dialog()?.setOnConnectClickListener(listener)
        onDispose { dialog()?.setOnConnectClickListener(null) }
    }
    TvNetworkRootScreen(state) { entry ->
        when (entry) {
            NetworkEntry.Connect -> if (!manager.isStateSaved && dialog() == null) {
                NetworkServerCredentialsDialog().apply {
                    setOnConnectClickListener(listener)
                    show(manager, tag)
                }
            }
            NetworkEntry.Rescan -> activity.startActivity(Intent(activity, RescanActivity::class.java))
            is NetworkEntry.Saved -> browse(BrowserFolder(entry.shortcut.uri, entry.shortcut.name.orEmpty()))
            is NetworkEntry.Server -> browse(BrowserFolder(entry.uri, entry.name))
        }
    }
}
