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
package com.archos.mediacenter.video.utils

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.MediaScannerConnection
import android.os.Environment
import android.widget.Toast
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.ExtStorageManager
import com.archos.filecorelibrary.jcifs.JcifsUtils
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import com.archos.mediacenter.video.utils.credentialsmanager.CredentialsManagerPreferenceActivity
import com.archos.mediascraper.AutoScrapeService
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

/** Network side effects shared by the XML preferences and the TV editor. */
object NetworkPreferences {
    private val log = LoggerFactory.getLogger(NetworkPreferences::class.java)

    enum class Action(val key: String) {
        CREDENTIALS(Classic.KEY_SHARED_FOLDERS),
        RESCAN(Classic.KEY_RESCAN_STORAGE),
        FOLDER(Classic.KEY_TORRENT_PATH),
        BLOCKLIST(Classic.KEY_TORRENT_BLOCKLIST)
    }

    const val PREFER_VPN = "pref_network_prefer_vpn"

    @JvmStatic
    fun visible(key: String, advanced: Boolean) = advanced ||
        (key != Classic.KEY_SMB_DISABLE_TCP_DISCOVERY && key != Classic.KEY_SMB_DISABLE_MDNS_DISCOVERY)

    @JvmStatic
    fun setSwitch(prefs: SharedPreferences, key: String, enabled: Boolean) {
        if (!visible(key, prefs.getBoolean(Classic.KEY_ADVANCED_VIDEO_ENABLED, false))) return
        if (prefs.contains(key) && prefs.getBoolean(key, false) == enabled) return
        // Discovery reads the new flags immediately in start(). Classic's change listener
        // runs before CheckBoxPreference persists, so publish first in both UIs.
        prefs.edit { putBoolean(key, enabled) }
        when (key) {
            Classic.KEY_SMB2, Classic.KEY_SMB_RESOLV -> JcifsUtils.notifyPrefChange()
            Classic.KEY_SMB_DISABLE_TCP_DISCOVERY, Classic.KEY_SMB_DISABLE_UDP_DISCOVERY,
            Classic.KEY_SMB_DISABLE_MDNS_DISCOVERY, PREFER_VPN -> CustomApplication.getSambaDiscovery()?.notifyPrefChange()
        }
    }

    @JvmStatic
    fun credentialsIntent(context: Context) = Intent(context, CredentialsManagerPreferenceActivity::class.java)

    @JvmStatic
    fun downloadDirectory(prefs: SharedPreferences): File {
        val path = prefs.getString(Classic.KEY_TORRENT_PATH, null)
        return path?.let { File(it) } ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    }

    @JvmStatic
    fun folderIntent(context: Context): Intent {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return Intent(context, FolderPicker::class.java)
            .putExtra(FolderPicker.EXTRA_CURRENT_SELECTION, downloadDirectory(prefs).path)
            .putExtra(FolderPicker.EXTRA_DIALOG_TITLE, context.getString(R.string.torrent_path))
    }

    @JvmStatic
    fun saveDirectory(context: Context, data: Intent?): Boolean {
        val path = data?.getStringExtra(FolderPicker.EXTRA_SELECTED_FOLDER) ?: return false
        return saveDownloadFolder(context, File(path))
    }

    internal fun saveDownloadFolder(context: Context, folder: File): Boolean {
        if (!folder.isAbsolute || !folder.isDirectory) return false
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(Classic.KEY_TORRENT_PATH, folder.absolutePath)
        }
        return true
    }

    /** Retry previously unmatched videos only on a deliberate rescan. Keep matched metadata. */
    internal fun retryUnmatched(context: Context) = Intent(context, AutoScrapeService::class.java)
        .setAction(AutoScrapeService.RESCAN_EVERYTHING)
        .putExtra(AutoScrapeService.RESCAN_EVERYTHING, false)
        .putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, true)

    internal fun scanPaths(paths: List<String>): List<String> = paths.mapNotNull { path ->
        val uri = path.toUri()
        when (uri.scheme) {
            null -> path
            "file" -> uri.path
            else -> null
        }
    }.filter { it.startsWith("/") }.distinct()

    internal fun storagePaths(): List<String> {
        val storage = ExtStorageManager.getExtStorageManager()
        return scanPaths(listOf(Environment.getExternalStorageDirectory().absolutePath) +
            storage.extSdcards + storage.extUsbStorages + storage.extOtherStorages)
    }

    @JvmStatic
    fun rescan(activity: FragmentActivity) {
        val app = activity.applicationContext
        activity.lifecycleScope.launch {
            try {
                val paths = withContext(Dispatchers.IO) { storagePaths() }
                MediaScannerConnection.scanFile(app, paths.toTypedArray(), null, null)
                app.startService(retryUnmatched(app))
                Toast.makeText(app, R.string.rescanning, Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                log.warn("Storage rescan failed", e)
                Toast.makeText(app, R.string.error, Toast.LENGTH_LONG).show()
            }
        }
    }
}
