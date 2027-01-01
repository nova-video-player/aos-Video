// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.browser.subtitlesmanager;

import android.net.Uri;

import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.MetaFile2;
import com.archos.filecorelibrary.MimeUtils;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.video.utils.VideoUtils;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ExternalAudio {
    // AVOS AUDIO_TRACK_MAX includes embedded streams.
    private static final int MAX_AUDIO_FILES = 32;
    private static final List<String> EXTENSIONS = Arrays.asList("ac3", "eac3", "ec3", "dts", "dtshd",
            "mka", "m4a", "mp3", "flac", "wav", "aac", "ogg", "opus");

    private ExternalAudio() {}

    static boolean isAudioFile(MetaFile2 file) {
        return EXTENSIONS.contains(file.getExtension());
    }

    public static Map<MetaFile2, String> find(Uri video) {
        Map<MetaFile2, String> tracks = new LinkedHashMap<>();
        if (!UriUtils.isImplementedByFileCore(video)) return tracks;
        String videoName = video.getLastPathSegment();
        if (videoName == null) return tracks;
        String stem = stem(videoName);
        if (!VideoUtils.isSafeFileName(stem)) return tracks;
        Uri directory = FileUtils.getParentUrl(video);
        if (directory == null) return tracks;
        List<MetaFile2> entries = SubtitleManager.listDirectory(directory);
        List<String> otherVideos = new ArrayList<>();
        for (MetaFile2 entry : entries) {
            if (!entry.isFile() || isAudioFile(entry)) continue;
            String mime = MimeUtils.guessMimeTypeFromExtension(entry.getExtension());
            if (mime == null || !mime.startsWith("video/")) continue;
            String other = stem(entry.getName());
            if (!other.equalsIgnoreCase(stem)) otherVideos.add(other);
        }
        collect(entries, directory, stem, otherVideos, 0, false, tracks);
        return tracks;
    }

    public static List<MetaFile2> browse(Uri directory) {
        List<MetaFile2> entries = new ArrayList<>(SubtitleManager.listDirectory(directory));
        entries.removeIf(file -> !VideoUtils.isSafeFileName(file.getName()) || file.getName().startsWith(".")
                || (!file.isDirectory() && !isAudioFile(file)));
        entries.sort(Comparator.comparing((MetaFile2 file) -> !file.isDirectory())
                .thenComparing(MetaFile2::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(MetaFile2::getName));
        return entries;
    }

    private static String stem(String name) {
        return FileUtils.stripExtensionFromName(Normalizer.normalize(name, Normalizer.Form.NFC));
    }

    private static boolean matches(String name, String stem) {
        return name.length() > stem.length() && name.regionMatches(true, 0, stem, 0, stem.length())
                && FileUtils.matchesSubtitleStem(stem + name.substring(stem.length()), stem);
    }

    private static boolean isAudioDirectory(String name) {
        return name.equalsIgnoreCase("audio") || name.equalsIgnoreCase("audio tracks")
                || SubtitleManager.isLanguageDirectory(name);
    }

    private static void collect(List<MetaFile2> entries, Uri directory, String stem, List<String> otherVideos,
                                int depth, boolean audioDirectory, Map<MetaFile2, String> tracks) {
        List<MetaFile2> ordered = new ArrayList<>(entries);
        ordered.sort(Comparator.comparing(MetaFile2::isDirectory)
                .thenComparing(MetaFile2::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(MetaFile2::getName));
        for (MetaFile2 file : ordered) {
            if (tracks.size() >= MAX_AUDIO_FILES) return;
            String name = Normalizer.normalize(file.getName(), Normalizer.Form.NFC);
            if (!VideoUtils.isSafeFileName(name) || name.startsWith(".")) continue;
            if (file.isDirectory()) {
                if (depth < 3) collect(SubtitleManager.listDirectory(file.getUri()), file.getUri(), stem,
                        otherVideos, depth + 1, audioDirectory || isAudioDirectory(name), tracks);
                continue;
            }
            if (!isAudioFile(file)) continue;
            boolean named = matches(name, stem);
            if (otherVideos.stream().anyMatch(other -> (!named || other.length() >= stem.length())
                    && matches(name, other))) continue;

            String label = stem(name);
            if (named) {
                label = label.substring(stem.length()).replaceFirst("^[. _-]+", "");
            } else if (!otherVideos.isEmpty() || (!audioDirectory && !SubtitleManager.isLanguageDirectory(label))) {
                continue;
            }
            String folder = directory.getLastPathSegment();
            if (label.isEmpty() && depth > 0 && SubtitleManager.isLanguageDirectory(folder)) label = folder;
            tracks.put(file, label.isEmpty() ? file.getExtension().toUpperCase(Locale.ROOT) : label);
        }
    }
}
