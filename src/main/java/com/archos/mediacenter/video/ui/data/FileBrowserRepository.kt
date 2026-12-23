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
import android.net.Uri
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.ListingEngine
import com.archos.filecorelibrary.ListingEngine.SortOrder
import com.archos.filecorelibrary.MetaFile2
import com.archos.filecorelibrary.NetworkInitialization
import com.archos.mediacenter.filecoreextension.upnp2.ListingEngineFactoryWithUpnp
import com.archos.mediacenter.filecoreextension.upnp2.UpnpFile2
import com.archos.mediacenter.utils.videodb.XmlDb
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.NonIndexedVideo
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.leanback.filebrowsing.ListingFragment
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.data.mapper.mapVideoToItem
import com.archos.mediacenter.video.ui.data.mapper.resolveImageModel
import com.archos.mediacenter.video.ui.data.mapper.resolveUriModel
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediacenter.video.utils.VideoUtils
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

internal enum class FileSort(val label: Int, val order: SortOrder) {
    NAME_ASC(R.string.explorer_sort_name_asc, SortOrder.SORT_BY_NAME_ASC),
    NAME_DESC(R.string.explorer_sort_name_desc, SortOrder.SORT_BY_NAME_DESC),
    DATE_DESC(R.string.explorer_sort_date_desc, SortOrder.SORT_BY_DATE_DESC),
    DATE_ASC(R.string.explorer_sort_date_asc, SortOrder.SORT_BY_DATE_ASC),
    SIZE_DESC(R.string.explorer_sort_size_desc, SortOrder.SORT_BY_SIZE_DESC),
    SIZE_ASC(R.string.explorer_sort_size_asc, SortOrder.SORT_BY_SIZE_ASC)
}

internal data class BrowserFolder(val uri: Uri, val name: String) {
    val local get() = uri.scheme == "file" || uri.scheme == "content"
    val smb get() = uri.scheme == "smb" || uri.scheme == "smbj"
}

/** Keep the listing identity even if a UPnP stream URL or the library match changes. */
internal data class BrowserFile(
    val file: MetaFile2,
    val uri: Uri = file.uri,
    val name: String = file.name,
    val directory: Boolean = file.isDirectory,
    val size: Long = if (directory) -1 else file.length(),
    val modified: Long = file.lastModified(),
    val writable: Boolean = !directory && file.canWrite(),
    val video: Video? = null,
    val card: HomeVideoItem? = null,
    val matched: Boolean = false
) {
    val key = uri.toString()
    val indexed get() = card != null
    val watched get() = card?.isWatched == true

    // Display labels must never replace the filename for sorting, selection or file actions.
    private val scraped get() = card?.takeIf { video?.hasScraperData() == true }
    val displayTitle get() = scraped?.title?.takeIf { it.isNotBlank() } ?: name

    fun rowSubtitle(): String {
        if (directory) return ""
        val item = scraped
        if (item == null) return file.extension?.uppercase().orEmpty()
        if (video is Episode) return item.subtitle
        return buildList {
            if (item.year > 0) add(item.year.toString())
            addAll(item.technicalBadges.ifEmpty { listOfNotNull(item.resolutionBadge) })
        }.joinToString(" · ")
    }

    // Only resolve models for visible rows. Coil handles missing files asynchronously.
    fun thumbnailModels(): List<Any> = listOfNotNull(
        resolveUriModel((video as? Episode)?.pictureUri),
        card?.backdropModel,
        card?.posterModel ?: resolveUriModel(video?.posterUri)
    ).distinct()
}

internal class ListingFailure(val messageId: Int) : Exception()

