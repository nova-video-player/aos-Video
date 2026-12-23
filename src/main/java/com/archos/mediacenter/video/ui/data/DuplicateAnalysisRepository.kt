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
import android.os.Build
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.FileEditorFactory
import com.archos.filecorelibrary.NetworkInitialization
import com.archos.filecorelibrary.localstorage.LocalStorageFileEditor
import com.archos.mediacenter.filecoreextension.upnp2.MetaFileFactoryWithUpnp
import com.archos.mediacenter.utils.videodb.XmlDb
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager
import com.archos.mediacenter.video.ui.data.mapper.VideoDetailsFormatter
import com.archos.mediacenter.video.utils.VideoMetadata
import com.archos.mediacenter.video.utils.VideoUtils
import com.archos.mediaprovider.NetworkScanner
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class CheckedCopy(
    val file: DuplicateFile, val analysis: CopyAnalysis, val uri: Uri? = null,
    val modified: Long = 0, val resume: Int = 0
)

internal class DuplicateAnalysisRepository(private val app: Context) {
    private val details = VideoDetailsRepository(app)
    private val prefs = PreferenceManager.getDefaultSharedPreferences(app)

    var settings: RetentionSettings
        get() {
            val policy = RetentionPolicy.entries.firstOrNull { it.name == prefs.getString("duplicate_policy", null) }
            val tiers = prefs.getStringSet("duplicate_tiers", null).orEmpty().mapNotNull { it.toIntOrNull() }
                .filter { it in 1..4 }.toSet()
            return RetentionSettings(policy ?: RetentionPolicy.BALANCED, tiers.ifEmpty { setOf(4, 3) })
        }
        set(value) {
            prefs.edit {
                putString("duplicate_policy", value.policy.name)
                putStringSet("duplicate_tiers", value.tiers.map { it.toString() }.toSet())
            }
        }

    private suspend fun source(key: String, file: DuplicateFile): Video {
        val video = checkNotNull(details.indexedVideo(file.id))
        check(VideoVersionResolver.posterGroupKey(video) == key && video.libraryFileName() == file.name &&
            LibraryLocation(video).folder == file.folder)
        return video
    }

    private suspend fun stat(uri: Uri) = withContext(Dispatchers.IO) {
        NetworkInitialization.awaitReadyForSmb(uri, app)
        checkNotNull(MetaFileFactoryWithUpnp.getMetaFileForUrl(uri)).also {
            check(it.isFile && !it.isDirectory && it.canRead())
        }
    }

