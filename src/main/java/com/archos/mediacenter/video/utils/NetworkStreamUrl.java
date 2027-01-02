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

import java.util.ArrayList;
import java.util.List;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Parsing of the URLs typed, pasted or shared by the user to open a network stream.
 * Kept free of Android classes so it can be tested on the JVM.
 */
public final class NetworkStreamUrl {

    /** Network schemes the player accepts. file: and content: are deliberately left out. */
    private static final Set<String> SCHEMES = new HashSet<>(Arrays.asList(
            "http", "https",
            "rtsp", "rtp", "udp", "rtmp", "rtmpe", "rtmps", "mms", "mmsh", "mmst",
            "ftp", "ftps", "sftp", "sshj", "smb", "smbj", "webdav", "webdavs"));

    private static final int MAX_LENGTH = 8192;

    private NetworkStreamUrl() {}

    /**
     * Turns user input into a playable URL: the scheme is lowercased, a missing scheme is
     * completed (http for IP addresses, ports and localhost, https for domain names) and
     * spaces are escaped.
     *
     * @return the URL, or null if the input cannot be a network stream
     */
    public static String normalize(String input) {
        if (input == null) return null;
        // copying from web pages and chats often brings invisible characters along
        String url = input.replaceAll("[\\u200B-\\u200F\\u2060\\uFEFF]", "")
                .replace('\u00A0', ' ').trim();
        if (url.isEmpty() || url.length() > MAX_LENGTH) return null;
        for (int i = 0; i < url.length(); i++) {
            if (Character.isISOControl(url.charAt(i))) return null;
        }

        int separator = url.indexOf("://");
        // "://" further right belongs to a query parameter of a URL typed without scheme
        if (separator >= 0 && !url.substring(0, separator).matches("[A-Za-z][A-Za-z0-9+.-]*")) {
            separator = -1;
        }

        final String scheme;
        final String rest;
        if (separator >= 0) {
            scheme = url.substring(0, separator).toLowerCase(Locale.ROOT);
            rest = url.substring(separator + 3);
            if (!SCHEMES.contains(scheme)) return null;
        } else {
            rest = url;
            String authority = authorityOf(rest);
            // without scheme require something that clearly is a server, not a plain word
            if (authority.indexOf('@') >= 0 || authority.indexOf(' ') >= 0) return null;
            String host = hostOf(authority);
            boolean hasPort = host != null && host.length() < authority.length();
            if (host == null || (!hasPort && host.indexOf('.') < 0 && !host.startsWith("[")
                    && !host.equalsIgnoreCase("localhost"))) {
                return null;
            }
            // "movie.mp4" is a file name, not a server
            if (!hasPort && authority.length() == rest.length() && host.toLowerCase(Locale.ROOT)
                    .matches(".*\\.(mp4|mkv|avi|mov|webm|ts|m4v|m3u8?|mpd|mp3|flv)")) {
                return null;
            }
            boolean local = hasPort || host.startsWith("[") || host.equalsIgnoreCase("localhost")
                    || host.matches("\\d{1,3}(\\.\\d{1,3}){3}");
            scheme = local ? "http" : "https";
        }

        String authority = authorityOf(rest);
        String hostAndPort = authority.substring(authority.lastIndexOf('@') + 1);
        String host = hostOf(hostAndPort);
        if (host == null || hostAndPort.indexOf(' ') >= 0) return null;
        // udp://@:1234 listens on a local port and has no host
        boolean listening = (scheme.equals("udp") || scheme.equals("rtp"))
                && host.isEmpty() && hostAndPort.length() > 1;
        if (host.isEmpty() && !listening) return null;

        return scheme + "://" + rest.replace(" ", "%20");
    }

    /**
     * @return the first stream URL with an explicit scheme found in a shared text, without the
     *         headers that may follow it after a pipe, or null
     */
    public static String extractFromText(CharSequence text) {
        NetworkStream stream = NetworkStream.fromSharedText(text);
        return stream != null ? stream.url : null;
    }

    /**
     * The words of a shared text that look like a stream address, as written: the
     * "|User-Agent=x&Referer=y" that may follow is still there, for NetworkStream.parse to read.
     */
    static List<String> candidates(CharSequence text) {
        List<String> found = new ArrayList<>();
        if (text == null) return found;
        for (String word : text.toString().split("[\\s<>\"]+")) {
            int separator = word.indexOf("://");
            if (separator <= 0) continue;
            int start = separator;
            while (start > 0 && isSchemeChar(word.charAt(start - 1))) start--;
            int end = word.length();
            while (end > separator + 3 && isTrailingPunctuation(word.substring(start, end))) end--;
            found.add(word.substring(start, end));
        }
        return found;
    }

    /** @return true if the URL embeds a password (scheme://user:password@host) */
    public static boolean hasPassword(String url) {
        int separator = url.indexOf("://");
        if (separator < 0) return false;
        String authority = authorityOf(url.substring(separator + 3));
        int at = authority.lastIndexOf('@');
        return at >= 0 && authority.substring(0, at).indexOf(':') >= 0;
    }

    /** A closing parenthesis belongs to the URL when it closes one opened inside it. */
    private static boolean isTrailingPunctuation(String url) {
        char last = url.charAt(url.length() - 1);
        if (last == ')') {
            int depth = 0;
            for (int i = 0; i < url.length(); i++) {
                if (url.charAt(i) == '(') depth++;
                else if (url.charAt(i) == ')') depth--;
            }
            return depth < 0;
        }
        return ".,;:!?'".indexOf(last) >= 0;
    }

    private static boolean isSchemeChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '+' || c == '.' || c == '-';
    }

    private static String authorityOf(String rest) {
        int end = 0;
        while (end < rest.length() && "/?#".indexOf(rest.charAt(end)) < 0) end++;
        return rest.substring(0, end);
    }

    /** @return the host of "host[:port]" (possibly empty), or null if the port is invalid */
    private static String hostOf(String hostAndPort) {
        final int portSeparator;
        if (hostAndPort.startsWith("[")) {
            int closing = hostAndPort.indexOf(']');
            if (closing < 0) return null;
            if (closing == hostAndPort.length() - 1) return hostAndPort;
            if (hostAndPort.charAt(closing + 1) != ':') return null;
            portSeparator = closing + 1;
        } else {
            portSeparator = hostAndPort.indexOf(':');
            if (portSeparator < 0) return hostAndPort;
        }
        String port = hostAndPort.substring(portSeparator + 1);
        if (!port.matches("\\d{1,5}") || Integer.parseInt(port) > 65535) return null;
        return hostAndPort.substring(0, portSeparator);
    }
}
