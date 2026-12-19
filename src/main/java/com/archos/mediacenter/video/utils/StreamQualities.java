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
import android.os.SystemClock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which qualities a web stream offers, and the options telling the player engine which one to
 * play. The options go along with the HTTP headers of the video, but are not sent to the server.
 */
public final class StreamQualities {

    private static final String OPTION_MAX_HEIGHT = "extra_hls_max_height";
    private static final String OPTION_BANDWIDTH = "extra_hls_bandwidth";
    private static final String OPTION_HEIGHT = "extra_hls_height";
    private static final String OPTION_AUDIO_TRACK = "extra_audio_track";
    /** The preferred height the engine uses when not told otherwise. */
    public static final int DEFAULT_MAX_HEIGHT = 1080;

    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android) Nova/1.0";
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int BUDGET_MS = 10000;

    private StreamQualities() {}

    public static boolean isWeb(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
    }

    /**
     * @param headers those sent for the video, or null
     * @param maxHeight the preferred height, 0 for no limit
     * @param picked the variant the user asked for, or null
     * @return the headers and options to open the video with, the given headers when there is
     *         nothing to add
     */
    public static Map<String, String> options(Map<String, String> headers, int maxHeight,
                                              HlsPlaylist.Variant picked) {
        return options(headers, maxHeight, picked, 0);
    }

    /** @param audioTrack the audio language to play, counted from 1 in {@link AudioTracks}, 0 for the default one */
    public static Map<String, String> options(Map<String, String> headers, int maxHeight,
                                              HlsPlaylist.Variant picked, int audioTrack) {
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

    /**
     * Reads the playlist or manifest of an HLS, DASH or Smooth Streaming video again, so not to be called on the main thread.
     *
     * @param headers those sent for the video, or null
     * @return the variants, empty when the video offers no choice
     */
    public static List<HlsPlaylist.Variant> fetch(Uri video, Map<String, String> headers)
            throws IOException {
        return fetchInfo(video, headers).variants;
    }

    /** What a master playlist or manifest tells about the choices to offer. */
    public static final class Info {
        public final List<HlsPlaylist.Variant> variants;
        public final List<AudioTracks.Track> audio;
        public final List<SubtitleLink> subtitles;

        Info(List<HlsPlaylist.Variant> variants, List<AudioTracks.Track> audio,
             List<SubtitleLink> subtitles) {
            this.variants = variants;
            this.audio = audio;
            this.subtitles = subtitles;
        }
    }

    /** Like {@link #fetch}, with the audio languages too. */
    public static Info fetchInfo(Uri video, Map<String, String> headers) throws IOException {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("User-Agent", USER_AGENT);
        if (headers != null) {
            for (Map.Entry<String, String> header : headers.entrySet()) {
                if (!header.getKey().startsWith("extra_")) {
                    request.put(header.getKey(), header.getValue());
                }
            }
        }
        HttpDownload.Result playlist = HttpDownload.get(video.toString(), request,
                video.getHost() != null ? video.getHost() : "", MAX_BYTES,
                SystemClock.elapsedRealtime() + BUDGET_MS);
        String text = new String(playlist.content, StandardCharsets.UTF_8);
        List<HlsPlaylist.Variant> variants = HlsPlaylist.parse(text);
        return new Info(variants.isEmpty() ? StreamManifests.parse(text) : variants,
                AudioTracks.parse(text),
                ManifestSubtitles.parse(text, playlist.location != null ? playlist.location
                        : video.toString()));
    }
}
