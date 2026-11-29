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

import com.archos.mediacenter.video.browser.adapters.object.Video;

import java.io.Serializable;

public final class PlaybackExitInfo implements Serializable {

    public static final String EXTRA = "playback_exit_info";

    private final long mVideoId;
    private final String mUri;
    private final int mPositionMs;
    private final int mDurationMs;
    private final boolean mCompleted;
    private final long mCreditsStartMs;
    private final boolean mWatched;

    public PlaybackExitInfo(long videoId, Uri uri, int positionMs, int durationMs, boolean completed) {
        this(videoId, uri, positionMs, durationMs, completed, -1, completed);
    }

    public PlaybackExitInfo(long videoId, Uri uri, int positionMs, int durationMs, boolean completed,
                            long creditsStartMs, boolean watched) {
        mCreditsStartMs = creditsStartMs;
        mWatched = watched;
        mVideoId = videoId;
        mUri = uri != null ? uri.toString() : null;
        mPositionMs = positionMs;
        mDurationMs = durationMs;
        mCompleted = completed;
    }

    public long getVideoId() {
        return mVideoId;
    }

    public String getUriString() {
        return mUri;
    }

    public int getPositionMs() {
        return mPositionMs;
    }

    public int getDurationMs() {
        return mDurationMs;
    }

    public long getCreditsStartMs() { return mCreditsStartMs; }
    public boolean isWatched() { return mWatched; }

    public boolean isCompleted() {
        return mCompleted;
    }

    public boolean matches(Video video) {
        if (video == null) {
            return false;
        }
        if (mVideoId >= 0 && video.getId() == mVideoId) {
            return true;
        }
        if (mUri == null) {
            return false;
        }
        Uri fileUri = video.getFileUri();
        if (fileUri != null && mUri.equals(fileUri.toString())) {
            return true;
        }
        Uri streamingUri = video.getStreamingUri();
        return streamingUri != null && mUri.equals(streamingUri.toString());
    }
}