internal class FileBrowserRepository(private val app: Context) {
    // The video view's bd_file also falls back to the original movie/show backdrop
    // when the library has no separate selected artwork record.
    private val projection = VideoQuerySpec.BADGE_PROJECTION + VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_FILE
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)
    private val log = LoggerFactory.getLogger(javaClass)

    var sort: FileSort
        get() = FileSort.entries.find {
            it.name.lowercase() == prefs.getString(ListingFragment.SORT_PARAM_KEY, null)
        } ?: FileSort.NAME_ASC
        set(value) { prefs.edit { putString(ListingFragment.SORT_PARAM_KEY, value.name.lowercase()) } }
    var grid: Boolean
        get() = prefs.getBoolean("tv_explorer_grid", false)
        set(value) { prefs.edit { putBoolean("tv_explorer_grid", value) } }

    // FileCore posts complete snapshots on main. Detach first because some providers
    // post an end callback after timeout, cancellation or a credentials challenge.
    private fun snapshots(folder: BrowserFolder, sort: FileSort) = callbackFlow<List<MetaFile2>> {
        val engine = ListingEngineFactoryWithUpnp.getListingEngineForUrl(app, folder.uri)
        engine.setSortOrder(sort.order)
        engine.setListingTimeOut(30_000)
        if (folder.smb) engine.setKeepHiddenFiles(true)
        if (!VideoPreferencesCommon.PreferenceHelper.shouldDisplayAllFiles(app)) {
            engine.setFilter(VideoUtils.getVideoFilterMimeTypes(),
                if (folder.smb) arrayOf(XmlDb.FILE_EXTENSION) else null)
        }
        var received = false
        engine.setListener(object : ListingEngine.Listener {
            override fun onListingStart() = Unit
            override fun onListingUpdate(files: List<MetaFile2>) {
                received = true
                trySend(files.toList())
            }
            override fun onListingEnd() {
                if (!received) trySend(emptyList())
                close()
            }
            override fun onListingTimeOut() { close(ListingFailure(R.string.error_time_out)) }
            override fun onCredentialRequired(e: Exception?) { close(ListingFailure(R.string.error_credentials)) }
            override fun onListingFatalError(e: Exception?, error: ListingEngine.ErrorEnum?) {
                close(ListingFailure(ListingEngine.getErrorStringResId(error ?: ListingEngine.ErrorEnum.ERROR_UNKNOWN)))
            }
            override fun onListingFileInfoUpdate(uri: Uri?, file: MetaFile2?) = Unit
        })
        try {
            engine.start()
            awaitClose()
        } finally {
            engine.setListener(null)
            engine.abort()
        }
    }

    suspend fun list(folder: BrowserFolder, sort: FileSort, publish: (List<BrowserFile>) -> Unit) {
        if (folder.smb) withContext(Dispatchers.IO) {
            NetworkInitialization.awaitReadyForSmb(folder.uri, app)
        }
        snapshots(folder, sort).collectLatest { files ->
            val entries = withContext(Dispatchers.IO) { mapFiles(files, folder.smb) }
            publish(entries)
            if (entries.any { it.video != null }) publish(matchLibrary(entries))
        }
    }

    internal fun mapFiles(files: List<MetaFile2>, smb: Boolean): List<BrowserFile> {
        val resumes = if (smb) files.asSequence()
            .filter { it.isFile && it.name.endsWith(XmlDb.FILE_NAME) }
            .mapNotNull { runCatching { XmlDb.extractBasicVideoInfoFromXmlFileName(it.uri) }.getOrNull() }
            .filter { it.resume > 0 }.associateBy { it.uri } else emptyMap()
        return files.asSequence().filterNot {
            smb && (it.name.startsWith(".") || it.extension == XmlDb.FILE_EXTENSION)
        }.distinctBy { it.uri }.map { file ->
            val video = if (!file.isDirectory &&
                (file.mimeType?.startsWith("video/") == true || file.mimeType == "application/x-bittorrent")) {
                NonIndexedVideo(file.streamingUri, file.uri, file.name, (file as? UpnpFile2)?.thumbnailUri).apply {
                    resumes[file.uri]?.let {
                        setResumeMs(it.resume)
                        setDuration(if (it.duration < 0) 100 else it.duration)
                    }
                }
            } else null
            BrowserFile(file, video = video)
        }.toList()
    }

    /** Exact paths preserve versions and literal SQL wildcard characters. Bound the number
     * of arguments for API 23 SQLite. Missing or unavailable library data never blocks opening Details. */
    internal suspend fun matchLibrary(entries: List<BrowserFile>) = withContext(Dispatchers.IO) {
        val paths = entries.filter { it.video != null }.associateBy { VideoUtils.getMediaLibCompatibleFilepathFromUri(it.uri) }
        val matches = mutableMapOf<String, BrowserFile>()
        val ratings = mutableMapOf<Float, String>()
        try {
            for (batch in paths.keys.chunked(400)) {
                val where = LoaderUtils.HIDE_USER_HIDDEN_FILTER + " AND " + VideoStore.Video.VideoColumns.DATA +
                    " IN (" + batch.joinToString(",") { "?" } + ")"
                val cursor = cancellableCursor { signal ->
                    app.contentResolver.query(VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                        projection, where, batch.toTypedArray(), null, signal)
                } ?: return@withContext entries
                cursor.use { c ->
                    val mapper = VideoCursorMapper().apply { bindColumns(c) }
                    val file = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_FILE)
                    val url = c.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_LARGE_URL)
                    while (c.moveToNext()) {
                        currentCoroutineContext().ensureActive()
                        val video = mapper.bind(c) as? Video ?: continue
                        val entry = paths[video.filePath] ?: continue
                        video.setStreamingUri(entry.file.streamingUri)
                        val remote = entry.video
                        if (remote != null && remote.resumeMs > 0) {
                            video.setResumeMs(if (remote.durationMs == 100 && video.durationMs > 0)
                                (remote.resumeMs / 100f * video.durationMs).toInt() else remote.resumeMs)
                        }
                        val backdrop = resolveImageModel(if (file >= 0) c.getString(file) else null,
                            if (url >= 0) c.getString(url) else null)
                        val card = mapVideoToItem(video, backdrop, VideoBadgeFormatter.profileOf(video),
                            video.isWatched || video.resumeMs == PlayerActivity.LAST_POSITION_END, 1, ratings)
                        matches[entry.key] = entry.copy(video = video, card = card, matched = true)
                    }
                }
            }
            entries.map { matches[it.key] ?: it.copy(matched = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("Folder metadata unavailable ({})", e.javaClass.simpleName)
            entries
        }
    }
}
