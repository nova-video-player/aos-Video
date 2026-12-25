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
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.NetworkPreferences
import com.archos.mediaprovider.video.VideoOpenHelper
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class FolderListing(
    val root: File?,
    val folders: List<File>,
    val writable: Boolean
)

internal data class LibraryBackup(val file: File, val size: Long, val modified: Long)
internal sealed interface BackupCheck {
    data class Ready(val backup: LibraryBackup) : BackupCheck
    data class Unavailable(val message: Int) : BackupCheck
}

/** Filesystem work shared by settings hosts. A null directory denotes the storage list. */
internal class SettingsFiles(context: Context, private val roots: () -> List<String> = NetworkPreferences::storagePaths) {
    private val app = context.applicationContext

    private fun rootOf(folder: File, volumes: List<File>): File? {
        if (!folder.isAbsolute || !folder.isDirectory) return null
        val path = folder.canonicalFile
        return volumes.firstOrNull { folder.startsWith(it) && path.startsWith(it.canonicalFile) }
    }

    suspend fun list(folder: File?): FolderListing? = withContext(Dispatchers.IO) {
        try {
            val volumes = roots().map(::File)
            if (folder == null) return@withContext FolderListing(null, volumes, false)
            val root = rootOf(folder, volumes) ?: return@withContext null
            val children = folder.listFiles { file -> file.isDirectory } ?: return@withContext null
            FolderListing(root, children.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }), folder.canWrite())
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    suspend fun select(folder: File): Boolean = withContext(Dispatchers.IO) {
        try {
            if (rootOf(folder, roots().map(::File)) == null || !folder.canRead() || !folder.canWrite()) return@withContext false
            ensureActive()
            NetworkPreferences.saveDownloadFolder(app, folder)
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    suspend fun backup(): BackupCheck = withContext(Dispatchers.IO) {
        try {
            val file = MetadataPreferences.backupFile(app)
                ?: return@withContext BackupCheck.Unavailable(R.string.media_library_export_dir_not_found)
            if (!file.isFile) return@withContext BackupCheck.Unavailable(R.string.media_library_no_backup_found)
            // Reject incomplete exports before offering replacement. The service validates
            // the database version again before making any destructive changes.
            ZipFile(file).use { zip ->
                val db = zip.getEntry("media.db")
                if (db == null || db.size <= 0 || zip.getEntry("db_version.txt") == null) {
                    return@withContext BackupCheck.Unavailable(R.string.media_library_import_error)
                }
                BackupCheck.Ready(LibraryBackup(file, file.length(), file.lastModified()))
            }
        } catch (_: IOException) {
            BackupCheck.Unavailable(R.string.media_library_import_error)
        } catch (_: SecurityException) {
            BackupCheck.Unavailable(R.string.file_access_error)
        }
    }

    /** Only the reviewed archive may be handed to the existing restore service. */
    suspend fun restore(reviewed: LibraryBackup): Boolean {
        if (backup() != BackupCheck.Ready(reviewed)) return false
        return try {
            app.startService(MetadataPreferences.importIntent(app, reviewed.file)) != null
        } catch (_: RuntimeException) {
            false
        }
    }

    /** Only include media.db. Never expose the library backup containing network credentials. */
    suspend fun diagnosticZip(): File? {
        var partial: File? = null
        try {
            val result = withContext(Dispatchers.IO) {
                val db = VideoOpenHelper.getDatabaseFile(app)
                if (!db.isFile || db.length() == 0L) return@withContext null
                val directory = File(app.cacheDir, "diagnostics")
                directory.mkdirs()
                // A previous recipient may still be reading its attachment.
                val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
                directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
                val archive = File.createTempFile("video_db_", ".zip", directory)
                partial = archive
                ZipOutputStream(archive.outputStream().buffered()).use { output ->
                    output.putNextEntry(ZipEntry(db.name))
                    db.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
                archive
            }
            partial = null
            return result
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        } finally {
            partial?.delete()
        }
    }
}
