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

import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.Video;

public final class PlaybackOriginCache {

    private static Video sVideo;
    private static Episode sNextEpisode;
    private static long sVideoId = -1;
    private static String sVideoUri;

    private PlaybackOriginCache() {
    }

    public static synchronized void put(Video video, Episode nextEpisode) {
        if (video == null) {
            clear();
            return;
        }
        sVideo = video;
        sNextEpisode = nextEpisode;
        sVideoId = video.getId();
        Uri fileUri = video.getFileUri();
        sVideoUri = fileUri != null ? fileUri.toString() : null;
    }

    public static synchronized Origin take(long videoId, Uri videoUri) {
        Video video = sVideo;
        if (video == null) {
            return null;
        }
        if (!matches(videoId, videoUri)) {
            clear();
            return null;
        }
        Origin origin = new Origin(video, sNextEpisode);
        clear();
        return origin;
    }

    private static boolean matches(long videoId, Uri videoUri) {
        if (videoId >= 0 && sVideoId >= 0 && videoId == sVideoId) {
            return true;
        }
        return videoUri != null && sVideoUri != null && videoUri.toString().equals(sVideoUri);
    }

    private static void clear() {
        sVideo = null;
        sNextEpisode = null;
        sVideoId = -1;
        sVideoUri = null;
    }

    public static final class Origin {
        private final Video mVideo;
        private final Episode mNextEpisode;

        Origin(Video video, Episode nextEpisode) {
            mVideo = video;
            mNextEpisode = nextEpisode;
        }

        public Video getVideo() {
            return mVideo;
        }

        public Episode getNextEpisode() {
            return mNextEpisode;
        }
    }
}
