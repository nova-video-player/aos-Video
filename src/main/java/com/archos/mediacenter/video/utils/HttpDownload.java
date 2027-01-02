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
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** Downloads of the small files that go with a stream: playlists and subtitles. */
final class HttpDownload {

    private static final int TIMEOUT_MS = 10000;
    private static final int MAX_REDIRECTS = 5;

    static final class Result {
        final byte[] content;
        /** The Content-Disposition header, or null. */
        final String contentDisposition;
        /** The address after redirections, or null for content not downloaded from one. */
        final String location;

        private Result(byte[] content, String contentDisposition, String location) {
            this.content = content;
            this.contentDisposition = contentDisposition;
            this.location = location;
        }

        static Result of(byte[] content) {
            return new Result(content, null, null);
        }
    }

    private HttpDownload() {}

    /**
     * @param headers HTTP headers to send; those holding credentials are only sent to the origin
     *                (scheme, host and port) of credentialsUrl, also after redirections, and never
     *                over http when that is https
     * @param credentialsUrl the address the credentials were given for
     * @param deadline in {@link SystemClock#elapsedRealtime} time
     */
    static Result get(String address, Map<String, String> headers, String credentialsUrl,
                      int maxBytes, long deadline) throws IOException {
        URL url = new URL(address);
        // the video may be on another protocol (rtsp, udp...): its origin is then one no http address has
        String credentialsOrigin = origin(credentialsUrl);
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            try {
                int timeout = (int) Math.min(TIMEOUT_MS, deadline - SystemClock.elapsedRealtime());
                if (timeout <= 0) throw new IOException("timed out");
                connection.setConnectTimeout(timeout);
                connection.setReadTimeout(timeout);
                // followed by hand: HttpURLConnection stops at http to https redirections
                connection.setInstanceFollowRedirects(false);
                boolean sameOrigin = credentialsOrigin != null && credentialsOrigin.equals(origin(url));
                for (Map.Entry<String, String> header : headers.entrySet()) {
                    if (sameOrigin || !isCredential(header.getKey())) {
                        connection.setRequestProperty(header.getKey(), header.getValue());
                    }
                }
                if (sameOrigin && url.getUserInfo() != null) {
                    connection.setRequestProperty("Authorization", "Basic " + Base64.encodeToString(
                            Uri.decode(url.getUserInfo()).getBytes(StandardCharsets.UTF_8),
                            Base64.NO_WRAP));
                }
                int code = connection.getResponseCode();
                String location = connection.getHeaderField("Location");
                if (code >= 300 && code < 400 && location != null) {
                    url = new URL(url, location);
                    if (!url.getProtocol().equalsIgnoreCase("http") && !url.getProtocol().equalsIgnoreCase("https"))
                        throw new IOException("redirect");
                    continue;
                }
                if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
                try (InputStream input = connection.getInputStream()) {
                    return new Result(read(input, maxBytes, deadline),
                            connection.getHeaderField("Content-Disposition"), url.toString());
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    static byte[] read(InputStream input, int maxBytes, long deadline) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (bytes.size() + count > maxBytes) throw new IOException("file too large");
            if (SystemClock.elapsedRealtime() > deadline) throw new IOException("timed out");
            bytes.write(buffer, 0, count);
        }
        return bytes.toByteArray();
    }

    /** scheme://host:port in lower case, with the default port written out */
    static String origin(URL url) {
        return origin(url.toString());
    }

    /**
     * The same for an address of any scheme, as the one of an rtsp video that subtitles are
     * linked to. User name and password are not part of it.
     *
     * @return the origin, or null when the address has no host
     */
    static String origin(String address) {
        if (address == null) return null;
        int separator = address.indexOf("://");
        if (separator <= 0) return null;
        String scheme = address.substring(0, separator).toLowerCase(Locale.ROOT);
        int start = separator + 3;
        int end = start;
        while (end < address.length() && "/?#".indexOf(address.charAt(end)) < 0) end++;
        String authority = address.substring(start, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) authority = authority.substring(at + 1);
        String host = authority;
        String port = "";
        int colon = authority.lastIndexOf(':');
        if (colon > authority.lastIndexOf(']')) {
            host = authority.substring(0, colon);
            port = authority.substring(colon + 1);
        }
        if (host.isEmpty()) return null;
        if (port.isEmpty()) port = scheme.equals("http") ? "80" : scheme.equals("https") ? "443" : "";
        return scheme + "://" + host.toLowerCase(Locale.ROOT) + ":" + port;
    }

    private static boolean isCredential(String header) {
        String name = header.toLowerCase(Locale.ROOT);
        return name.equals("authorization") || name.equals("cookie")
                || name.equals("proxy-authorization");
    }
}
