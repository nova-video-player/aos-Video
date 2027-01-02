// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.browser.subtitlesmanager;

import android.net.Uri;

import com.archos.filecorelibrary.FileUtils;
import com.archos.mediacenter.video.utils.VideoUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** One prefetch operation. Only complete files become visible to AVOS. */
final class SubtitleCache {
    private static final long MAX_HTTP_BYTES = 61644800;
    // Independent of the five-second startup wait. Bound the whole set of probes.
    private static final long HTTP_BUDGET_NANOS = TimeUnit.SECONDS.toNanos(30);

    private static final class Http {
        static final OkHttpClient CLIENT = new OkHttpClient.Builder()
                .followRedirects(false)
                .retryOnConnectionFailure(false)
                .build();
    }

    private volatile boolean cancelled;
    private volatile Call activeCall;

    synchronized void cancel() {
        cancelled = true;
        Call call = activeCall;
        if (call != null) call.cancel();
    }

    boolean isCancelled() {
        return cancelled || Thread.currentThread().isInterrupted();
    }

    // Takes ownership of the stream, including when creating the temporary file fails.
    void save(File target, InputStream source, long expected, long limit) throws IOException {
        File temp = null;
        try {
            long written = 0;
            try (InputStream input = source) {
                if (input == null || !VideoUtils.isSafeFileName(target.getName())) {
                    throw new IOException("Invalid subtitle source or destination");
                }
                if (isCancelled()) throw new InterruptedIOException();
                temp = File.createTempFile(".nova-sub-", ".part", target.getParentFile());
                try (FileOutputStream output = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (isCancelled()) throw new InterruptedIOException();
                        written += count;
                        if (count == 0 || written >= limit || (expected > 0 && written > expected)) {
                            throw new IOException("Invalid subtitle length");
                        }
                        output.write(buffer, 0, count);
                    }
                }
            }
            if (written == 0 || (expected > 0 && written != expected)) {
                throw new IOException("Incomplete subtitle");
            }
            synchronized (this) {
                if (isCancelled()) throw new InterruptedIOException();
                if (!temp.renameTo(target)) throw new IOException("Cannot replace subtitle");
            }
            temp = null;
        } finally {
            if (temp != null) temp.delete();
        }
    }

    // A playlist or manifest carries its own subtitles, and each name tried is a request before the video starts.
    static boolean isStreamPlaylist(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null) return false;
        name = name.toLowerCase(Locale.ROOT);
        return name.endsWith(".m3u8") || name.endsWith(".m3u") || name.endsWith(".mpd");
    }

    void fetchHttp(Uri video, File directory, List<String> files) {
        String name = VideoUtils.httpVideoName(video);
        if (name == null || isStreamPlaylist(video)) return;
        String stem = FileUtils.stripExtensionFromName(name);
        String path = video.getEncodedPath();
        // Keep the encoded directory. A video query may be signed or contain slashes.
        Uri parent = video.buildUpon().clearQuery().fragment(null)
                .encodedPath(path.substring(0, path.lastIndexOf('/') + 1)).build();
        long deadline = System.nanoTime() + HTTP_BUDGET_NANOS;
        for (String extension : VideoUtils.getSubtitleExtensions()) {
            if (isCancelled() || System.nanoTime() >= deadline) break;
            String sibling = stem + "." + extension;
            Uri uri = parent.buildUpon().appendPath(sibling).build();
            File target = new File(directory, sibling);
            Result result = download(uri, target, deadline);
            if (result == Result.SAVED) files.add(target.getPath());
            else if (result == Result.STOP) break;
        }
    }

    /** Fetch the subtitles advertised by a UPnP server: http url to file extension. */
    boolean fetchAdvertised(Map<String, String> subtitles, String stem, File directory, List<String> files) {
        boolean saved = false;
        long deadline = System.nanoTime() + HTTP_BUDGET_NANOS;
        for (Map.Entry<String, String> subtitle : subtitles.entrySet()) {
            if (isCancelled() || System.nanoTime() >= deadline) break;
            Uri uri = Uri.parse(subtitle.getKey());
            if (VideoUtils.httpVideoName(uri) == null) continue;
            // Do not replace a subtitle the user already has for this video.
            File target = new File(directory, stem + "." + subtitle.getValue());
            for (int i = 2; files.contains(target.getPath()); i++) {
                target = new File(directory, stem + "." + i + "." + subtitle.getValue());
            }
            if (download(uri, target, deadline) == Result.SAVED) {
                files.add(target.getPath());
                saved = true;
            }
        }
        return saved;
    }

    private enum Result { SAVED, SKIPPED, STOP }

    private Result download(Uri uri, File target, long deadline) {
        Request request;
        try {
            request = new Request.Builder().url(uri.toString()).build();
        } catch (IllegalArgumentException e) {
            return Result.SKIPPED;
        }
        Call call = Http.CLIENT.newCall(request);
        call.timeout().deadlineNanoTime(deadline);
        activeCall = call;
        if (isCancelled()) call.cancel();
        try (Response response = call.execute()) {
            int status = response.code();
            if (status == 401 || status == 403 || status == 429) return Result.STOP;
            if (status != 200) return Result.SKIPPED;
            ResponseBody body = response.body();
            MediaType type = body.contentType();
            if (type != null && ("video".equals(type.type()) || "audio".equals(type.type())
                    || "html".equals(type.subtype()) || "xhtml+xml".equals(type.subtype()))) return Result.SKIPPED;
            long length = body.contentLength();
            if (length >= MAX_HTTP_BYTES) return Result.STOP;
            if (length == 0) return Result.SKIPPED;
            save(target, body.byteStream(), length, MAX_HTTP_BYTES);
            return Result.SAVED;
        } catch (IOException ignored) {
            // Sidecars are optional. Never log the full request URL or query.
            return Result.SKIPPED;
        } finally {
            activeCall = null;
        }
    }
}
