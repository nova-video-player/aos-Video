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
package com.archos.mediacenter.video.ui.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import com.archos.filecorelibrary.MetaFile2
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.FileManagerService
import com.archos.mediacenter.video.ui.data.canDownload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class DownloadProgress(
    val name: String,
    val index: Int,
    val count: Int,
    val bytes: Long = 0,
    val total: Long = 0,
    val canceling: Boolean = false
) {
    val fraction: Float? get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else null
}

/** One binding per transfer, owned by the activity across browser and details navigation. */
internal class DownloadViewModel(private val app: Application) : AndroidViewModel(app),
    ServiceConnection, FileManagerService.ServiceListener {
    private val current = MutableStateFlow<DownloadProgress?>(null)
    val progress = current.asStateFlow()
    private var pending = emptyList<Uri>()
    private var metadata = emptyList<MetaFile2>()
    private var binding: FileManagerService.FileManagerServiceBinder? = null
    private val service get() = binding?.service
    private var bound = false

    fun downloadFiles(files: List<MetaFile2>) {
        val unique = files.distinctBy { it.uri }
        start(unique.map { it.uri }, unique)
    }

    fun download(sources: List<Uri>) = start(sources.distinct(), emptyList())

    private fun start(sources: List<Uri>, files: List<MetaFile2>) {
        if (bound) {
            Toast.makeText(app, R.string.download_in_progress, Toast.LENGTH_SHORT).show()
            return
        }
        if (sources.isEmpty() || !sources.all { it.canDownload() }) return
        pending = sources
        metadata = files
        current.value = DownloadProgress(pending.first().lastPathSegment.orEmpty(), 1, pending.size)
        bound = app.bindService(Intent(app, FileManagerService::class.java), this, Context.BIND_AUTO_CREATE)
        if (!bound) fail()
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        if (!bound || pending.isEmpty()) return
        binding = binder as FileManagerService.FileManagerServiceBinder
        val manager = binder.service
        if (manager.isPastingInProgress) {
            Toast.makeText(app, R.string.download_in_progress, Toast.LENGTH_SHORT).show()
            release()
            return
        }
        manager.addListener(this)
        val target = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        // Reuse directory metadata in the browser. Details resolves it on the copy thread.
        if (metadata.isEmpty()) manager.copyUri(pending, Uri.fromFile(target))
        else manager.copy(metadata, Uri.fromFile(target))
        pending = emptyList()
        metadata = emptyList()
    }

    override fun onProgressUpdate() {
        val manager = service ?: return
        val previous = current.value ?: return
        val index = manager.currentFile
        val file = manager.filesToPaste.getOrNull(index) ?: return
        current.value = previous.copy(name = file.name.orEmpty(), index = index + 1,
            count = manager.pasteTotalFiles, bytes = manager.pasteTotalProgress, total = manager.pasteTotalSize)
    }

    fun cancel() {
        val manager = service ?: return release()
        current.value = current.value?.copy(canceling = true)
        manager.stopPasting()
    }

    override fun onActionStart() = Unit
    override fun onActionStop() = finish()
    override fun onActionCanceled() = finish()
    override fun onActionError() = finish()
    override fun onServiceDisconnected(name: ComponentName) = fail()
    override fun onNullBinding(name: ComponentName) = fail()
    override fun onBindingDied(name: ComponentName) = fail()

    private fun fail() {
        Toast.makeText(app, R.string.copy_file_failed_one, Toast.LENGTH_LONG).show()
        release()
    }

    private fun finish() {
        // FileManagerService is iterating its listeners during this callback.
        Handler(Looper.getMainLooper()).post { release() }
    }

    private fun release() {
        service?.deleteObserver(this)
        binding = null
        metadata = emptyList()
        if (bound) app.unbindService(this)
        bound = false
        pending = emptyList()
        current.value = null
    }

    override fun onCleared() = release()
}
