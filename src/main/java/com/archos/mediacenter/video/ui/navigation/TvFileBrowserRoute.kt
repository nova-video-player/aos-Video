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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Environment
import android.os.IBinder
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.archos.filecorelibrary.NetworkHost
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase
import com.archos.mediacenter.filecoreextension.UriUtils
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.FileManagerService
import com.archos.mediacenter.video.browser.dialogs.Paste
import com.archos.mediacenter.video.leanback.network.NetworkServerCredentialsDialog
import com.archos.mediacenter.video.leanback.network.NetworkShortcutDetailsActivity
import com.archos.mediacenter.video.leanback.network.NetworkShortcutDetailsFragment
import com.archos.mediacenter.video.leanback.network.rescan.RescanActivity
import com.archos.mediacenter.video.ui.ModernMainActivity
import com.archos.mediacenter.video.ui.data.*
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.tv.TvFileBrowserScreen
import com.archos.mediacenter.video.ui.viewmodel.FileBrowserViewModel
import com.archos.mediacenter.video.utils.PlayUtils

internal const val ROUTE_FILES = "files"

internal fun NavController.browse(root: BrowserFolder) {
    // Network paths may contain slashes, hashes and arbitrary Unicode. Keep them out of routes.
    if (currentDestination?.route == ROUTE_FILES) return
    navigate(ROUTE_FILES)
    currentBackStackEntry?.savedStateHandle?.apply {
        set("sourceUri", root.uri)
        set("sourceName", root.name)
    }
}

@Composable
internal fun NovaNavigation.TvFileBrowserRoute(
    entry: NavBackStackEntry,
    nav: NavController,
    openItem: (HomeVideoItem) -> Unit
) {
    val activity = LocalActivity.current as ModernMainActivity
    val model: FileBrowserViewModel = viewModel(entry)
    val state by model.state.collectAsStateWithLifecycle()
    val root = remember(entry) {
        val uri = entry.savedStateHandle.get<Uri>("sourceUri")
        if (uri == null) internalStorage(activity)
        else BrowserFolder(uri, entry.savedStateHandle.get<String>("sourceName").orEmpty())
    }
    LifecycleResumeEffect(model) {
        model.start(root)
        model.resume()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.failure) {
        if (state.failure) {
            Toast.makeText(activity, R.string.error, Toast.LENGTH_SHORT).show()
            model.dismissFailure()
        }
    }
    val credentials = rememberConnectionDialog(activity, model)
    val copies = remember(activity) { BrowserCopy(activity) }
    DisposableEffect(copies) { onDispose { copies.release() } }
    TvFileBrowserScreen(state, model, exit = { nav.popBackStack() }) { action, files ->
        val file = files.singleOrNull()
        when (action) {
            FileAction.OPEN -> file?.let { PlayUtils.openAnyFile(it.file, activity) }
            FileAction.DETAILS -> if (file != null) {
                val card = file.card
                if (card != null) openItem(card) else nav.navigate(detailsRoute(-1L))
                // Playback URLs can differ from library paths (UPnP). Pass a compact
                // source descriptor to this details entry only, never in the route.
                nav.currentBackStackEntry?.savedStateHandle?.set(EXPLORER_SOURCE, file.detailsSource())
            }
            FileAction.REFRESH -> model.refresh()
            FileAction.CONNECTION -> credentials(state.folder)
            FileAction.SCHEDULE -> activity.startActivity(Intent(activity, RescanActivity::class.java))
            FileAction.MANAGE -> state.options?.saved?.let {
                activity.startActivity(Intent(activity, NetworkShortcutDetailsActivity::class.java)
                    .putExtra(NetworkShortcutDetailsFragment.EXTRA_SHORTCUT, it.shortcut))
            }
            FileAction.COPY -> copies.copy(files)
            FileAction.DELETE -> activity.deleteBrowserFiles(files.map { it.uri }) {
                model.select(null)
                model.refresh()
            }
            else -> model.change(action, files)
        }
    }
}

@Composable
private fun rememberConnectionDialog(activity: FragmentActivity, model: FileBrowserViewModel): (BrowserFolder) -> Unit {
    val manager = activity.supportFragmentManager
    val tag = "explorer-credentials"
    fun dialog() = manager.findFragmentByTag(tag) as? NetworkServerCredentialsDialog
    val listener = remember(model) {
        NetworkServerCredentialsDialog.onConnectClickListener { _, path, _, port, type, address, _ ->
            val next = manualFolder(type, address, port, path)
            if (next.uri == model.state.value.folder.uri) model.refresh() else model.enter(next)
        }
    }
    DisposableEffect(manager) {
        dialog()?.setOnConnectClickListener(listener)
        onDispose { dialog()?.setOnConnectClickListener(null) }
    }
    return { folder ->
        if (!manager.isStateSaved && dialog() == null) {
            val uri = folder.uri
            val credential = NetworkCredentialsDatabase.getInstance().getCredential(uri.toString())
            NetworkServerCredentialsDialog().apply {
                arguments = bundleOf(
                    NetworkServerCredentialsDialog.REMOTE to NetworkHost.host(uri),
                    NetworkServerCredentialsDialog.PORT to NetworkHost.port(uri),
                    NetworkServerCredentialsDialog.PATH to uri.path.orEmpty(),
                    NetworkServerCredentialsDialog.TYPE to UriUtils.getUriType(uri),
                    NetworkServerCredentialsDialog.USERNAME to credential?.username.orEmpty()
                )
                setOnConnectClickListener(listener)
                show(manager, tag)
            }
        }
    }
}

/** Reuse the phone copy service and its progress/cancel dialog. */
private class BrowserCopy(private val activity: FragmentActivity) : ServiceConnection {
    private var bound = false
    private var pending = emptyList<BrowserFile>()
    private var progress: Paste? = null

    fun copy(files: List<BrowserFile>) {
        pending = files
        if (bound) FileManagerService.fileManagerService?.let { start(it) }
        else {
            bound = activity.bindService(Intent(activity, FileManagerService::class.java), this, Context.BIND_AUTO_CREATE)
            if (!bound) Toast.makeText(activity, R.string.error, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        if (bound && !activity.isDestroyed) start((binder as FileManagerService.FileManagerServiceBinder).service)
    }

    private fun start(service: FileManagerService) {
        if (pending.isEmpty()) return
        if (!service.isPastingInProgress) {
            val target = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            service.copy(pending.map { it.file }, Uri.fromFile(target))
        } else Toast.makeText(activity, R.string.error, Toast.LENGTH_SHORT).show()
        pending = emptyList()
        progress = Paste(activity).apply { show() }
    }

    override fun onServiceDisconnected(name: ComponentName) { release() }

    fun release() {
        progress?.dismiss()
        progress = null
        if (bound) activity.unbindService(this)
        bound = false
    }
}
