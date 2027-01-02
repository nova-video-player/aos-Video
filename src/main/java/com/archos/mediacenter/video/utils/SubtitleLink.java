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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A subtitle file given by its address, and how it is named once downloaded. */
public final class SubtitleLink {

    /** Starts the name of every downloaded file, which tells them apart from the other ones. */
    public static final String PREFIX = "nova-link-";

    private static final Set<String> EXTENSIONS = new HashSet<>(
            Arrays.asList("srt", "vtt", "ass", "ssa", "smi", "sami", "sub", "mpl"));
    /** ISO 639-2 has two codes for some languages, Java only knows one of them. */
    private static final Set<String> BIBLIOGRAPHIC_CODES = new HashSet<>(Arrays.asList(
            "alb", "arm", "baq", "bur", "chi", "cze", "dut", "fre", "geo", "ger", "gre", "ice",
            "mac", "mao", "may", "per", "rum", "slo", "tib", "wel"));

    private static final Pattern SRT = Pattern.compile(
            "(?m)^\\s*\\d{1,2}:\\d{2}:\\d{2}[,.]\\d{1,3}\\s*-->");
    private static final Pattern MICRODVD = Pattern.compile("^\\{\\d+\\}\\{\\d*\\}");
    private static final Pattern MPL2 = Pattern.compile("^\\[\\d+\\]\\[\\d*\\]");
    private static final Pattern FILENAME =
            Pattern.compile("(?i)filename\\s*=\\s*\"?([^\";]+)");

    public final String url;
    /** What the sender calls the subtitles, such as a language name; may be empty. */
    public final String label;

    public SubtitleLink(String url, String label) {
        this.url = url;
        this.label = label == null ? "" : label.trim();
    }

    /** @return the address as a web URL, or null if it is not one */
    public static String normalize(String input) {
        String url = NetworkStreamUrl.normalize(input);
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return null;
        // "film.srt" is a file name, not the address of a server
        String afterScheme = url.substring(url.indexOf("//") + 2);
        return afterScheme.indexOf('/') < 0 ? null : url;
    }

    /**
     * The name, without extension, shared by the files of these subtitles for this video. It is
     * also given to the player as the name of the video, which is how it finds them.
     */
    public static String stem(String videoUrl, List<SubtitleLink> links) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(videoUrl.getBytes(StandardCharsets.UTF_8));
            for (SubtitleLink link : links) {
                digest.update((byte) '\n');
                digest.update(link.url.getBytes(StandardCharsets.UTF_8));
            }
            StringBuilder stem = new StringBuilder(PREFIX);
            byte[] hash = digest.digest();
            for (int i = 0; i < 8; i++) {
                stem.append(String.format(Locale.ROOT, "%02x", hash[i] & 0xff));
            }
            return stem.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Tells a subtitle file from the error pages and other content that servers send instead.
     *
     * @param head the beginning of the file, or all of it
     * @param contentDisposition the header of that name, or null
     * @param location where the file was found after redirections, or null
     * @return the extension to save the file with, or null if it is not a subtitle file
     */
    public String extension(byte[] head, String contentDisposition, String location) {
        String text = decode(head);
        if (text.indexOf('\0') >= 0) return null;
        text = text.trim();
        if (text.isEmpty()) return null;
        String start = text.substring(0, Math.min(text.length(), 64)).toLowerCase(Locale.ROOT);
        if (start.startsWith("<!doctype") || start.startsWith("<html") || start.startsWith("<?xml")
                || start.startsWith("{\"") || start.startsWith("[{")
                || start.startsWith("#extm3u")) {
            return null;
        }
        if (text.startsWith("WEBVTT")) return "vtt";
        if (text.contains("[Script Info]")) {
            return text.contains("[V4 Styles]") ? "ssa" : "ass";
        }
        if (start.startsWith("<sami")) return "smi";
        if (SRT.matcher(text).find()) return "srt";
        if (MICRODVD.matcher(text).find()) return "sub";
        if (MPL2.matcher(text).find()) return "mpl";
        // the less common formats are trusted on their name
        for (String name : names(contentDisposition, location)) {
            String extension = extensionOf(name);
            if (extension != null) return extension;
        }
        return null;
    }

    /** @return the language code of these subtitles, or null when nothing tells it */
    public String language(String contentDisposition, String location) {
        String code = code(label);
        if (code != null) return code;
        for (String name : names(contentDisposition, location)) {
            // "film.en.srt" or "en.srt"
            String[] parts = name.substring(name.lastIndexOf('/') + 1).split("\\.");
            if (parts.length < 2) continue;
            code = code(parts[parts.length - 2]);
            if (code != null) return code;
        }
        return null;
    }

    /** @return what the file may be called, the most reliable first */
    private String[] names(String contentDisposition, String location) {
        return new String[] {fileName(contentDisposition),
                location != null ? path(location) : "", path(url)};
    }

    /** @param value a two or three letter code, or the name of a language */
    private static String code(String value) {
        String text = value.toLowerCase(Locale.ROOT);
        if (text.isEmpty()) return null;
        if (BIBLIOGRAPHIC_CODES.contains(text)) return text;
        for (String language : Locale.getISOLanguages()) {
            Locale locale = new Locale(language);
            if (text.equals(language)
                    || text.equalsIgnoreCase(locale.getDisplayLanguage(Locale.ENGLISH))
                    || text.equalsIgnoreCase(locale.getDisplayLanguage(locale))) {
                return language;
            }
            try {
                if (text.equals(locale.getISO3Language())) return text;
            } catch (java.util.MissingResourceException ignored) {
                // no three letter code for this one
            }
        }
        return null;
    }

    private static String extensionOf(String name) {
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return EXTENSIONS.contains(extension) ? extension : null;
    }

    private static String fileName(String contentDisposition) {
        if (contentDisposition == null) return "";
        Matcher matcher = FILENAME.matcher(contentDisposition);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    /** @return the decoded path of the URL, without its query */
    private static String path(String url) {
        String path = url.split("[?#]", 2)[0];
        try {
            return URLDecoder.decode(path.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return path;
        }
    }

    private static String decode(byte[] head) {
        Charset charset = StandardCharsets.ISO_8859_1;
        int skip = 0;
        if (head.length >= 3 && head[0] == (byte) 0xef && head[1] == (byte) 0xbb
                && head[2] == (byte) 0xbf) {
            skip = 3;
        } else if (head.length >= 2 && head[0] == (byte) 0xff && head[1] == (byte) 0xfe) {
            charset = StandardCharsets.UTF_16LE;
            skip = 2;
        } else if (head.length >= 2 && head[0] == (byte) 0xfe && head[1] == (byte) 0xff) {
            charset = StandardCharsets.UTF_16BE;
            skip = 2;
        }
        return new String(head, skip, Math.min(head.length - skip, 4096), charset);
    }
}
