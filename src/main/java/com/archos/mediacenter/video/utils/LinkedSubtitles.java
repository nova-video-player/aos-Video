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

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;

import com.archos.mediacenter.utils.MediaUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Subtitles given by the app launching the player, or by the "Open network stream" dialog. They
 * are downloaded next to the other cached subtitles before the video is opened.
 */
public final class LinkedSubtitles {

    private static final Logger log = LoggerFactory.getLogger(LinkedSubtitles.class);

    // the extras of the MX Player API, and the one of the VLC API
    public static final String EXTRA_SUBS = "subs";
    private static final String EXTRA_SUBS_NAME = "subs.name";
    private static final String EXTRA_SUBS_ENABLE = "subs.enable";
    private static final String EXTRA_SUBTITLES_LOCATION = "subtitles_location";

    private static final int MAX_LINKS = 20;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    /** The start of the video waits for the subtitles, so not for too long. */
    private static final int BUDGET_MS = 15000;

    public static final class Result {
        /** The name to give the video for the player to find the files. */
        public final String videoName;
        /** The file to show, or null when nothing could be downloaded. */
        public final String fileName;
        public final boolean failed;

        private Result(String videoName, String fileName, boolean failed) {
            this.videoName = videoName;
            this.fileName = fileName;
            this.failed = failed;
        }
    }

    private LinkedSubtitles() {}

    /** @return the subtitles the intent asks for, the one to show first */
    public static List<SubtitleLink> from(Intent intent) {
        List<SubtitleLink> links = new ArrayList<>();
        Bundle extras = intent != null ? intent.getExtras() : null;
        if (extras == null) return links;
        Parcelable[] subs = extras.getParcelableArray(EXTRA_SUBS);
        if (subs != null) {
            String[] names = extras.getStringArray(EXTRA_SUBS_NAME);
            Set<String> enabled = new HashSet<>();
            Parcelable[] enable = extras.getParcelableArray(EXTRA_SUBS_ENABLE);
            if (enable != null) {
                for (Parcelable uri : enable) enabled.add(String.valueOf(uri));
            }
            int first = 0;
            for (int i = 0; i < subs.length; i++) {
                if (!(subs[i] instanceof Uri) || !isSupported((Uri) subs[i])) continue;
                String name = names != null && i < names.length ? names[i] : null;
                SubtitleLink link = new SubtitleLink(subs[i].toString(), name);
                if (enabled.contains(link.url)) links.add(first++, link);
                else links.add(link);
            }
        }
        String location = extras.getString(EXTRA_SUBTITLES_LOCATION);
        if (location != null && isSupported(Uri.parse(location))) {
            links.add(new SubtitleLink(location, null));
        }
        return links.size() > MAX_LINKS ? new ArrayList<>(links.subList(0, MAX_LINKS)) : links;
    }

    /** No file URIs: they could name the private files of the app. */
    private static boolean isSupported(Uri uri) {
        String scheme = uri.getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)
                || "content".equalsIgnoreCase(scheme);
    }

    /**
     * Whether the video can be given another name. Local files and network shares are excluded:
     * the player would no longer find the subtitle files sitting next to them.
     */
    public static boolean canAttachTo(Uri video) {
        String scheme = video.getScheme();
        return scheme != null && (scheme.startsWith("http") || scheme.startsWith("rtsp")
                || scheme.startsWith("rtmp") || scheme.startsWith("mms")
                || scheme.equals("rtp") || scheme.equals("udp"));
    }

    /**
     * Downloads the subtitles, so not to be called on the main thread.
     *
     * @param headers those sent for the video, or null
     */
    public static Result download(Context context, Uri video, List<SubtitleLink> links,
                                  Map<String, String> headers) {
        String stem = SubtitleLink.stem(video.toString(), links);
        File directory = MediaUtils.getSubsDir(context);
        MediaUtils.removeLastSubs(context);
        long deadline = SystemClock.elapsedRealtime() + BUDGET_MS;
        Set<String> used = new HashSet<>();
        String first = null;
        boolean failed = false;
        for (int i = 0; i < links.size(); i++) {
            SubtitleLink link = links.get(i);
            try {
                HttpDownload.Result file = fetch(context, video, link, headers, deadline);
                String extension = link.extension(file.content,
                        file.contentDisposition, file.location);
                if (extension == null) throw new IOException("not a subtitle file");
                String language = link.language(file.contentDisposition, file.location);
                String name = stem + (language != null ? "." + language : "") + "." + extension;
                // several files for one language, or without any
                if (!used.add(name)) {
                    name = stem + "." + (i + 1) + "." + extension;
                    used.add(name);
                }
                write(new File(directory, name), file.content);
                if (first == null) first = name;
            } catch (IOException | RuntimeException e) {
                log.warn("download: could not get subtitle " + i, e);
                failed |= i == 0;
            }
        }
        return new Result(stem, first, failed);
    }

    private static HttpDownload.Result fetch(Context context, Uri video, SubtitleLink link,
            Map<String, String> headers, long deadline) throws IOException {
        Uri uri = Uri.parse(link.url);
        if ("content".equalsIgnoreCase(uri.getScheme())) {
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("no content");
                return HttpDownload.Result.of(HttpDownload.read(input, MAX_BYTES, deadline));
            }
        }
        final String host = video.getHost() != null ? video.getHost() : "";
        final Map<String, String> request = headers != null ? headers : java.util.Collections.emptyMap();
        HttpDownload.Result file = HttpDownload.get(link.url, request, host, MAX_BYTES, deadline);
        if (HlsSubtitles.isPlaylist(file.content)) {
            // subtitles of an HLS stream come as a playlist of WebVTT segments
            byte[] merged = HlsSubtitles.merge(new String(file.content, java.nio.charset.StandardCharsets.UTF_8),
                    file.location != null ? file.location : link.url,
                    url -> HttpDownload.get(url, request, host, MAX_BYTES, deadline).content);
            if (merged == null) throw new IOException("no subtitle segments");
            return HttpDownload.Result.of(merged);
        }
        return file;
    }

    private static void write(File file, byte[] content) throws IOException {
        try (OutputStream output = new FileOutputStream(file)) {
            output.write(content);
        }
    }
}
