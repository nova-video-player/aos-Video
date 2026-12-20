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
package com.archos.mediacenter.video.ui.data.mapper

import android.net.Uri
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import java.io.File

/** Grids pass paths directly to Coil. Video details checks disk on IO before choosing a fallback. */
internal fun resolveUriModel(uri: Uri?, verifyLocal: Boolean = false): Any? {
    if (uri == null) return null
    val path = uri.path
    if ((uri.scheme == null || uri.scheme == "file") && !path.isNullOrBlank()) {
        val file = File(path)
        if (!verifyLocal || file.exists()) return file
    }
    return uri
}

internal fun resolveImageModel(filePath: String?, urlOrUri: String?, verifyLocal: Boolean = false): Any? {
    if (!filePath.isNullOrBlank()) {
        val file = File(filePath)
        if (!verifyLocal || file.exists()) return file
    }
    if (!urlOrUri.isNullOrBlank()) return urlOrUri
    return null
}
