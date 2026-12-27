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
package com.archos.mediacenter.video.ui.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.archos.filecorelibrary.ExtStorageManager
import com.archos.filecorelibrary.FileUtils
import com.archos.mediacenter.utils.BlacklistedDbAdapter
import com.archos.mediacenter.utils.ShortcutDbAdapter
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.ShortcutDb
import com.archos.mediaprovider.ArchosMediaIntent
import com.archos.mediaprovider.NetworkScanner
import com.archos.mediaprovider.video.Blacklist
import com.archos.mediaprovider.video.VideoStoreImportService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class FileAction(val label: Int) {
    OPEN(R.string.open_indexed_folder),
    DETAILS(R.string.explorer_details),
    SELECT(R.string.multiple_selection),
    WATCH(R.string.mark_as_watched),
    UNWATCH(R.string.mark_as_not_watched),
    INDEX(R.string.video_browser_index_file),
    UNINDEX(R.string.video_browser_unindex_file),
    COPY(R.string.copy_on_device_multi),
    DELETE(R.string.delete),
    REFRESH(R.string.refresh),
    CONNECTION(R.string.explorer_connection),
    SHORTCUT(R.string.add_ssh_shortcut),
    MANAGE(R.string.explorer_manage),
    INCLUDE(R.string.add_to_indexed_folders),
    EXCLUDE(R.string.remove_from_indexed_folders),
    SCAN(R.string.network_reindex),
    SCHEDULE(R.string.tv_network_rescan_settings)
}

// Use the original share URI. A UPnP streaming URL is not a copyable file.
internal fun Uri?.canDownload(): Boolean =
    this != null && FileUtils.isNetworkShare(this) && !scheme.equals("upnp", ignoreCase = true)

/** A batch command must apply to the entire selection. Never silently delete a subset. */
internal fun fileActions(files: List<BrowserFile>, selecting: Boolean): List<FileAction> = buildList {
    if (files.isEmpty()) return@buildList
    val single = files.singleOrNull()
    if (!selecting && single != null) {
        add(if (single.video == null) FileAction.OPEN else FileAction.DETAILS)
        if (!single.directory) add(FileAction.SELECT)
    }
    if (files.any { it.directory }) return@buildList
    if (files.all { it.indexed }) {
        if (files.any { !it.watched }) add(FileAction.WATCH)
        if (files.any { it.watched }) add(FileAction.UNWATCH)
        add(FileAction.UNINDEX)
    } else if (files.all { it.video != null && it.matched && !it.indexed }) add(FileAction.INDEX)
    if (files.all { it.file.isRemote && it.uri.canDownload() }) add(FileAction.COPY)
    if (files.all { it.video != null && it.writable && it.video.locationSupportsDelete() }) add(FileAction.DELETE)
}

internal data class FolderOptions(
    val actions: List<FileAction>,
    val saved: NetworkEntry.Saved? = null,
    val volumes: List<BrowserFolder> = emptyList()
)

internal fun internalStorage(context: Context) = BrowserFolder(
    Uri.fromFile(Environment.getExternalStorageDirectory()).buildUpon().appendPath("").build(),
    context.getString(R.string.internal_storage)
)

internal class FileBrowserActions(private val app: Context) {
    private val details = VideoDetailsRepository(app)

    suspend fun apply(action: FileAction, file: BrowserFile) {
        val video = requireNotNull(file.video)
        when (action) {
            FileAction.WATCH, FileAction.UNWATCH ->
                if (file.watched != (action == FileAction.WATCH)) details.toggleWatched(video)
            FileAction.INDEX -> details.indexVideo(video)
            FileAction.UNINDEX -> details.unindexVideo(video)
            else -> error("Unsupported library operation")
        }
    }

    // Only inspect mounted storage and non-indexed shortcuts when opening Folder options.
    suspend fun options(folder: BrowserFolder, hasContent: Boolean) = withContext(Dispatchers.IO) {
        val actions = mutableListOf(FileAction.REFRESH)
        val path = folder.uri.toString().trimEnd('/')
        if (folder.local) {
            val volumes = storageRoots()
            if (folder.uri.scheme == "file" && volumes.none { it.uri.toString().trimEnd('/') == path }) {
                val excluded = mutableSetOf<String>()
                BlacklistedDbAdapter.VIDEO.queryAllBlacklisteds(app)?.use { c ->
                    val col = c.getColumnIndexOrThrow(BlacklistedDbAdapter.KEY_PATH)
                    while (c.moveToNext()) c.getString(col)?.let { excluded.add(it.trimEnd('/')) }
                }
                if (path in excluded) actions.add(FileAction.INCLUDE)
                else if (excluded.none { path.startsWith(it + "/") }) actions.add(FileAction.EXCLUDE)
            }
            return@withContext FolderOptions(actions, volumes = volumes.filter { it.uri != folder.uri })
        }

        val upnp = folder.uri.scheme == "upnp"
        if (!upnp) actions.add(FileAction.CONNECTION)
        val folders = NetworkRootRepository(app).folders()
        val known = folders.indexed + folders.shortcuts
        val saved = known.firstOrNull { it.shortcut.uri.toString().trimEnd('/') == path }
        val nested = known.any { path.startsWith(it.shortcut.uri.toString().trimEnd('/') + "/") }
        if (saved != null) {
            actions.add(FileAction.MANAGE)
        } else if (!nested && hasContent && (!upnp || folder.uri.pathSegments.size > 1)) {
            actions.add(FileAction.SHORTCUT)
            actions.add(FileAction.INCLUDE)
        }
        actions.add(FileAction.SCHEDULE)
        FolderOptions(actions, saved)
    }

    private fun storageRoots(): List<BrowserFolder> = buildList {
        add(internalStorage(app))
        val manager = ExtStorageManager.getExtStorageManager()
        val mounts = manager.extSdcards + manager.extUsbStorages + manager.extOtherStorages
        for (path in mounts.distinct()) {
            val name = manager.getVolumeLabel(path)?.takeIf { it.isNotBlank() }
                ?: manager.getVolumeDesc(path)?.takeIf { it.isNotBlank() } ?: File(path).name
            add(BrowserFolder(Uri.fromFile(File(path)), name))
        }
    }

    suspend fun changeFolder(folder: BrowserFolder, action: FileAction) = withContext(Dispatchers.IO) {
        val uri = folder.uri
        val path = uri.toString()
        if (folder.local) {
            val db = BlacklistedDbAdapter.VIDEO
            when (action) {
                FileAction.INCLUDE -> check(db.deleteBlacklisted(app, path))
                FileAction.EXCLUDE -> check(db.addBlacklisted(app, BlacklistedDbAdapter.Blacklisted(path)))
                else -> error("Unsupported local operation")
            }
            Blacklist.updateBlacklisteds()
            app.startService(Intent(app, VideoStoreImportService::class.java)
                .setAction(ArchosMediaIntent.ACTION_VIDEO_SCANNER_METADATA_UPDATE).setData(uri))
        } else when (action) {
            FileAction.SHORTCUT -> check(ShortcutDb.STATIC.insertShortcut(app, uri, folder.name, path))
            FileAction.INCLUDE -> {
                check(ShortcutDbAdapter.VIDEO.addShortcut(app, ShortcutDbAdapter.Shortcut(folder.name, path, path)))
                NetworkScanner.scanVideos(app, uri)
            }
            FileAction.SCAN -> NetworkScanner.scanVideos(app, uri)
            else -> error("Unsupported network operation")
        }
    }
}
