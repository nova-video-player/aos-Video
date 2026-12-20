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

import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.ui.data.ArtworkRepository
import com.archos.mediascraper.ScraperImage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One writer per details screen. A late save can invalidate Home but cannot replace another hero. */
internal class ArtworkSelection(
    private val repository: ArtworkRepository,
    private val scope: CoroutineScope,
    private val generation: () -> Long,
    private val invalidate: () -> Unit
) {
    private var saveJob: Job? = null

    fun select(
        image: ScraperImage,
        posterFor: Video?,
        onResult: (Boolean) -> Unit,
        update: (File) -> Unit
    ) {
        if (saveJob?.isActive == true) return
        val request = generation()
        saveJob = scope.launch {
            val file = repository.save(image, posterFor)
            if (file != null) invalidate()
            if (request != generation()) return@launch
            if (file != null) update(file)
            onResult(file != null)
        }
    }
}
