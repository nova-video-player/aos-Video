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

import com.archos.mediacenter.video.browser.adapters.`object`.Video

/** Network URIs may carry a query or credentials. Only the decoded file segment is displayable. */
internal fun Video.libraryFileName(): String =
    if (filePath.startsWith("/")) fileNameWithExtension.ifBlank { name.orEmpty() }
    else fileUri.let { it?.lastPathSegment.orEmpty().ifBlank { it?.host.orEmpty() } }

internal class LibraryLocation(video: Video) {
    val source: String
    val folder: String

    init {
        val uri = video.fileUri
        val local = video.filePath.startsWith("/")
        val path = if (local) video.filePath else uri?.path.orEmpty()
        val parent = path.substringBeforeLast('/', "")
        source = if (local) {
            when {
                path.startsWith("/storage/emulated/") -> path.split('/', limit = 5).take(4).joinToString("/")
                path.startsWith("/storage/") -> path.split('/', limit = 4).take(3).joinToString("/")
                else -> "/"
            }
        } else listOfNotNull(uri?.scheme, uri?.host).joinToString("://")
        folder = if (local) parent.ifEmpty { "/" } else source + parent
    }
}
