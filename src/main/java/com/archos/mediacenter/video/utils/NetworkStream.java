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

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** A stream to open: its URL, what to call it and what to tell the server. */
public final class NetworkStream {

    public static final String USER_AGENT = "User-Agent";
    public static final String REFERER = "Referer";

    /** "url|User-Agent=x&Referer=y", the syntax used by Kodi and IPTV playlists. */
    private static final Pattern HEADER_SUFFIX =
            Pattern.compile("\\|(?=(?i:user-agent|referer|referrer)=)");

    public final String url;
    public final String name;
    public final String userAgent;
    public final String referer;
    /** Address of a subtitle file to show with the video, or empty. */
    public final String subtitles;
    /** Where to resume playback, in milliseconds; 0 to start from the beginning. */
    public final int position;

    public NetworkStream(String url, String name, String userAgent, String referer,
                         String subtitles, int position) {
        this.url = url;
        this.name = clean(name);
        this.userAgent = clean(userAgent);
        this.referer = cleanReferer(referer);
        this.subtitles = clean(subtitles);
        this.position = Math.max(position, 0);
    }

    public NetworkStream(String url) {
        this(url, "", "", "", "", 0);
    }

    public NetworkStream withPosition(int newPosition) {
        return new NetworkStream(url, name, userAgent, referer, subtitles, newPosition);
    }

    /**
     * Parses a URL, optionally followed by headers after a pipe. Explicit user agent and referer
     * take precedence over the ones following the pipe.
     *
     * @return the stream, or null if the URL is not valid
     */
    public static NetworkStream parse(String input, String name, String userAgent, String referer) {
        return parse(input, name, userAgent, referer, "");
    }

    /** @param subtitles the address of a subtitle file, already checked, or empty */
    public static NetworkStream parse(String input, String name, String userAgent, String referer,
                                      String subtitles) {
        if (input == null) return null;
        String[] parts = HEADER_SUFFIX.split(input, 2);
        String url = NetworkStreamUrl.normalize(parts[0]);
        if (url == null) return null;
        String agent = clean(userAgent);
        String from = clean(referer);
        if (parts.length > 1) {
            for (String header : parts[1].split("&")) {
                int equals = header.indexOf('=');
                if (equals <= 0) continue;
                String key = header.substring(0, equals).trim().toLowerCase(Locale.ROOT);
                String value = decode(header.substring(equals + 1));
                if (key.equals("user-agent") && agent.isEmpty()) agent = value;
                else if (key.startsWith("refer") && from.isEmpty()) from = value;
            }
        }
        return new NetworkStream(url, name, agent, from, subtitles, 0);
    }

    /**
     * The stream in a shared text, read like the address typed in the dialog: the headers after a
     * pipe become the user agent and referer, and the address is checked and cleaned.
     *
     * @return the stream, or null if the text has no stream address
     */
    public static NetworkStream fromSharedText(CharSequence text) {
        for (String candidate : NetworkStreamUrl.candidates(text)) {
            NetworkStream stream = parse(candidate, "", "", "");
            if (stream != null) return stream;
        }
        return null;
    }

    /** @return the HTTP headers to send, empty when the defaults apply */
    public Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        if (!userAgent.isEmpty()) headers.put(USER_AGENT, userAgent);
        if (!referer.isEmpty()) headers.put(REFERER, referer);
        return headers;
    }

    /** @return this stream as a single line of text */
    String serialize() {
        return encode(url) + '\t' + encode(name) + '\t' + encode(userAgent) + '\t'
                + encode(referer) + '\t' + position + '\t' + encode(subtitles);
    }

    static NetworkStream deserialize(String line) {
        String[] fields = line.split("\t", -1);
        // entries saved before subtitles could be given have one field less
        if (fields.length < 5 || fields.length > 6 || fields[0].isEmpty()) return null;
        try {
            return new NetworkStream(decode(fields[0]), decode(fields[1]), decode(fields[2]),
                    decode(fields[3]), fields.length > 5 ? decode(fields[5]) : "",
                    Integer.parseInt(fields[4]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * A Referer holds neither the user name and password of its address nor a fragment (RFC 9110,
     * 10.1.3), and it is saved in the history: they are left out.
     */
    static String cleanReferer(String value) {
        String referer = clean(value);
        int scheme = referer.indexOf("://");
        if (scheme > 0) {
            int authority = scheme + 3;
            int end = authority;
            while (end < referer.length() && "/?#".indexOf(referer.charAt(end)) < 0) end++;
            int at = referer.lastIndexOf('@', end - 1);
            if (at >= authority) referer = referer.substring(0, authority) + referer.substring(at + 1);
        }
        int fragment = referer.indexOf('#');
        return fragment >= 0 ? referer.substring(0, fragment) : referer;
    }

    /** Headers and names must stay on one line: a line break could inject another header. */
    private static String clean(String value) {
        return value == null ? "" : value.replaceAll("[\\p{Cntrl}]+", " ").trim();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        } catch (IllegalArgumentException e) {
            // a lone "%" in a hand written header
            return value;
        }
    }
}
