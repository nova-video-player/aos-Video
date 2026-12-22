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
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.TorrentObserverService
import com.archos.mediacenter.video.ui.NovaProgressDialog
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Both editors refresh the same private file consumed by TorrentObserverService. */
object TorrentBlocklist {
    private const val DEFAULT_URL = "https://list.iblocklist.com/?list=bt_level1&fileformat=p2p&archiveformat=gz"
    private const val KEY = VideoPreferencesCommon.KEY_TORRENT_BLOCKLIST

    @JvmStatic
    fun url(prefs: SharedPreferences) = prefs.getString(KEY, DEFAULT_URL) ?: DEFAULT_URL

    private fun target(context: Context) = context.getFileStreamPath(TorrentObserverService.BLOCKLIST)

    @JvmStatic
    fun loaded(context: Context) = target(context).length() > 0L

    private tailrec fun Context.host(): FragmentActivity? = when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.host()
        else -> null
    }

    @JvmStatic
    fun refresh(context: Context, input: String, onSuccess: Runnable) {
        val activity = context.host() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val progress = NovaProgressDialog(activity).apply {
            setMessage(activity.getString(R.string.loading))
            setIndeterminate(true)
            setCancelable(true)
            setCanceledOnTouchOutside(false)
        }
        val job = activity.lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { download(activity.applicationContext, input.trim()) }
            } finally {
                if (!activity.isDestroyed && progress.isShowing) progress.dismiss()
            }
            if (activity.isFinishing || activity.isDestroyed) return@launch
            if (result == R.string.blocklist_success) {
                onSuccess.run()
                Toast.makeText(activity, result, Toast.LENGTH_SHORT).show()
            } else {
                AlertDialog.Builder(activity).setTitle(R.string.error_listing).setMessage(result)
                    .setPositiveButton(android.R.string.ok, null).show()
            }
        }
        progress.setOnCancelListener { job.cancel() }
        progress.show()
    }

    internal suspend fun download(context: Context, input: String): Int {
        if (input.isBlank()) return R.string.blocklist_empty
        return try {
            val url = URL(input.replace(" ", "%20"))
            if (url.protocol !in listOf("https", "http") || url.host.isBlank()) return R.string.blocklist_invalid
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 20_000
                connection.readTimeout = 40_000
                when (connection.responseCode) {
                    404 -> R.string.blocklist_file_not_found
                    200 -> if (connection.contentType?.startsWith("text/html", ignoreCase = true) == true) {
                        R.string.blocklist_invalid
                    } else {
                        connection.inputStream.use { install(context, url.toExternalForm(), it) }
                    }
                    else -> R.string.blocklist_unknown_error
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: MalformedURLException) {
            R.string.blocklist_invalid
        } catch (_: IllegalArgumentException) {
            R.string.blocklist_invalid
        } catch (_: ZipException) {
            R.string.blocklist_invalid
        } catch (e: IOException) {
            when (e) {
                is UnknownHostException, is SocketException, is SocketTimeoutException -> R.string.error_no_connection
                else -> R.string.blocklist_unknown_error
            }
        } catch (_: SecurityException) {
            R.string.error_no_connection
        }
    }

    /** Stage in the same directory so a failed copy, truncated gzip or cancellation keeps the old list. */
    internal suspend fun install(context: Context, url: String, source: InputStream): Int {
        val file = target(context)
        val temp = File.createTempFile("blocklist", ".tmp", file.parentFile)
        try {
            val buffer = source.buffered()
            buffer.mark(2)
            val gzip = buffer.read() == 0x1f && buffer.read() == 0x8b
            buffer.reset()
            (if (gzip) GZIPInputStream(buffer) else buffer).use { input ->
                temp.outputStream().use { output ->
                    val bytes = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(bytes)
                        if (size == -1) break
                        output.write(bytes, 0, size)
                    }
                }
            }
            if (temp.length() == 0L) return R.string.blocklist_invalid
            currentCoroutineContext().ensureActive()
            if (!temp.renameTo(file)) return R.string.file_access_error
            PreferenceManager.getDefaultSharedPreferences(context).edit { putString(KEY, url) }
            return R.string.blocklist_success
        } finally {
            temp.delete()
        }
    }
}
