// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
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

package com.archos.mediacenter.video.browser.subtitlesmanager;

import android.net.Uri;

import com.archos.filecorelibrary.MetaFile2;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = android.app.Application.class)
public class LocalSubtitlePrefetchTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void onlyNestedFilesNeedPrefetchForEitherLocalUriForm() throws Exception {
        File video = folder.newFile("Clip one.mp4");
        folder.newFile("Clip one.sami");
        folder.newFolder("Subs");
        folder.newFile("Subs/en.srt");
        for (Uri uri : new Uri[]{Uri.parse(video.getAbsolutePath()), Uri.fromFile(video)}) {
            List<MetaFile2> prefetch = SubtitleManager.getSubtitleListExcludingFirstLevelSubs(uri);
            assertEquals(1, prefetch.size());
            assertEquals("en.srt", prefetch.get(0).getName());
            assertEquals(2, SubtitleManager.getSubtitleList(uri).size());
        }
    }
}
