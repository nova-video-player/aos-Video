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

import android.content.Context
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
import com.archos.filecorelibrary.sshj.SshjUtils
import com.archos.mediacenter.filecoreextension.UriUtils
import com.archos.mediacenter.video.leanback.filebrowsing.ListingActivity
import com.archos.mediacenter.video.leanback.network.NetworkServerCredentialsDialog
import com.archos.mediacenter.video.leanback.network.NetworkShortcutDetailsActivity
import com.archos.mediacenter.video.leanback.network.NetworkShortcutDetailsFragment
import com.archos.mediacenter.video.leanback.network.rescan.RescanActivity
import com.archos.mediacenter.video.ui.data.NetworkEntry
import com.archos.mediacenter.video.ui.tv.TvNetworkRootScreen
import com.archos.mediacenter.video.ui.viewmodel.NetworkRootViewModel

/** Keep the same protocol routing and shortcut payloads as the existing browser. */
internal fun networkListing(context: Context, uri: Uri, name: String, connected: Boolean = false): Intent {
    // ListingActivity reads the SSH backend preference synchronously. Application startup
    // normally initializes its context on a worker, which may still be running.
    if (uri.scheme == "sftp") SshjUtils.getInstance(context.applicationContext)
    return Intent(context, ListingActivity.getActivityForUri(uri)).apply {
        putExtra(ListingActivity.EXTRA_ROOT_URI, uri)
        putExtra(ListingActivity.EXTRA_ROOT_NAME, name)
        if (connected) putExtra(ListingActivity.EXTRA_CREDENTIALS_JUST_PROVIDED, true)
    }
}

internal fun manualListing(context: Context, type: Int, address: String, port: Int, path: String): Intent {
    val uri = Uri.parse(NetworkServerCredentialsDialog.buildCredentialUri(
        UriUtils.getTypeUri(type), address, port, path
    ))
    val name = FileUtils.getName(uri).takeUnless { it.isNullOrBlank() } ?: NetworkHost.uriHost(uri)
    return networkListing(context, uri, name, connected = true)
}

@Composable
internal fun TvNetworkRootRoute(model: NetworkRootViewModel) {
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
    val listener = remember(activity) {
        NetworkServerCredentialsDialog.onConnectClickListener { _, path, _, port, type, address, _ ->
            activity.startActivity(manualListing(activity, type, address, port, path))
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
            is NetworkEntry.Saved -> activity.startActivity(Intent(activity, NetworkShortcutDetailsActivity::class.java)
                .putExtra(NetworkShortcutDetailsFragment.EXTRA_SHORTCUT, entry.shortcut))
            is NetworkEntry.Server -> activity.startActivity(networkListing(activity, entry.uri, entry.name))
        }
    }
}
