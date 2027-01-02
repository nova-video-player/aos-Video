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

import android.content.Intent;
import android.net.Uri;

/**
 * The headers and subtitle links a player is launched with are for the video that was launched and
 * for no other. They can hold an Authorization header or a cookie, so they must never be sent for
 * another video, whatever the player does with its intent afterwards (playing the previous or next
 * video, coming back from the settings, a new intent).
 *
 * The intent is marked with the address of the video when it arrives. The extras are only read
 * while the data of the intent is still that address, and an intent that was never marked gives
 * none.
 */
public final class LaunchExtras {

    private static final String BOUND_TO = "launch_extras_for";

    private LaunchExtras() {}

    /** Marks a new intent with the video its extras are for. An intent that is marked stays so. */
    public static void bind(Intent intent) {
        if (intent == null || intent.hasExtra(BOUND_TO)) return;
        Uri data = intent.getData();
        if (data != null) intent.putExtra(BOUND_TO, data.toString());
    }

    /** @return whether the extras of the intent are for the video it holds now */
    public static boolean applies(Intent intent) {
        if (intent == null) return false;
        Uri data = intent.getData();
        return applies(data != null ? data.toString() : null, intent.getStringExtra(BOUND_TO));
    }

    static boolean applies(String video, String boundTo) {
        return video != null && video.equals(boundTo);
    }

    /** Takes the extras out of an intent that goes on with another video. */
    public static void clear(Intent intent) {
        if (intent == null) return;
        HttpHeaders.remove(intent);
        LinkedSubtitles.remove(intent);
        intent.removeExtra(BOUND_TO);
    }
}
