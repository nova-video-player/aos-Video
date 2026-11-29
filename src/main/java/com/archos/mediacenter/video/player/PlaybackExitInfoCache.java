// Copyright 2026 Courville Software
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

package com.archos.mediacenter.video.player;

import android.net.Uri;

public final class PlaybackExitInfoCache {

    private static PlaybackExitInfo sInfo;
    private static long sVideoId = -1;
    private static String sUri;

    private PlaybackExitInfoCache() {
    }

    public static synchronized void put(PlaybackExitInfo info) {
        if (info == null) {
            clear();
            return;
        }
        sInfo = info;
        sVideoId = info.getVideoId();
        sUri = info.getUriString();
    }

    public static synchronized PlaybackExitInfo take(long videoId, Uri videoUri) {
        return take(videoId, videoUri, -1, null);
    }

    /**
     * Consume a snapshot matching the player identity or, only when that identity is
     * completely unavailable, the source displayed by a recreated details fragment.
     */
    public static synchronized PlaybackExitInfo take(long videoId, Uri videoUri,
                                                     long fallbackVideoId, Uri fallbackVideoUri) {
        PlaybackExitInfo info = sInfo;
        if (info == null) {
            return null;
        }
        boolean playerIdentityUnavailable = videoId < 0 && videoUri == null;
        if (!matches(videoId, videoUri)
                && !(playerIdentityUnavailable && matches(fallbackVideoId, fallbackVideoUri))) {
            clear();
            return null;
        }
        clear();
        return info;
    }

    private static boolean matches(long videoId, Uri videoUri) {
        if (videoId >= 0 && sVideoId >= 0 && videoId == sVideoId) {
            return true;
        }
        return videoUri != null && sUri != null && videoUri.toString().equals(sUri);
    }

    private static void clear() {
        sInfo = null;
        sVideoId = -1;
        sUri = null;
    }
}
