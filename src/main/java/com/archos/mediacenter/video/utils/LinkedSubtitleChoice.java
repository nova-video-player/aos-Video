/*
 * Copyright 2026 Courville Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.archos.mediacenter.video.utils;

/**
 * Subtitles linked to a video are downloaded while it plays, so they can arrive after the user has
 * already chosen a subtitle track (or none). They are then chosen only if the user has not made a
 * choice for this video: the choice is remembered by video, so it stays when the source is opened
 * again (a quality or an audio change), and it does not carry to another video.
 */
public final class LinkedSubtitleChoice {

    private String mChosenFor;   // the video the user chose a track for
    private boolean mWanted;     // the linked subtitles arrived and the next track list should pick them

    /** The user chose a track, or none, for this video. */
    public synchronized void onUserChoice(String video) {
        mChosenFor = video;
        mWanted = false;
    }

    /** The subtitles linked to the video are there. */
    public synchronized void onArrived(String video) {
        mWanted = video != null && !video.equals(mChosenFor);
    }

    /** A video is being opened: no subtitles are waited for. The choice of the user is kept. */
    public synchronized void onOpen() {
        mWanted = false;
    }

    /** @return whether the linked subtitles are to be chosen when the list of tracks has them */
    public synchronized boolean isWanted() {
        return mWanted;
    }

    /** The linked subtitles were chosen. */
    public synchronized void done() {
        mWanted = false;
    }
}
