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

import com.archos.mediacenter.video.ui.data.mapper.resolveImageModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArtworkModelResolverTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun onlyVerifiedPathsFallBackToRemoteArtworkWhenMissing() {
        val missing = File(folder.root, "absent.jpg")
        val existing = folder.newFile()
        val remote = "https://example.invalid/poster.jpg"
        assertEquals(missing, resolveImageModel(missing.path, remote))
        assertEquals(existing, resolveImageModel(existing.path, remote, verifyLocal = true))
        assertEquals(remote, resolveImageModel(missing.path, remote, verifyLocal = true))
        assertNull(resolveImageModel(missing.path, null, verifyLocal = true))
    }
}
