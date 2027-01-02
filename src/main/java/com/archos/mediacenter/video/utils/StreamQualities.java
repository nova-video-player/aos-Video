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

import android.net.Uri;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The options telling the player engine which quality and audio language of a web stream to
 * play. The options go along with the HTTP headers of the video, but are not sent to the server.
 */
public final class StreamQualities {

    private static final String OPTION_MAX_HEIGHT = "extra_hls_max_height";
    private static final String OPTION_BANDWIDTH = "extra_hls_bandwidth";
    private static final String OPTION_HEIGHT = "extra_hls_height";
    private static final String OPTION_AUDIO_TRACK = "extra_audio_track";
    /** The preferred height the engine uses when not told otherwise. */
    public static final int DEFAULT_MAX_HEIGHT = 1080;

    private StreamQualities() {}

    public static boolean isWeb(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
    }

    /**
     * @param headers those sent for the video, or null
     * @param maxHeight the preferred height, 0 for no limit
     * @param picked the quality the user asked for, or null
     * @param audioTrack the audio to play, the {@link StreamChoices.Audio#track} of one of
     *                   {@link StreamChoices#audio}, 0 for the default one
     * @return the headers and options to open the video with, the given headers when there is
     *         nothing to add
     */
    public static Map<String, String> options(Map<String, String> headers, int maxHeight,
                                              StreamChoices.Quality picked, int audioTrack) {
        if (maxHeight == DEFAULT_MAX_HEIGHT && picked == null && audioTrack <= 0) return headers;
        Map<String, String> options = new LinkedHashMap<>();
        if (headers != null) options.putAll(headers);
        options.put(OPTION_MAX_HEIGHT, String.valueOf(maxHeight));
        if (audioTrack > 0) options.put(OPTION_AUDIO_TRACK, String.valueOf(audioTrack));
        if (picked != null) {
            options.put(OPTION_BANDWIDTH, String.valueOf(picked.bandwidth));
            options.put(OPTION_HEIGHT, String.valueOf(picked.height));
        }
        return options;
    }
}
