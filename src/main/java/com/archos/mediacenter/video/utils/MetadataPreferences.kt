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
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.FileUtils
import com.archos.mediacenter.video.BuildConfig
import com.archos.mediacenter.video.R
import com.archos.mediaprovider.VideoDb
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.ScraperTables
import com.archos.mediascraper.AllCollectionScrapeService
import com.archos.mediascraper.AutoScrapeService
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

/** Shared by Classic and TV. Neither entering a section nor focusing a row starts work. */
object MetadataPreferences {
    private val log = LoggerFactory.getLogger(MetadataPreferences::class.java)

    @JvmStatic
    fun showAdult(advanced: Boolean) = advanced && BuildConfig.ADULT_SCRAPE

    @JvmStatic
    fun setAutomatic(context: Context, enabled: Boolean) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val key = AutoScrapeService.KEY_ENABLE_AUTO_SCRAP
        if (prefs.getBoolean(key, true) == enabled) return
        // The worker checks this preference as soon as it starts.
        prefs.edit { putBoolean(key, enabled) }
        if (enabled) AutoScrapeService.startService(context)
    }

    /** Keep the existing diagnostic gesture on the automatic NFO export switch. */
    class DebugClicks {
        private var last: Long? = null
        private var count = 0

        fun triggered(): Boolean {
            val now = SystemClock.elapsedRealtime()
            count = if (last?.let { now - it < 1000 } == true) count + 1 else 1
            last = now
            if (count < 6) return false
            count = 0
            return true
        }

        fun onClick(activity: FragmentActivity) {
            if (!triggered()) return
            AlertDialog.Builder(activity)
                .setMessage(R.string.ask_to_mail_media_DB)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    DebugDbExportDialogFragment().show(activity.supportFragmentManager, "DebugDbExportDialogFragment")
                }
                .setNegativeButton(android.R.string.cancel, null)
                .showWithCancelFocused()
        }
    }

    enum class Action(@StringRes val keyRes: Int) {
        EXPORT_NFO(R.string.nfo_export_manual_prefkey),
        RESCRAPE_ALL(R.string.rescrap_all_prefkey),
        RESCRAPE_MOVIES(R.string.rescrap_all_movies_prefkey),
        RESCRAPE_COLLECTIONS(R.string.rescrap_all_collections_prefkey),
        RECREATE_SORT_TITLES(R.string.recreate_sort_titles_prefkey),
        EXPORT_LIBRARY(R.string.media_library_export_prefkey),
        IMPORT_LIBRARY(R.string.media_library_import_prefkey),
        EXPORT_DATABASE(R.string.db_export_manual_prefkey);

        fun visible(advanced: Boolean) = this != EXPORT_DATABASE || advanced

        fun perform(activity: FragmentActivity) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
            if (!visible(prefs.getBoolean(VideoPreferencesCommon.KEY_ADVANCED_VIDEO_ENABLED, false))) return
            when (this) {
                EXPORT_NFO -> activity.startJob(
                    Intent(activity, AutoScrapeService::class.java).setAction(AutoScrapeService.EXPORT_EVERYTHING),
                    R.string.nfo_export_in_progress)
                RESCRAPE_ALL -> activity.startJob(
                    Intent(activity, AutoScrapeService::class.java).setAction(AutoScrapeService.RESCAN_EVERYTHING)
                        .putExtra(AutoScrapeService.RESCAN_EVERYTHING, true)
                        .putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, false),
                    R.string.rescrap_in_progress)
                RESCRAPE_MOVIES -> activity.startJob(
                    Intent(activity, AutoScrapeService::class.java).setAction(AutoScrapeService.RESCAN_MOVIES)
                        .putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, false),
                    R.string.rescrap_movies_in_progress)
                RESCRAPE_COLLECTIONS -> activity.startJob(
                    Intent(activity, AllCollectionScrapeService::class.java)
                        .setAction(AllCollectionScrapeService.INTENT_RESCRAPE_ALL_COLLECTIONS),
                    R.string.rescrap_collections_in_progress)
                RECREATE_SORT_TITLES -> activity.runLibraryTask(
                    R.string.recreate_sort_titles_in_progress, R.string.recreate_sort_titles_done
                ) { app ->
                    ScraperTables.recreateSortNames(VideoDb.get(app))
                    LoaderUtils.notifyCategoryRowsIfReady(app)
                }
                // Exporting does not stop the scraper. Only the worker should clear its progress flag.
                EXPORT_LIBRARY -> activity.startJob(Intent(activity, MediaLibraryBackupService::class.java)
                    .setAction(MediaLibraryBackupService.ACTION_EXPORT), R.string.media_library_export_in_progress)
                IMPORT_LIBRARY -> activity.showImportDialog()
                EXPORT_DATABASE -> activity.runLibraryTask(R.string.db_export_in_progress) { app ->
                    try {
                        FileUtils.backupDatabase(app, "media.db")
                    } catch (e: Error) {
                        // FileUtils.backupDatabase wraps storage exceptions in Error.
                        throw (e.cause as? Exception ?: e)
                    }
                }
            }
        }
    }

    private fun Context.startJob(intent: Intent, @StringRes message: Int) {
        val started = try {
            startService(intent) != null
        } catch (e: RuntimeException) {
            log.warn("Cannot start metadata action {}", intent.action, e)
            false
        }
        Toast.makeText(this, if (started) message else R.string.error, Toast.LENGTH_SHORT).show()
    }

    private fun FragmentActivity.runLibraryTask(
        @StringRes progress: Int,
        @StringRes done: Int = 0,
        block: (Context) -> Unit
    ) {
        val app = applicationContext
        Toast.makeText(this, progress, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { block(app) }
                if (done != 0) Toast.makeText(app, done, Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error("Library action failed", e)
                Toast.makeText(app, R.string.error, Toast.LENGTH_LONG).show()
            }
        }
    }

    internal fun backupFile(context: Context): File? =
        context.getExternalFilesDir(null)?.takeIf { it.isDirectory }
            ?.let { File(it, MediaLibraryBackupService.BACKUP_FILENAME) }

    internal fun importIntent(context: Context, file: File) =
        Intent(context, MediaLibraryBackupService::class.java)
            .setAction(MediaLibraryBackupService.ACTION_IMPORT)
            .putExtra(MediaLibraryBackupService.EXTRA_IMPORT_FILE, file.absolutePath)

    private fun FragmentActivity.showImportDialog() {
        lifecycleScope.launch {
            val (file, size) = withContext(Dispatchers.IO) {
                val backup = backupFile(this@showImportDialog)
                backup to backup?.takeIf { it.isFile }?.length()
            }
            if (isFinishing || isDestroyed) return@launch
            if (file == null) {
                Toast.makeText(this@showImportDialog, R.string.media_library_export_dir_not_found, Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (size == null) {
                Toast.makeText(this@showImportDialog, R.string.media_library_no_backup_found, Toast.LENGTH_LONG).show()
                return@launch
            }
            AlertDialog.Builder(this@showImportDialog)
                .setTitle(R.string.media_library_import_dialog_title)
                .setMessage(getString(R.string.media_library_backup_info, size / (1024 * 1024)))
                .setPositiveButton(android.R.string.ok) { _, _ -> confirmImport(file) }
                .setNegativeButton(android.R.string.cancel, null)
                .showWithCancelFocused()
        }
    }

    private fun FragmentActivity.confirmImport(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.media_library_import_confirm_title)
            .setMessage(R.string.media_library_import_warning)
            .setPositiveButton(R.string.media_library_import_button_confirm) { _, _ ->
                startJob(importIntent(this, file),
                    R.string.media_library_import_in_progress)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showWithCancelFocused()
    }

    private fun AlertDialog.Builder.showWithCancelFocused() {
        show().getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus()
    }
}
