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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Channel lists in the M3U format, as published by IPTV providers. */
public final class M3uPlaylist {

    static final int MAX_CHANNELS = 50000;

    private static final Pattern GROUP = Pattern.compile("group-title=\"([^\"]*)\"");

    public static final class Channel {
        public final NetworkStream stream;
        public final String group;

        Channel(NetworkStream stream, String group) {
            this.stream = stream;
            this.group = group;
        }
    }

    private M3uPlaylist() {}

    /** @return true for URLs which probably are channel lists rather than a single stream */
    public static boolean looksLikePlaylist(String url) {
        String lower = url.toLowerCase(java.util.Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false;
        int end = lower.indexOf('#');
        if (end >= 0) lower = lower.substring(0, end);
        int query = lower.indexOf('?');
        String path = query < 0 ? lower : lower.substring(0, query);
        return path.endsWith(".m3u") || (query >= 0 && lower.indexOf("type=m3u", query) >= 0);
    }

    /**
     * @param playlist the whole content of the file
     * @param baseUrl where it comes from, to resolve relative entries
     * @return the channels, or null if this is an HLS stream and must be played as such
     */
    public static List<Channel> parse(String playlist, String baseUrl) {
        List<Channel> channels = new ArrayList<>();
        String name = "";
        String group = "";
        String userAgent = "";
        String referer = "";
        for (String line : playlist.split("\n")) {
            line = line.replace("\uFEFF", "").trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXT-X-")) return null;
            if (line.startsWith("#EXTINF:")) {
                name = titleOf(line);
                Matcher matcher = GROUP.matcher(line);
                if (matcher.find()) group = matcher.group(1);
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim();
            } else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
                userAgent = line.substring(line.indexOf('=') + 1);
            } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) {
                referer = line.substring(line.indexOf('=') + 1);
            } else if (!line.startsWith("#")) {
                NetworkStream stream = NetworkStream.parse(
                        resolve(baseUrl, line), name, userAgent, referer);
                if (stream != null) channels.add(new Channel(stream, group));
                if (channels.size() >= MAX_CHANNELS) break;
                name = group = userAgent = referer = "";
            }
        }
        return channels;
    }

    /** The title follows the first comma which is not part of a quoted attribute. */
    private static String titleOf(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) return line.substring(i + 1).trim();
        }
        return "";
    }

    private static String resolve(String baseUrl, String entry) {
        // headers after a pipe may hold a URL of their own, leave them aside
        int pipe = entry.indexOf('|');
        String target = pipe < 0 ? entry : entry.substring(0, pipe);
        String headers = pipe < 0 ? "" : entry.substring(pipe);
        if (target.matches("[A-Za-z][A-Za-z0-9+.-]*://.*")) return entry;
        try {
            return URI.create(baseUrl.replace(" ", "%20"))
                    .resolve(target.replace(" ", "%20")) + headers;
        } catch (IllegalArgumentException e) {
            // not resolvable: rejected later as it has no scheme
            return "";
        }
    }
}
