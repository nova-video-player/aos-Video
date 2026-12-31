// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import android.content.Context;
import android.content.SharedPreferences;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.TorrentObserverService;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;

/** One refresh. The torrent service can read the previous file until the final rename. */
final class TorrentBlocklist {
    private final File target;
    private final SharedPreferences preferences;
    private volatile boolean cancelled;

    TorrentBlocklist(Context context, SharedPreferences preferences) {
        this.target = context.getFileStreamPath(TorrentObserverService.BLOCKLIST);
        this.preferences = preferences;
    }

    synchronized void cancel() {
        cancelled = true;
    }

    int download(String url) {
        if (url.isEmpty()) return R.string.blocklist_empty;
        try {
            URL source = new URL(url.replace(" ", "%20"));
            if (source.getHost().isEmpty() || !("http".equals(source.getProtocol())
                    || "https".equals(source.getProtocol()))) return R.string.blocklist_invalid;
            HttpURLConnection connection = (HttpURLConnection) source.openConnection();
            try {
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(40000);
                int status = connection.getResponseCode();
                if (status == 404) return R.string.blocklist_file_not_found;
                if (status != 200) return R.string.blocklist_unknown_error;
                String type = connection.getContentType();
                if (type != null && type.regionMatches(true, 0, "text/html", 0, 9)) {
                    return R.string.blocklist_invalid;
                }
                try (InputStream input = connection.getInputStream()) {
                    return install(url, input);
                }
            } finally {
                connection.disconnect();
            }
        } catch (MalformedURLException | ZipException | IllegalArgumentException e) {
            return R.string.blocklist_invalid;
        } catch (IOException | SecurityException e) {
            return R.string.blocklist_unknown_error;
        }
    }

    int install(String url, InputStream source) throws IOException {
        File temp = File.createTempFile("blocklist", ".tmp", target.getParentFile());
        try {
            BufferedInputStream buffer = new BufferedInputStream(source);
            buffer.mark(2);
            boolean gzip = buffer.read() == 0x1f && buffer.read() == 0x8b;
            buffer.reset();
            try (InputStream input = gzip ? new GZIPInputStream(buffer) : buffer;
                 FileOutputStream output = new FileOutputStream(temp)) {
                byte[] bytes = new byte[8192];
                int size;
                while (!cancelled && (size = input.read(bytes)) != -1) {
                    output.write(bytes, 0, size);
                }
            }
            if (temp.length() == 0) return R.string.blocklist_invalid;
            synchronized (this) {
                if (cancelled) return R.string.blocklist_unknown_error;
                if (!temp.renameTo(target)) return R.string.file_access_error;
                preferences.edit().putString(VideoPreferencesCommon.KEY_TORRENT_BLOCKLIST, url).apply();
            }
            return R.string.blocklist_success;
        } finally {
            temp.delete();
        }
    }
}