    suspend fun analyze(
        key: String, file: DuplicateFile, onPartial: (CheckedCopy) -> Unit
    ): CheckedCopy = withContext(Dispatchers.IO) {
        fun unavailable(reason: CleanupReason) =
            CheckedCopy(file, CopyAnalysis(file.id, 0, writable = false, problem = reason))
        try {
            val video = source(key, file)
            val uri = checkNotNull(video.fileUri)
            val meta = stat(uri)
            currentCoroutineContext().ensureActive()
            val size = meta.length()
            val partial = CheckedCopy(file, CopyAnalysis(file.id, size, writable = false, problem = CleanupReason.METADATA))
            onPartial(partial)
            val metadata = details.measureCopy(video) ?: return@withContext partial
            currentCoroutineContext().ensureActive()
            val result = analyzeMetadata(file, video, metadata, size)
            // A directory listing or resume lookup can stall even after the streams were read.
            // Keep the measurements visible, but do not use them to justify a deletion.
            onPartial(CheckedCopy(file, result.copy(problem = CleanupReason.METADATA)))
            val external = SubtitleManager(app, null).listLocalAndRemotesSubtitles(uri, true)
            currentCoroutineContext().ensureActive()
            val remote = XmlDb.getEntry(uri)?.resume ?: 0
            val complete = result.copy(
                writable = supportsDelete(uri) && video.locationSupportsDelete() && meta.canWrite(),
                resume = video.resumeMs > 0 || remote > 0,
                external = !external.isNullOrEmpty()
            )
            CheckedCopy(file, complete, uri, meta.lastModified(), video.resumeMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            unavailable(CleanupReason.UNREACHABLE)
        }
    }

    private suspend fun unchanged(key: String, copy: CheckedCopy, deleting: Boolean): Boolean {
        val uri = copy.uri ?: return false
        val video = source(key, copy.file)
        if (video.fileUri != uri || (deleting && video.resumeMs != copy.resume)) return false
        val meta = stat(uri)
        return meta.length() == copy.analysis.size && meta.lastModified() == copy.modified &&
            (!deleting || (meta.canWrite() && video.locationSupportsDelete() && supportsDelete(uri)))
    }

    /** Revalidate membership, file identity and an independent retained copy before every removal.
     * Stop on the first failure. Never issue a directory, sidecar or library-wide delete. */
    suspend fun delete(
        key: String, copies: List<CheckedCopy>, selected: Set<Long>, awaitSystemDelete: suspend () -> Boolean
    ): Int = withContext(Dispatchers.IO) {
        val paths = copies.mapNotNull { it.uri }.map { uri ->
            if (uri.scheme == "file") File(checkNotNull(uri.path)).canonicalPath
            else listOf(uri.scheme, uri.host, uri.path).joinToString("/").lowercase(Locale.ROOT)
        }
        check(paths.distinct().size == paths.size)
        val byId = copies.associateBy { it.file.id }
        removeVerifiedCopies(copies.map { it.analysis }, selected,
            current = { id, deleting -> unchanged(key, byId.getValue(id), deleting) },
            remove = { id ->
                val uri = checkNotNull(byId.getValue(id).uri)
                val editor = FileEditorFactory.getFileEditorForUrl(uri, app)
                val local = editor is LocalStorageFileEditor
                if (local) check(!LocalStorageFileEditor.checkIfShouldNotTouchFolder(uri) && File(checkNotNull(uri.path)).isFile)
                currentCoroutineContext().ensureActive()
                // The general Delete workflow also deletes associated subtitles and NFOs.
                // FileCore defers local consent to Android. Some network editors return
                // null on success and throw on failure.
                val success = editor.delete() ?: when {
                    !local -> true
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> false
                    else -> withTimeoutOrNull(90_000) { awaitSystemDelete() } == true
                }
                if (success) NetworkScanner.removeVideos(app, uri)
                success
            })
    }

    companion object {
        private val writableSchemes = setOf("file", "smb", "sftp", "ftp", "ftps", "webdav", "webdavs")
        // JSch treats wildcards in remote paths as patterns. Only allow literal targets.
        private fun supportsDelete(uri: Uri): Boolean = uri.scheme in writableSchemes &&
            (uri.scheme != "sftp" || uri.path.orEmpty().none { it in "*?\\" })

        private val edition = Regex("""\b(extended|theatrical|director'?s? cut|unrated|uncut|remastered|final cut|alternate cut|redux|version longue|part ?\d+|cd ?\d+)\b""")
        private val commentary = Regex("""commentary|commentaire|audio description|descriptive audio""", RegexOption.IGNORE_CASE)

        private fun language(code: String?): String =
            code.orEmpty().trim().lowercase(Locale.ROOT).takeUnless { it in setOf("und", "unknown", "unk", "mul", "null", "undefined", "?") }.orEmpty()

        private fun analyzeMetadata(
            file: DuplicateFile, video: Video, data: VideoMetadata, size: Long
        ): CopyAnalysis {
            val audio = mutableListOf<CleanupAudio>()
            var extras = false
            var incomplete = false
            for (i in 0 until data.audioTrackNb) {
                val track = data.getAudioTrack(i)
                if (track == null) { incomplete = true; continue }
                if (track.disposition and (VideoUtils.AV_DISPOSITION_COMMENT or VideoUtils.AV_DISPOSITION_VISUAL_IMPAIRED) != 0 ||
                    commentary.containsMatchIn(track.name.orEmpty())) {
                    extras = true
                    continue
                }
                val (codec, tier) = VideoBadgeFormatter.normalizeAudioCodec(track.format)
                val (channels, rank) = VideoBadgeFormatter.normalizeChannels(track.channels)
                audio.add(CleanupAudio(language(track.language), AudioTrackInfo(codec, tier, channels, rank)))
            }
            val subs = (0 until data.subtitleTrackNb).map { language(data.getSubtitleTrack(it)?.language) }.toSet()
            val name = file.name.lowercase(Locale.ROOT).replace(Regex("""[._-]+"""), " ")
            val hdr = when {
                Regex("""\b(dv|dovi|dolby vision)\b""").containsMatchIn(name) -> "DV"
                "hdr10+" in name || "hdr10plus" in name -> "HDR10+"
                "hdr" in name -> "HDR"
                else -> VideoDetailsFormatter.measuredHdrBadge(data.videoTrack?.colorTrc ?: 0)
            }
            val definition = Video.normalizeDefinition(data.videoWidth, data.videoHeight, 0)
            val (codec, rank) = VideoBadgeFormatter.normalizeVideoCodec(data.videoTrack?.format)
            val best = audio.map { it.track }.maxWithOrNull(compareBy<AudioTrackInfo> { it.channelsRank }.thenBy { it.codecTier })
            val quality = VideoQualityProfile(VideoBadgeFormatter.resolutionBadge(definition),
                VideoBadgeFormatter.resolutionRank(definition), codec, rank, best,
                video.is3D || (data.videoTrack?.s3dMode ?: 0) > 0, size, VideoBadgeFormatter.localityRank(video.fileUri))
            return CopyAnalysis(file.id, size, quality, data.duration, audio, subs, hdr,
                edition = edition.findAll(name).map { it.value }.joinToString(),
                hasExtras = extras, writable = false, problem = when {
                    data.fileSize > 0 && data.fileSize != size -> CleanupReason.CHANGED
                    incomplete || data.videoWidth <= 0 || data.videoHeight <= 0 -> CleanupReason.METADATA
                    else -> null
                })
        }
    }
}

/** The confirmation applies to a single snapshot. Validate the whole selection first,
 * then test a survivor again between deletes, including after any Android consent prompt. */
internal suspend fun removeVerifiedCopies(
    copies: List<CopyAnalysis>, selected: Set<Long>,
    current: suspend (Long, Boolean) -> Boolean, remove: suspend (Long) -> Boolean
): Int {
    if (!DuplicateCleanupAdvisor.canDelete(copies, selected)) return 0
    val retained = copies.filter { it.id !in selected && it.missing == null }
    if (!selected.all { current(it, true) }) return 0
    var removed = 0
    for (id in selected) {
        currentCoroutineContext().ensureActive()
        if (!retained.any { current(it.id, false) } || !current(id, true) || !remove(id)) break
        removed++
    }
    return removed
}
