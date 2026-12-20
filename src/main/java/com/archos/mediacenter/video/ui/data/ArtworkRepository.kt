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
import android.util.Log
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediascraper.ScraperImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Each chooser owns its images. Only publish a local file once the provider accepted the default. */
internal class ArtworkRepository(private val context: Context) {
    suspend fun applyArtwork(collectionId: Long, image: ScraperImage): File? {
        if (collectionId <= 0 || image.remoteId != collectionId) return null
        return save(image)
    }

    suspend fun save(image: ScraperImage, posterFor: Video? = null): File? =
        withContext(Dispatchers.IO) {
            if (image.remoteId <= 0 || image.id <= 0) return@withContext null
            val originalLarge = image.largeFile
            val originalThumb = image.thumbFile
            var saved = false
            try {
                image.generateFileNames(context)
                if (!image.download(context)) return@withContext null
                val file = image.largeFileF?.takeIf { it.isFile } ?: return@withContext null
                currentCoroutineContext().ensureActive()
                // Movie posters apply across copies. An episode poster belongs to one season.
                saved = when (posterFor) {
                    is Movie -> {
                        image.setOnlineId(posterFor.onlineId)
                        image.setAsDefault(context, -1)
                    }
                    is Episode -> {
                        image.setOnlineId(posterFor.onlineId)
                        image.setAsDefault(context, posterFor.seasonNumber)
                    }
                    else -> image.setAsDefault(context)
                }
                file.takeIf { saved }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ArtworkRepository", "Artwork save failed (${e.javaClass.simpleName})")
                null
            } finally {
                if (!saved) {
                    image.largeFile = originalLarge
                    image.thumbFile = originalThumb
                }
            }
        }
}
