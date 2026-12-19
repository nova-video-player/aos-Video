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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * An HLS subtitle playlist lists WebVTT segments. The player reads whole subtitle files, so the
 * segments are joined into one. Kept free of Android classes so it can be tested on the JVM.
 */
public final class HlsSubtitles {

    /** Gets the content of an address. */
    public interface Fetcher {
        byte[] get(String url) throws IOException;
    }

    private static final int MAX_SEGMENTS = 3000;
    private static final int THREADS = 6;

    private HlsSubtitles() {}

    /** @return whether the text is a playlist */
    public static boolean isPlaylist(byte[] content) {
        String head = new String(content, 0, Math.min(content.length, 16), StandardCharsets.UTF_8);
        return head.startsWith("#EXTM3U") || head.startsWith("\uFEFF#EXTM3U");
    }

    /**
     * @param playlistUrl where the playlist was found
     * @return one WebVTT file with the cues of the segments that could be read, null if there is
     *         none. The time mapping of each segment (X-TIMESTAMP-MAP) is not applied, as the
     *         cues of the segments of one stream already share their timeline.
     */
    public static byte[] merge(String playlist, String playlistUrl, Fetcher fetcher) {
        List<String> urls = new ArrayList<>();
        for (String raw : playlist.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String url = ManifestSubtitles.resolve(playlistUrl, line);
            if (url != null && urls.size() < MAX_SEGMENTS) urls.add(url);
        }
        if (urls.isEmpty()) return null;
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(THREADS, urls.size()));
        try {
            List<Future<byte[]>> parts = new ArrayList<>();
            for (String url : urls) parts.add(pool.submit(() -> fetcher.get(url)));
            StringBuilder out = new StringBuilder("WEBVTT\n\n");
            int cues = 0;
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Future<byte[]> part : parts) {
                try {
                    byte[] content = part.get();
                    String body = new String(content, StandardCharsets.UTF_8).replace("\r\n", "\n")
                            .replace('\r', '\n');
                    if (body.startsWith("\uFEFF")) body = body.substring(1);
                    if (!body.startsWith("WEBVTT")) continue;
                    // the header ends at the first empty line
                    int end = body.indexOf("\n\n");
                    if (end < 0) continue;
                    // a cue shown across two segments is in both
                    for (String cue : body.substring(end + 2).trim().split("\n\n+")) {
                        if (cue.trim().isEmpty() || !seen.add(cue.trim())) continue;
                        out.append(cue.trim()).append("\n\n");
                        cues++;
                    }
                } catch (Exception e) {
                    // a missing segment leaves a gap
                }
            }
            return cues == 0 ? null : out.toString().getBytes(StandardCharsets.UTF_8);
        } finally {
            pool.shutdownNow();
        }
    }
}
